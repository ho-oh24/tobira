package io.github.hooh24.tobira.browser

import io.github.hooh24.tobira.browser.SitePermission.CAMERA
import io.github.hooh24.tobira.browser.SitePermission.LOCATION
import io.github.hooh24.tobira.browser.SitePermission.MICROPHONE
import io.github.hooh24.tobira.browser.SitePermissionQueue.Answer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SitePermissionQueueTest {

    private val site = "https://example.com"

    private class FakeMemory : SitePermissionMemory {
        val answers = mutableMapOf<Pair<String, SitePermission>, Boolean>()
        override fun isAllowed(origin: String, permission: SitePermission) = answers[origin to permission]
        override fun remember(origin: String, permission: SitePermission, allowed: Boolean) {
            answers[origin to permission] = allowed
        }
    }

    private class FakeHost : SitePermissionQueue.Host {
        var shownTab: String? = "tab"
        val granted = mutableSetOf(CAMERA, MICROPHONE, LOCATION)
        var prompt: SitePermissionQueue.Prompt? = null
        var promptCount = 0
        val androidRequests = mutableListOf<Set<SitePermission>>()
        val blockedShown = mutableListOf<Set<SitePermission>>()

        override fun isTabShown(tabId: String) = tabId == shownTab
        override fun showPrompt(prompt: SitePermissionQueue.Prompt) {
            check(this.prompt == null) { "two prompts at once" }
            this.prompt = prompt
            promptCount++
        }
        override fun hidePrompt() {
            prompt = null
        }
        override fun hasAndroidPermission(permission: SitePermission) = permission in granted
        override fun requestAndroidPermissions(permissions: Set<SitePermission>) {
            androidRequests.add(permissions)
        }
        override fun showAndroidBlocked(permissions: Set<SitePermission>) {
            blockedShown.add(permissions)
        }
    }

    private val memory = FakeMemory()
    private val host = FakeHost()
    private val queue = SitePermissionQueue(memory, host)

    /** Returns the responses given so far; must never hold more than one. */
    private fun submit(
        vararg permissions: SitePermission,
        token: Any = Any(),
        tab: String = "tab",
        origin: String? = site,
        useMemory: Boolean = true,
        onRespond: () -> Unit = {},
    ): List<Boolean> {
        val responses = mutableListOf<Boolean>()
        queue.submit(token, tab, origin, permissions.toSet(), useMemory) {
            responses.add(it)
            onRespond()
        }
        return responses
    }

    /** As the dialog does: it is gone by the time its answer arrives. */
    private fun answer(answer: Answer) {
        val prompt = host.prompt!!
        host.prompt = null
        queue.answer(prompt, answer)
    }

    @Test
    fun allowIsRememberedForOriginAndPermission() {
        val first = submit(CAMERA)
        assertEquals(site, host.prompt!!.origin)
        assertEquals(setOf(CAMERA), host.prompt!!.permissions)
        answer(Answer.ALLOW)
        assertEquals(listOf(true), first)

        assertEquals(listOf(true), submit(CAMERA))
        assertEquals(1, host.promptCount)

        submit(CAMERA, origin = "https://example.com:8443")
        assertEquals(2, host.promptCount)
        answer(Answer.DISMISS)
        submit(LOCATION)
        assertEquals(3, host.promptCount)
    }

    @Test
    fun denyIsRememberedButDismissIsNot() {
        val dismissed = submit(LOCATION)
        answer(Answer.DISMISS)
        assertEquals(listOf(false), dismissed)
        assertTrue(memory.answers.isEmpty())

        val denied = submit(LOCATION)
        answer(Answer.DENY)
        assertEquals(listOf(false), denied)
        assertEquals(listOf(false), submit(LOCATION))
        assertEquals(2, host.promptCount)
    }

    @Test
    fun allowOnceLastsUntilThePageEnds() {
        val first = submit(CAMERA)
        answer(Answer.ALLOW_ONCE)
        assertEquals(listOf(true), first)
        assertTrue(memory.answers.isEmpty())
        assertEquals(listOf(true), submit(CAMERA))

        host.shownTab = "other"
        submit(CAMERA, tab = "other")
        assertEquals(2, host.promptCount)
        answer(Answer.DISMISS)

        host.shownTab = "tab"
        queue.endPage("tab")
        submit(CAMERA)
        assertEquals(3, host.promptCount)
    }

    @Test
    fun withoutMemoryAnswersAreNeitherUsedNorKept() {
        memory.answers[site to CAMERA] = true
        val denied = submit(CAMERA, useMemory = false)
        assertFalse(host.prompt!!.canRemember)
        answer(Answer.DENY)
        assertEquals(listOf(false), denied)
        assertEquals(mapOf((site to CAMERA) to true), memory.answers)

        val allowed = submit(MICROPHONE, useMemory = false)
        answer(Answer.ALLOW)
        assertEquals(listOf(true), allowed)
        assertNull(memory.answers[site to MICROPHONE])
    }

    @Test
    fun asksOnlyAboutWhatIsUndecided() {
        memory.answers[site to CAMERA] = true
        val both = submit(CAMERA, MICROPHONE)
        assertEquals(setOf(MICROPHONE), host.prompt!!.permissions)
        answer(Answer.DENY)
        assertEquals(listOf(false), both)
        assertEquals(true, memory.answers[site to CAMERA])
        // One part denied: no use asking about the other.
        assertEquals(listOf(false), submit(MICROPHONE, LOCATION))
        assertEquals(1, host.promptCount)
    }

    @Test
    fun deniesInsecureOriginsAndUnsupportedRequestsWithoutAsking() {
        assertEquals(listOf(false), submit(CAMERA, origin = "http://example.com"))
        assertEquals(listOf(false), submit(CAMERA, origin = null))
        assertEquals(listOf(false), submit())
        assertEquals(0, host.promptCount)
    }

    @Test
    fun asksAndroidOnlyForWhatIsMissing() {
        host.granted.remove(MICROPHONE)
        val request = submit(CAMERA, MICROPHONE)
        assertTrue(host.androidRequests.isEmpty())
        answer(Answer.ALLOW)
        assertEquals(listOf(setOf(MICROPHONE)), host.androidRequests)
        assertTrue(request.isEmpty())

        host.granted.add(MICROPHONE)
        queue.onAndroidPermissionResult(emptySet())
        assertEquals(listOf(true), request)
        assertTrue(host.blockedShown.isEmpty())
    }

    @Test
    fun androidRefusalDeniesAndExplainsOncePerPage() {
        host.granted.clear()
        val first = submit(CAMERA)
        answer(Answer.ALLOW)
        queue.onAndroidPermissionResult(emptySet())
        assertEquals(listOf(false), first)
        assertTrue(host.blockedShown.isEmpty())

        repeat(2) {
            val again = submit(CAMERA)
            queue.onAndroidPermissionResult(setOf(CAMERA))
            assertEquals(listOf(false), again)
        }
        assertEquals(listOf(setOf(CAMERA)), host.blockedShown)

        queue.endPage("tab")
        submit(CAMERA)
        queue.onAndroidPermissionResult(setOf(CAMERA))
        assertEquals(2, host.blockedShown.size)
    }

    @Test
    fun simultaneousRequestsAreAskedOneByOne() {
        val first = submit(CAMERA)
        val same = submit(CAMERA)
        val other = submit(LOCATION)
        assertEquals(1, host.promptCount)
        answer(Answer.ALLOW)
        assertEquals(listOf(true), first)
        assertEquals(listOf(true), same)
        assertEquals(setOf(LOCATION), host.prompt!!.permissions)
        answer(Answer.DENY)
        assertEquals(listOf(false), other)
    }

    @Test
    fun respondingCanBringTheNextRequest() {
        var next: List<Boolean>? = null
        val first = submit(LOCATION, onRespond = { next = submit(CAMERA) })
        answer(Answer.DISMISS)
        assertEquals(listOf(false), first)
        assertEquals(setOf(CAMERA), host.prompt!!.permissions)
        answer(Answer.ALLOW)
        assertEquals(listOf(true), next)
    }

    @Test
    fun backgroundTabWaitsUntilShown() {
        memory.answers[site to LOCATION] = true
        val asked = submit(CAMERA, tab = "back")
        val remembered = submit(LOCATION, tab = "back")
        assertNull(host.prompt)
        assertTrue(remembered.isEmpty())

        host.shownTab = "back"
        queue.onShownTabChanged()
        answer(Answer.ALLOW)
        assertEquals(listOf(true), asked)
        assertEquals(listOf(true), remembered)
    }

    @Test
    fun promptGoesAwayWithItsTabAndComesBack() {
        val request = submit(CAMERA)
        val stale = host.prompt!!
        host.shownTab = "other"
        queue.onShownTabChanged()
        assertNull(host.prompt)
        queue.answer(stale, Answer.ALLOW)
        assertTrue(request.isEmpty())
        assertTrue(memory.answers.isEmpty())

        host.shownTab = "tab"
        queue.onShownTabChanged()
        answer(Answer.ALLOW)
        assertEquals(listOf(true), request)
    }

    @Test
    fun cancelledRequestIsDeniedOnceAndTheNextIsAsked() {
        val first = submit(CAMERA, token = "a")
        val stale = host.prompt!!
        val second = submit(LOCATION, token = "b")
        queue.cancel("a")
        queue.cancel("a")
        queue.answer(stale, Answer.ALLOW)
        assertEquals(listOf(false), first)
        assertTrue(memory.answers.isEmpty())
        assertEquals(setOf(LOCATION), host.prompt!!.permissions)
        answer(Answer.ALLOW)
        queue.cancel("b")
        assertEquals(listOf(true), second)
    }

    @Test
    fun pageEndingWhileAndroidAsks() {
        host.granted.clear()
        val gone = submit(CAMERA)
        answer(Answer.ALLOW_ONCE)
        queue.endPage("tab")
        assertEquals(listOf(false), gone)

        // Android's dialog is still up, so the next page's request has to wait for it.
        val next = submit(LOCATION)
        assertNull(host.prompt)
        queue.onAndroidPermissionResult(setOf(CAMERA))
        assertEquals(listOf(false), gone)
        assertTrue(host.blockedShown.isEmpty())
        assertEquals(setOf(LOCATION), host.prompt!!.permissions)
        assertTrue(next.isEmpty())
    }

    @Test
    fun endPageLeavesOtherTabsAlone() {
        val back = submit(CAMERA, tab = "back")
        val front = submit(CAMERA)
        queue.endPage("back")
        assertEquals(listOf(false), back)
        assertTrue(front.isEmpty())
        assertEquals(1, host.promptCount)
    }

    @Test
    fun closeDeniesEverything() {
        val front = submit(CAMERA)
        val back = submit(LOCATION, tab = "back")
        queue.close()
        assertNull(host.prompt)
        assertEquals(listOf(false), front)
        assertEquals(listOf(false), back)
        assertEquals(listOf(false), submit(CAMERA))
        assertEquals(1, host.promptCount)
    }

    @Test
    fun tellsAFinalRefusalFromAClosedDialog() {
        // First refusal; final refusal; asked after it; dialog closed without an answer.
        assertFalse(SitePermissionQueue.isAndroidBlocked(false, true, 5000))
        assertTrue(SitePermissionQueue.isAndroidBlocked(true, false, 5000))
        assertTrue(SitePermissionQueue.isAndroidBlocked(false, false, 100))
        assertFalse(SitePermissionQueue.isAndroidBlocked(false, false, 5000))
    }
}
