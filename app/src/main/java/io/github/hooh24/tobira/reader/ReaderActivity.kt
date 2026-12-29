package io.github.hooh24.tobira.reader

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.result.contract.ActivityResultContract
import io.github.hooh24.tobira.R
import io.github.hooh24.tobira.adblock.AdBlocker
import io.github.hooh24.tobira.browser.ExternalNavigator
import io.github.hooh24.tobira.browser.TextZoomController
import io.github.hooh24.tobira.browser.TobiraWebView
import io.github.hooh24.tobira.databinding.ActivityReaderBinding
import io.github.hooh24.tobira.settings.SettingsBaseActivity
import io.github.hooh24.tobira.storage.BrowserPrefs
import io.github.hooh24.tobira.theme.themeColor
import java.io.ByteArrayInputStream

/** Shows an article on its own (#167). A link in it is handed back to the browser. */
class ReaderActivity : SettingsBaseActivity() {

    /** A link that was followed, and whether it came from a private tab (#88). */
    class Followed(val url: String, val isPrivate: Boolean)

    /** Takes the id of an article in [ReaderArticles]. */
    class Contract : ActivityResultContract<String, Followed?>() {
        override fun createIntent(context: Context, input: String): Intent =
            Intent(context, ReaderActivity::class.java).putExtra(EXTRA_ARTICLE, input)

        override fun parseResult(resultCode: Int, intent: Intent?): Followed? {
            val url = intent?.dataString ?: return null
            if (resultCode != Activity.RESULT_OK) return null
            return Followed(url, intent.getBooleanExtra(EXTRA_PRIVATE, false))
        }
    }

    private var webView: WebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val article = ReaderArticles.get(intent.getStringExtra(EXTRA_ARTICLE))
        if (article == null) {
            // The process was killed meanwhile.
            finish()
            return
        }
        if (article.privateProfile != null) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        val binding = ActivityReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupScreen(
            binding.root,
            binding.header,
            R.string.menu_reader,
            R.drawable.ic_share,
            R.string.menu_share,
        ) { ExternalNavigator.shareUrl(this, article.url, article.title) }
        binding.header.txtSettingsTitle.text = Uri.parse(article.url).host ?: getString(R.string.menu_reader)

        val page = TobiraWebView(this, article.privateProfile)
        page.setBackgroundColor(getColor(R.color.bg_canvas))
        page.settings.apply {
            javaScriptEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
        }
        TextZoomController(BrowserPrefs(this).textZoom).init(page.settings)
        page.webViewClient = Client(article)
        binding.readerPage.addView(page, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        webView = page
        // The page's address makes its images load as they do there.
        page.loadDataWithBaseURL(article.url, ReaderHtml.build(article, colors()), "text/html", "utf-8", null)
    }

    private fun colors() = ReaderHtml.Colors(
        background = ReaderHtml.color(getColor(R.color.bg_canvas)),
        text = ReaderHtml.color(getColor(R.color.text_primary)),
        strong = ReaderHtml.color(getColor(R.color.text_strong)),
        secondary = ReaderHtml.color(getColor(R.color.text_secondary)),
        border = ReaderHtml.color(getColor(R.color.border_subtle)),
        accent = ReaderHtml.color(themeColor(R.attr.themeAccent)),
    )

    override fun onDestroy() {
        if (isFinishing) ReaderArticles.remove(intent.getStringExtra(EXTRA_ARTICLE))
        webView?.let {
            (it.parent as? ViewGroup)?.removeView(it)
            it.destroy()
        }
        webView = null
        super.onDestroy()
    }

    private inner class Client(private val article: ReaderArticle) : WebViewClient() {
        private val adBlocker = AdBlocker.get(this@ReaderActivity)

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url
            val scheme = url.scheme?.lowercase()
            // To a footnote, say.
            if (url.fragment != null && url.toString().substringBefore('#') == article.url.substringBefore('#')) return false
            if ((scheme == "http" || scheme == "https") && request.hasGesture()) {
                setResult(
                    RESULT_OK,
                    Intent().setData(url).putExtra(EXTRA_PRIVATE, article.privateProfile != null),
                )
                finish()
            }
            return true
        }

        /** On a background thread. */
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            if (!request.isForMainFrame && adBlocker.shouldBlock(article.url, request)) {
                WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            } else {
                null
            }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            finish()
            return true
        }
    }

    private companion object {
        const val EXTRA_ARTICLE = "io.github.hooh24.tobira.extra.ARTICLE"
        const val EXTRA_PRIVATE = "io.github.hooh24.tobira.extra.PRIVATE"
    }
}
