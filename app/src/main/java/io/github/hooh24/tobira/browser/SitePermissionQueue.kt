package io.github.hooh24.tobira.browser

/**
 * Decides sites' requests for the camera, microphone and location (#86), one at a time: first by
 * the user's answer for the site, then by the app's own Android permissions. Each request is
 * answered exactly once, whatever happens to its page. Main thread only.
 */
class SitePermissionQueue(
    private val memory: SitePermissionMemory,
    private val host: Host,
) {
    interface Host {
        /** Whether the user is looking at the tab's page. Requests of other tabs wait. */
        fun isTabShown(tabId: String): Boolean
        /** Leads to one [answer] for [prompt], unless [hidePrompt] comes first. */
        fun showPrompt(prompt: Prompt)
        fun hidePrompt()
        fun hasAndroidPermission(permission: SitePermission): Boolean
        /** Leads to one [onAndroidPermissionResult], after this call has returned. */
        fun requestAndroidPermissions(permissions: Set<SitePermission>)
        /** Android will not ask about [permissions] again; only its settings can allow them. */
        fun showAndroidBlocked(permissions: Set<SitePermission>)
    }

    /** With [canRemember] off, an answer lasts only as long as the page. */
    class Prompt(val origin: String, val permissions: Set<SitePermission>, val canRemember: Boolean)

    /** [ALLOW_ONCE] lasts until the tab leaves or reloads the page; [DISMISS] denies this time only. */
    enum class Answer { ALLOW, ALLOW_ONCE, DENY, DISMISS }

    private class Request(
        val token: Any,
        val tabId: String,
        val origin: String,
        val permissions: Set<SitePermission>,
        val useMemory: Boolean,
        val respond: (Boolean) -> Unit,
    )

    /** What lasts as long as the page in a tab. */
    private class PageState {
        val allowedOnce = mutableSetOf<Pair<String, SitePermission>>()
        val blockedShown = mutableSetOf<SitePermission>()
    }

    /** Every request not answered yet, including [active]. */
    private val requests = mutableListOf<Request>()
    private val pages = HashMap<String, PageState>()

    /** The request the user is being asked about, by [prompt] or by Android. */
    private var active: Request? = null
    private var prompt: Prompt? = null
    /** Android's own dialog is up. It cannot be taken down, and only one can be up at a time. */
    private var askingAndroid = false
    private var closed = false

    /**
     * Calls [respond] once, now or later. [token] identifies the request for [cancel]. With
     * [useMemory] off (private tabs), remembered answers are neither used nor added.
     */
    fun submit(
        token: Any,
        tabId: String,
        rawOrigin: String?,
        permissions: Set<SitePermission>,
        useMemory: Boolean,
        respond: (Boolean) -> Unit,
    ) {
        val origin = SiteOrigin.secureOrNull(rawOrigin)
        if (closed || origin == null || permissions.isEmpty()) {
            respond(false)
            return
        }
        val request = Request(token, tabId, origin, permissions, useMemory, respond)
        if (isDenied(request)) {
            respond(false)
            return
        }
        requests.add(request)
        advance()
    }

    fun answer(answered: Prompt, answer: Answer) {
        if (answered !== prompt) return
        val request = active ?: return
        prompt = null
        when (answer) {
            Answer.ALLOW, Answer.ALLOW_ONCE -> {
                for (permission in answered.permissions) {
                    if (answer == Answer.ALLOW && request.useMemory) {
                        memory.remember(request.origin, permission, true)
                    } else {
                        page(request.tabId).allowedOnce.add(request.origin to permission)
                    }
                }
                checkAndroid(request)
            }
            Answer.DENY -> {
                if (request.useMemory) {
                    answered.permissions.forEach { memory.remember(request.origin, it, false) }
                }
                finish(request, false)
            }
            Answer.DISMISS -> finish(request, false)
        }
        advance()
    }

    /** [blocked]: those Android refused without asking, or will not ask about again. */
    fun onAndroidPermissionResult(blocked: Set<SitePermission>) {
        if (!askingAndroid) return
        askingAndroid = false
        // Null if the page went away meanwhile.
        active?.let { request ->
            val missing = missingAndroidPermissions(request)
            finish(request, missing.isEmpty())
            val shown = page(request.tabId).blockedShown
            val toShow = missing.intersect(blocked) - shown
            if (toShow.isNotEmpty()) {
                shown.addAll(toShow)
                host.showAndroidBlocked(toShow)
            }
        }
        advance()
    }

    /** Call when the answer of [Host.isTabShown] may have changed. */
    fun onShownTabChanged() {
        val request = active
        if (request != null && prompt != null && !host.isTabShown(request.tabId)) {
            // Asked again once its tab is back.
            active = null
            prompt = null
            host.hidePrompt()
        }
        advance()
    }

    /** The page no longer wants an answer to the requests submitted with [token]. */
    fun cancel(token: Any) = cancelAll { it.token == token }

    /** The tab leaves its page, or is gone. */
    fun endPage(tabId: String) {
        pages.remove(tabId)
        cancelAll { it.tabId == tabId }
    }

    /** Denies everything, now and from here on. */
    fun close() {
        closed = true
        pages.clear()
        cancelAll { true }
    }

    private fun cancelAll(matches: (Request) -> Boolean) {
        val cancelled = requests.filter(matches)
        if (cancelled.isEmpty()) return
        if (prompt != null && active in cancelled) {
            prompt = null
            host.hidePrompt()
        }
        cancelled.forEach { finish(it, false) }
        advance()
    }

    private fun advance() {
        while (!closed && active == null && !askingAndroid) {
            val request = requests.firstOrNull { host.isTabShown(it.tabId) } ?: return
            val undecided = request.permissions.filterTo(mutableSetOf()) { isAllowed(request, it) == null }
            when {
                isDenied(request) -> finish(request, false)
                undecided.isEmpty() -> checkAndroid(request)
                else -> {
                    val asked = Prompt(request.origin, undecided, canRemember = request.useMemory)
                    active = request
                    prompt = asked
                    host.showPrompt(asked)
                }
            }
        }
    }

    /** The site may have it all; what is left is whether the app may. */
    private fun checkAndroid(request: Request) {
        val missing = missingAndroidPermissions(request)
        if (missing.isEmpty()) {
            finish(request, true)
            return
        }
        active = request
        askingAndroid = true
        host.requestAndroidPermissions(missing)
    }

    /** [Request.respond] can lead straight to another [submit], so it comes last. */
    private fun finish(request: Request, allowed: Boolean) {
        if (!requests.remove(request)) return
        if (active === request) active = null
        request.respond(allowed)
    }

    private fun missingAndroidPermissions(request: Request): Set<SitePermission> =
        request.permissions.filterNotTo(mutableSetOf()) { host.hasAndroidPermission(it) }

    private fun isDenied(request: Request): Boolean =
        request.permissions.any { isAllowed(request, it) == false }

    private fun isAllowed(request: Request, permission: SitePermission): Boolean? {
        if (pages[request.tabId]?.allowedOnce?.contains(request.origin to permission) == true) return true
        return if (request.useMemory) memory.isAllowed(request.origin, permission) else null
    }

    private fun page(tabId: String): PageState = pages.getOrPut(tabId) { PageState() }

    companion object {
        private const val NO_DIALOG_MS = 1000L

        /**
         * Whether a permission just refused will not be asked about again. Android only tells
         * whether to explain it ([rationaleBefore], [rationaleAfter]): true after the first refusal,
         * false after the final one, but also false if its dialog was closed without an answer. An
         * answer sooner than anyone could give one means there was no dialog.
         */
        fun isAndroidBlocked(rationaleBefore: Boolean, rationaleAfter: Boolean, elapsedMs: Long): Boolean =
            !rationaleAfter && (rationaleBefore || elapsedMs < NO_DIALOG_MS)
    }
}
