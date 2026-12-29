package io.github.hooh24.tobira.adblock

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebResourceRequest
import io.github.hooh24.tobira.browser.RequestFilter
import io.github.hooh24.tobira.storage.BrowserPrefs
import io.github.hooh24.tobira.storage.writeAtomically
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/**
 * Ad blocking by subscribed ABP filter lists (#7) and tracker blocking by built-in tracker lists
 * (#36), in one engine. Process-wide singleton. A list is active when it is enabled and, for an
 * ad list, the ad-block switch is on; tracker lists follow only their own switch.
 *
 * Downloads, parsing and every change to the subscription list run on one background thread;
 * the built [AbpFilterEngine] is swapped in through a volatile field, so [shouldBlock] (called on
 * WebView IO threads) never waits. Until the first build finishes every request is allowed.
 */
class AdBlocker private constructor(context: Context) : RequestFilter {

    private val prefs = BrowserPrefs(context)
    private val dir = File(context.filesDir, "adblock")
    private val stateFile = File(dir, "subscriptions.json")
    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "tobira-adblock").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<() -> Unit>()
    private var started = false

    @Volatile
    private var engine: AbpFilterEngine? = null

    @Volatile
    var enabled: Boolean = prefs.adBlockEnabled
        private set

    /** Nothing is blocked, trackers neither, until this is lifted or the app is gone (#163). */
    @Volatile
    var paused: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            notifyListeners()
        }

    @Volatile
    private var allowedHosts: Set<String> = prefs.adBlockAllowedHosts

    /** Snapshot for the settings screen; replaced (never mutated) on the worker thread. */
    @Volatile
    var subscriptions: List<FilterSubscription> = loadSubscriptions()
        private set

    @Volatile
    var updating: Boolean = false
        private set

    val allowedHostList: Set<String> get() = allowedHosts

    // --- RequestFilter (background threads) ---------------------------------------------------

    override fun shouldBlock(pageUrl: String?, request: WebResourceRequest): Boolean {
        if (paused) return false
        // Null while no list is active (both switches off).
        val filter = engine ?: return false
        val url = request.url?.toString() ?: return false
        if (!url.startsWith("http", ignoreCase = true) && !url.startsWith("ws", ignoreCase = true)) return false
        val isMainFrame = request.isForMainFrame
        val page = if (isMainFrame) url else pageUrl
        val pageHost = UrlParts.host(page)
        if (FilterLists.isHostAllowed(pageHost, allowedHosts)) return false
        val type = if (isMainFrame) {
            ResourceType.DOCUMENT
        } else if (url.startsWith("ws:", ignoreCase = true) || url.startsWith("wss:", ignoreCase = true)) {
            ResourceType.WEBSOCKET
        } else {
            val headers = request.requestHeaders.orEmpty()
            val fetchDest = header(headers, "Sec-Fetch-Dest")
            ResourceType.fromFetchDest(fetchDest)
                ?: ResourceType.infer(url, header(headers, "Accept"), fetchDest)
        }
        return filter.shouldBlock(url, page, type, pageHost)
    }

    private fun header(headers: Map<String, String>, name: String): String? =
        headers[name] ?: headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value

    // --- RequestFilter (main thread) ----------------------------------------------------------

    override fun cosmeticCss(pageUrl: String?): CosmeticCss? =
        if (isActiveFor(pageUrl)) engine?.cosmeticCss(pageUrl) else null

    // --- Main-thread API ----------------------------------------------------------------------

    /** Loads the saved lists and refreshes stale ones. Safe to call repeatedly. */
    fun start() {
        if (started) return
        started = true
        worker.execute { rebuild(); refresh(force = false, onlyId = null) }
    }

    /** Tracker blocking (#36): on while any built-in tracker list is enabled. */
    val trackerBlockEnabled: Boolean get() = subscriptions.any { it.tracker && it.enabled }

    fun setTrackerBlockEnabled(on: Boolean) {
        worker.execute {
            mutate { list -> list.map { if (it.tracker) it.copy(enabled = on) else it } }
            if (!(on && refresh(force = false, onlyId = null))) rebuild()
        }
    }

    fun setEnabled(on: Boolean) {
        if (on == enabled) return
        enabled = on
        prefs.adBlockEnabled = on
        worker.execute {
            // Off: rebuilds without the ad lists (null when trackers are off too, freeing memory).
            rebuild()
            if (on) refresh(force = false, onlyId = null)
        }
        notifyListeners()
    }

    /** Whether ads are blocked on the page at [url] (global switch, pause and per-site allow list). */
    fun isActiveFor(url: String?): Boolean =
        enabled && !paused && !FilterLists.isHostAllowed(UrlParts.host(url), allowedHosts)

    /** Flips blocking for [url]'s host; returns whether blocking is now on there. */
    fun toggleSite(url: String): Boolean {
        val host = UrlParts.host(url) ?: return isActiveFor(url)
        val current = allowedHosts
        val updated = if (FilterLists.isHostAllowed(host, current)) {
            current.filterNot { FilterLists.isHostAllowed(host, setOf(it)) }.toSet()
        } else {
            current + host
        }
        setAllowedHosts(updated)
        return !FilterLists.isHostAllowed(host, updated)
    }

    fun setAllowedHosts(hosts: Set<String>) {
        allowedHosts = hosts
        prefs.adBlockAllowedHosts = hosts
        notifyListeners()
    }

    fun updateNow() {
        worker.execute { refresh(force = true, onlyId = null) }
    }

    /** Subscribes to [url]; false when it is already in the list. */
    fun addSubscription(url: String): Boolean {
        if (subscriptions.any { it.url == url }) return false
        val id = UUID.randomUUID().toString()
        worker.execute {
            mutate { it + FilterSubscription(id = id, url = url) }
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
    fun replaceSubscriptions(lists: List<FilterSubscription>) {
        writeAtomically(stateFile, FilterLists.encode(lists))
        subscriptions = lists
    }

    /** Takes over the switches from the prefs and the lists from [replaceSubscriptions]. */
    fun onSettingsRestored() {
        enabled = prefs.adBlockEnabled
        allowedHosts = prefs.adBlockAllowedHosts
        worker.execute {
            val files = subscriptions.mapTo(HashSet()) { listFile(it.id).name }
            dir.listFiles { file -> file.name.endsWith(".txt") && file.name !in files }?.forEach { it.delete() }
        }
        // Before start() there is nothing to rebuild yet.
        if (started) worker.execute { rebuild(); refresh(force = false, onlyId = null) }
        notifyListeners()
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    // --- Worker thread ------------------------------------------------------------------------

    private fun listFile(id: String) = File(dir, "$id.txt")

    private fun loadSubscriptions(): List<FilterSubscription> {
        if (!stateFile.exists()) return FilterLists.DEFAULTS + FilterLists.TRACKERS
        return runCatching { FilterLists.withTrackers(FilterLists.decode(stateFile.readText(Charsets.UTF_8))) }
            .getOrElse { FilterLists.DEFAULTS + FilterLists.TRACKERS }
    }

    @Synchronized
    private fun mutate(transform: (List<FilterSubscription>) -> List<FilterSubscription>) {
        val updated = transform(subscriptions)
        subscriptions = updated
        runCatching { writeAtomically(stateFile, FilterLists.encode(updated)) }
            .onFailure { Log.w(TAG, "save failed", it) }
        notifyListeners()
    }

    /** Re-parses every enabled list on disk and swaps the engine in. */
    private fun isActive(s: FilterSubscription): Boolean = s.enabled && (s.tracker || enabled)

    private fun rebuild() {
        if (subscriptions.none { isActive(it) }) {
            engine = null
            return
        }
        val t0 = System.currentTimeMillis()
        val builder = AbpFilterEngine.Builder()
        val counts = HashMap<String, Int>()
        for (s in subscriptions) {
            if (!isActive(s)) continue
            val file = listFile(s.id)
            if (!file.exists()) continue
            runCatching {
                file.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    // Tracker lists only stop requests; hiding ad slots is up to the ad lists.
                    counts[s.id] = builder.addLines(lines, includeCosmetic = !s.tracker)
                }
            }.onFailure { Log.w(TAG, "parse failed: ${s.url}", it) }
        }
        engine = builder.build()
        Log.i(TAG, "built ${counts.values.sum()} rules in ${System.currentTimeMillis() - t0} ms")
        if (subscriptions.any { s -> counts[s.id]?.let { it != s.ruleCount } == true }) {
            mutate { list -> list.map { s -> counts[s.id]?.let { s.copy(ruleCount = it) } ?: s } }
        }
    }

    /**
     * Downloads enabled lists that are stale ([force]: all of them), then rebuilds if any
     * changed. Returns whether a rebuild happened.
     */
    private fun refresh(force: Boolean, onlyId: String?): Boolean {
        val now = System.currentTimeMillis()
        val due = subscriptions.filter { s ->
            isActive(s) && (onlyId == null || s.id == onlyId) &&
                (force || (s.isStale(now) && now - s.lastAttempt >= RETRY_INTERVAL_MS))
        }
        if (due.isEmpty()) return false
        updating = true
        notifyListeners()
        var changed = false
        for (s in due) {
            val result = runCatching { download(s) }
            result.onFailure { Log.w(TAG, "download failed: ${s.url}", it) }
            val attempt = System.currentTimeMillis()
            mutate { list ->
                list.map { cur ->
                    if (cur.id != s.id) return@map cur
                    val meta = result.getOrNull()
                    if (meta == null) {
                        cur.copy(lastAttempt = attempt, failed = true)
                    } else {
                        cur.copy(
                            title = cur.title.ifBlank { meta.title.orEmpty() },
                            lastUpdated = attempt,
                            lastAttempt = attempt,
                            failed = false,
                            expiresHours = meta.expiresHours ?: FilterLists.DEFAULT_EXPIRES_HOURS,
                        )
                    }
                }
            }
            if (result.isSuccess) changed = true
        }
        updating = false
        if (changed) rebuild() else notifyListeners()
        return changed
    }

    private fun download(s: FilterSubscription): FilterLists.Meta {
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
            if (connection.contentLengthLong > MAX_LIST_BYTES) error("filter list too large")
            connection.inputStream.use { input ->
                tmp.outputStream().use { sink ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        check(total <= MAX_LIST_BYTES) { "filter list too large" }
                        sink.write(buffer, 0, read)
                    }
                }
            }
            val head = tmp.inputStream().use { input ->
                val buf = ByteArray(4096)
                val n = input.read(buf).coerceAtLeast(0)
                String(buf, 0, n, Charsets.UTF_8)
            }
            if (!FilterLists.looksLikeFilterList(head)) error("not a filter list")
            val meta = tmp.bufferedReader(Charsets.UTF_8).useLines { FilterLists.parseMeta(it) }
            val target = listFile(s.id)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
            }
            return meta
        } finally {
            tmp.delete()
            connection.disconnect()
        }
    }

    private fun notifyListeners() {
        mainHandler.post { listeners.forEach { it() } }
    }

    companion object {
        private const val TAG = "AdBlocker"
        private const val RETRY_INTERVAL_MS = FilterSubscription.HOUR_MS
        private const val MAX_LIST_BYTES = 32L * 1024 * 1024

        @Volatile
        private var instance: AdBlocker? = null

        fun get(context: Context): AdBlocker =
            instance ?: synchronized(this) {
                instance ?: AdBlocker(context.applicationContext).also { instance = it }
            }
    }
}
