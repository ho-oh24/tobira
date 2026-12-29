package io.github.hooh24.tobira.searchfilter

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebView
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.adblock.UrlParts
import io.github.hooh24.tobira.backup.ListEntry
import io.github.hooh24.tobira.extension.Extensions
import io.github.hooh24.tobira.storage.BrowserPrefs
import io.github.hooh24.tobira.storage.writeAtomically
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/**
 * Hides search results of blocked sites on Google, Bing and DuckDuckGo (#70), using uBlacklist
 * subscription lists. Same shape as [io.github.hooh24.tobira.adblock.AdBlocker]: lists are
 * downloaded to `search_filter/<id>.txt`, refreshed in the background when older than 24 h
 * (a failed download keeps the cached copy), and the parsed rules are swapped in through a
 * volatile field. On a search results page the compiled rules are injected as JS, which hides
 * the matching result blocks and watches for late-added ones.
 */
class SearchResultFilter private constructor(context: Context) {

    data class Subscription(
        val id: String,
        val url: String,
        val title: String = "",
        val enabled: Boolean = true,
        /** Last successful download (epoch ms), 0 = never. */
        val lastUpdated: Long = 0,
        /** Last download attempt, successful or not; throttles retries. */
        val lastAttempt: Long = 0,
        val failed: Boolean = false,
        val ruleCount: Int = 0,
    ) {
        fun displayName(context: Context): String = when {
            title.isBlank() -> url
            title == urlTitle(url) -> context.getString(R.string.search_filter_list_title, UrlParts.host(url))
            else -> title
        }

        fun isStale(now: Long): Boolean = lastUpdated == 0L || now - lastUpdated >= REFRESH_INTERVAL_MS
    }

    private val prefs = BrowserPrefs(context)
    private val dir = File(context.filesDir, "search_filter")
    private val stateFile = File(dir, "subscriptions.json")
    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "tobira-searchfilter").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<() -> Unit>()
    private var started = false

    @Volatile
    private var rules: List<UblacklistRule> = emptyList()

    @Volatile
    private var cachedScript: String? = null

    @Volatile
    var enabled: Boolean = prefs.searchFilterEnabled
        private set

    @Volatile
    var subscriptions: List<Subscription> = loadSubscriptions()
        private set

    @Volatile
    var updating: Boolean = false
        private set

    val ruleCount: Int get() = rules.size

    // --- Main-thread API ----------------------------------------------------------------------

    /** Loads the saved lists and refreshes stale ones. Safe to call repeatedly. */
    fun start() {
        if (started) return
        started = true
        worker.execute { rebuild(); refresh(force = false) }
    }

    fun setEnabled(on: Boolean) {
        if (on == enabled) return
        enabled = on
        prefs.searchFilterEnabled = on
        worker.execute { rebuild() }
        notifyListeners()
    }

    fun updateNow() {
        worker.execute { refresh(force = true) }
    }

    /** Subscribes to [url]; false when it is already in the list. */
    fun addSubscription(url: String): Boolean {
        if (subscriptions.any { it.url == url }) return false
        val id = UUID.randomUUID().toString()
        worker.execute {
            mutate { it + Subscription(id = id, url = url) }
            refresh(force = true, onlyId = id)
        }
        return true
    }

    fun removeSubscription(id: String) {
        worker.execute {
            mutate { list -> list.filterNot { it.id == id } }
            listFile(id).delete()
            rebuild()
        }
    }

    fun setSubscriptionEnabled(id: String, on: Boolean) {
        worker.execute {
            mutate { list -> list.map { if (it.id == id) it.copy(enabled = on) else it } }
            if (!(on && refresh(force = false, onlyId = id))) rebuild()
        }
    }

    /**
     * Replaces the lists with those of a backup (#95), throwing if they cannot be saved. Not on the
     * worker, which may be busy downloading; [onSettingsRestored] then puts them to use.
     */
    @Synchronized
    fun replaceSubscriptions(lists: List<Subscription>) {
        writeAtomically(stateFile, encode(lists))
        subscriptions = lists
    }

    /** Takes over the switches from the prefs and the lists from [replaceSubscriptions]. */
    fun onSettingsRestored() {
        enabled = prefs.searchFilterEnabled
        worker.execute {
            val files = subscriptions.mapTo(HashSet()) { listFile(it.id).name }
            dir.listFiles { file -> file.name.endsWith(".txt") && file.name !in files }?.forEach { it.delete() }
        }
        // Before start() there is nothing to rebuild yet.
        if (started) worker.execute { rebuild(); refresh(force = false) }
        notifyListeners()
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    // --- Page hook ----------------------------------------------------------------------------

    /** True for Google / Bing / DuckDuckGo search result pages. */
    fun isSearchResultsPage(url: String?): Boolean {

        if (url == null) return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        if (uri.scheme != "https" && uri.scheme != "http") return false
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path.orEmpty()
        return when {
            GOOGLE_HOST_RE.containsMatchIn(host) -> path.startsWith("/search")
            host == "bing.com" || host.endsWith(".bing.com") -> path.startsWith("/search")
            host == "duckduckgo.com" || host.endsWith(".duckduckgo.com") -> true
            else -> false
        }
    }

    /** Injects the hiding script when [url] is a search results page and rules are loaded. */
    fun onPageFinished(view: WebView, url: String?) {
        if (!enabled || !isSearchResultsPage(url)) return
        val script = cachedScript ?: return
        view.evaluateJavascript(script, null)
    }

    // --- Worker thread ------------------------------------------------------------------------

    private fun listFile(id: String) = File(dir, "$id.txt")

    private fun loadSubscriptions(): List<Subscription> {
        if (!stateFile.exists()) return DEFAULT_SUBSCRIPTIONS
        return runCatching { decode(stateFile.readText(Charsets.UTF_8)) }
            .getOrElse { DEFAULT_SUBSCRIPTIONS }
            .ifEmpty { DEFAULT_SUBSCRIPTIONS }
    }

    @Synchronized
    private fun mutate(transform: (List<Subscription>) -> List<Subscription>) {
        val updated = transform(subscriptions)
        subscriptions = updated
        runCatching { writeAtomically(stateFile, encode(updated)) }
            .onFailure { Log.w(TAG, "save failed", it) }
        notifyListeners()
    }

    /** Re-parses every enabled list on disk and swaps the rules in. */
    private fun rebuild() {
        if (!enabled) {
            rules = emptyList()
            cachedScript = null
            return
        }
        val t0 = System.currentTimeMillis()
        val parsed = ArrayList<UblacklistRule>()
        val counts = HashMap<String, Int>()
        for (s in subscriptions) {
            if (!s.enabled) continue
            val file = listFile(s.id)
            if (!file.exists()) continue
            runCatching {
                file.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    val list = UblacklistRules.parse(lines)
                    counts[s.id] = list.size
                    parsed.addAll(list)
                }
            }.onFailure { Log.w(TAG, "parse failed: ${s.url}", it) }
        }
        rules = parsed
        cachedScript = if (parsed.isEmpty()) null else buildScript(parsed)
        Log.i(TAG, "built ${parsed.size} rules in ${System.currentTimeMillis() - t0} ms")
        if (subscriptions.any { s -> counts[s.id]?.let { it != s.ruleCount } == true }) {
            mutate { list -> list.map { s -> counts[s.id]?.let { s.copy(ruleCount = it) } ?: s } }
        }
    }

    /**
     * Downloads enabled lists that are stale ([force]: all of them), then rebuilds if any
     * changed. Returns whether a rebuild happened.
     */
    private fun refresh(force: Boolean, onlyId: String? = null): Boolean {
        val now = System.currentTimeMillis()
        val due = subscriptions.filter { s ->
            s.enabled && (onlyId == null || s.id == onlyId) &&
                (force || (s.isStale(now) && now - s.lastAttempt >= RETRY_INTERVAL_MS))
        }
        if (due.isEmpty()) return false
        updating = true
        notifyListeners()
        var changed = false
        for (s in due) {
            val ok = runCatching { download(s) }.onFailure { Log.w(TAG, "download failed: ${s.url}", it) }.isSuccess
            val attempt = System.currentTimeMillis()
            mutate { list ->
                list.map { cur ->
                    if (cur.id != s.id) return@map cur
                    if (ok) {
                        cur.copy(title = cur.title.ifBlank { urlTitle(s.url) }, lastUpdated = attempt, lastAttempt = attempt, failed = false)
                    } else {
                        cur.copy(lastAttempt = attempt, failed = true)
                    }
                }
            }
            if (ok) changed = true
        }
        updating = false
        if (changed) rebuild() else notifyListeners()
        return changed
    }

    private fun download(s: Subscription) {
        dir.mkdirs()
        val connection = URL(s.url).openConnection() as HttpURLConnection
        val tmp = File(dir, "${s.id}.txt.download")
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "tobira")
            val code = connection.responseCode
            if (code !in 200..299) error("HTTP $code")
            if (connection.contentLengthLong > MAX_LIST_BYTES) error("rule list too large")
            connection.inputStream.use { input ->
                tmp.outputStream().use { sink ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        check(total <= MAX_LIST_BYTES) { "rule list too large" }
                        sink.write(buffer, 0, read)
                    }
                }
            }
            val head = tmp.inputStream().use { input ->
                val buf = ByteArray(4096)
                val n = input.read(buf).coerceAtLeast(0)
                String(buf, 0, n, Charsets.UTF_8)
            }
            // Reject HTML error pages before they replace a good cached copy.
            if (head.trimStart('﻿', ' ', '\r', '\n', '\t').startsWith("<")) error("not a rule list")
            val target = listFile(s.id)
            if (!tmp.renameTo(target)) tmp.copyTo(target, overwrite = true)
        } finally {
            tmp.delete()
            connection.disconnect()
        }
    }

    private fun notifyListeners() {
        mainHandler.post { listeners.forEach { it() } }
    }

    // --- Injection script ---------------------------------------------------------------------

    private fun buildScript(ruleList: List<UblacklistRule>): String {
        val json = UblacklistRules.toJsJson(ruleList)
        return """
            (function () {
              if (window.__tobiraSearchFilter) return;
              var rules = $json;
              var exceptions = [];
              var blocks = [];
              for (var i = 0; i < rules.length; i++) {
                try {
                  var re = new RegExp(rules[i].r);
                  if (rules[i].x) exceptions.push(re);
                  else blocks.push(re);
                } catch (e) {}
              }
              function normalize(u) {
                var m = /^([a-z]+:\/\/[^\/?#]*)/i.exec(u);
                return m ? m[1].toLowerCase() + u.slice(m[1].length) : u;
              }
              function blocked(url) {
                if (!url) return false;
                var u = normalize(url);
                for (var i = 0; i < exceptions.length; i++) if (exceptions[i].test(u)) return false;
                for (var j = 0; j < blocks.length; j++) if (blocks[j].test(u)) return true;
                return false;
              }
              function targetUrl(a) {
                var href = a.href;
                if (!href) return null;
                var m = href.match(/^https?:\/\/(?:www\.)?google\.[a-z.]+\/url\?(?:.*&)?q=([^&]+)/);
                if (m) { try { return decodeURIComponent(m[1]); } catch (e) { return m[1]; } }
                return href;
              }
              var hidden = 0;
              function hide(el) {
                if (!el || el.getAttribute('data-tobira-hidden')) return;
                el.setAttribute('data-tobira-hidden', '1');
                el.style.display = 'none';
                hidden++;
              }
              var host = location.hostname.toLowerCase();
              var isGoogle = /(^|\.)google\.[a-z.]+$/.test(host);
              var isBing = /(^|\.)bing\.com$/.test(host);
              var isDdg = /(^|\.)duckduckgo\.com$/.test(host);
              function linkOf(block) {
                if (isGoogle) {
                  // PC版はh3、スマホ版は role="heading" の見出しを含むリンクがタイトル
                  var h = block.querySelector('a h3, a [role="heading"]');
                  return h ? h.closest('a') : null;
                }
                if (isBing) return block.querySelector('h2 a');
                if (isDdg) return block.querySelector('[data-testid="result-title-a"], .result__a');
                return null;
              }
              function scan() {
                var blocks = [];
                if (isGoogle) blocks = document.querySelectorAll('#search div.g, #search div.MjjYud, div.g');
                else if (isBing) blocks = document.querySelectorAll('li.b_algo');
                else if (isDdg) blocks = document.querySelectorAll('[data-testid="result"], .result');
                for (var i = 0; i < blocks.length; i++) {
                  if (blocks[i].getAttribute('data-tobira-hidden')) continue;
                  var a = linkOf(blocks[i]);
                  if (a && blocked(targetUrl(a))) hide(blocks[i]);
                }
                window.__tobiraSearchFilter = { hidden: hidden };
              }
              scan();
              var queued = false;
              new MutationObserver(function () {
                if (queued) return;
                queued = true;
                setTimeout(function () { queued = false; scan(); }, 200);
              }).observe(document.documentElement, { childList: true, subtree: true });
            })()
        """.trimIndent()
    }

    private fun encode(subscriptions: List<Subscription>): String {
        val array = JSONArray()
        for (s in subscriptions) {
            array.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("url", s.url)
                    put("title", s.title)
                    put("enabled", s.enabled)
                    put("lastUpdated", s.lastUpdated)
                    put("lastAttempt", s.lastAttempt)
                    put("failed", s.failed)
                    put("ruleCount", s.ruleCount)
                },
            )
        }
        return JSONObject().put("version", 1).put("lists", array).toString()
    }

    private fun decode(json: String): List<Subscription> {
        val array = JSONObject(json).optJSONArray("lists") ?: return emptyList()
        val seen = HashSet<String>()
        return buildList {
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { continue }
                val url = o.optString("url").ifBlank { continue }
                if (!seen.add(id)) continue
                add(
                    Subscription(
                        id = id,
                        url = url,
                        title = o.optString("title"),
                        enabled = o.optBoolean("enabled", true),
                        lastUpdated = o.optLong("lastUpdated"),
                        lastAttempt = o.optLong("lastAttempt"),
                        failed = o.optBoolean("failed"),
                        ruleCount = o.optInt("ruleCount"),
                    ),
                )
            }
        }
    }

    companion object {
        private const val TAG = "SearchResultFilter"
        private const val REFRESH_INTERVAL_MS = 24 * 3_600_000L
        private const val RETRY_INTERVAL_MS = 3_600_000L
        private const val MAX_LIST_BYTES = 32L * 1024 * 1024

        private val GOOGLE_HOST_RE = Regex("(^|\\.)google\\.[a-z.]+$")

        private val PUBLIC_DEFAULT_URLS: List<String> = listOf(
            "https://raw.githubusercontent.com/popcar2/BadWebsiteBlocklist/refs/heads/main/uBlacklist.txt",
            "https://raw.githubusercontent.com/agsimmons/ai-content-blocklist/refs/heads/main/uBlacklist.txt",
            "https://raw.githubusercontent.com/arosh/ublacklist-github-translation/master/uBlacklist.txt",
            "https://raw.githubusercontent.com/arosh/ublacklist-stackoverflow-translation/master/uBlacklist.txt",
        )

        /** Initial subscription URLs from #70, plus any contributed by installed extensions. */
        val DEFAULT_SUBSCRIPTIONS: List<Subscription> =
            (Extensions.installed.flatMap { it.defaultSearchFilterUrls } + PUBLIC_DEFAULT_URLS)
                .distinct()
                .mapIndexed { index, url -> Subscription(id = "default_$index", url = url) }

        /**
         * The lists of a backup (#95). Lists already here keep their downloaded rules. IDs name
         * files, so they never come from the backup.
         */
        fun fromBackup(current: List<Subscription>, entries: List<ListEntry>): List<Subscription> {
            val known = (current + DEFAULT_SUBSCRIPTIONS).distinctBy { it.url }.associateBy { it.url }
            return entries.map { entry ->
                (known[entry.url] ?: Subscription(id = UUID.randomUUID().toString(), url = entry.url))
                    .copy(title = entry.title, enabled = entry.enabled)
            }
        }

        /**
         * Title saved for a downloaded list. It is in saved files and backups, so it stays as it is
         * in every language; [Subscription.displayName] translates it.
         */
        private fun urlTitle(url: String): String = UrlParts.host(url)?.let { "購読リスト ($it)" }.orEmpty()

        @Volatile
        private var instance: SearchResultFilter? = null

        fun get(context: Context): SearchResultFilter =
            instance ?: synchronized(this) {
                instance ?: SearchResultFilter(context.applicationContext).also { instance = it }
            }
    }
}
