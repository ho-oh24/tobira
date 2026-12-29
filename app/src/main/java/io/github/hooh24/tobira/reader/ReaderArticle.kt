package io.github.hooh24.tobira.reader

import org.json.JSONException
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** The text of a page without everything around it (#167). [content] is the page's own HTML: never trust it. */
data class ReaderArticle(
    val url: String,
    val title: String,
    val byline: String?,
    val siteName: String?,
    val language: String?,
    val rightToLeft: Boolean,
    val content: String,
    /** The WebView profile of a private tab (#88), or null. */
    val privateProfile: String?,
) {
    companion object {
        /**
         * Has the page's document read by Mozilla's Readability, whose source is [library]. Works on a
         * copy, so the page stays as it is.
         */
        fun script(library: String): String = """
            (function () {
              try {
                $library
                const reader = new Readability(document.cloneNode(true), {
                  maxElemsToParse: $MAX_ELEMENTS,
                  // The title is shown above already. Readability only notices that in Latin letters.
                  serializer: function (el) {
                    const heading = el.querySelector('h1,h2');
                    const title = (reader._articleTitle || '').trim();
                    if (heading && title && heading.textContent.trim() === title) heading.remove();
                    return el.innerHTML;
                  }
                });
                const article = reader.parse();
                if (!article || !article.content) return null;
                return {
                  title: article.title, byline: article.byline, siteName: article.siteName,
                  lang: article.lang || document.documentElement.lang, dir: article.dir,
                  length: article.length, content: article.content
                };
              } catch (e) {
                return null;
              }
            })()
        """.trimIndent()

        /** From what [script] returned as WebView hands it over; null if the page has no article. */
        fun parse(result: String?, url: String, pageTitle: String, privateProfile: String?): ReaderArticle? {
            val json = try {
                JSONObject(result.orEmpty())
            } catch (_: JSONException) {
                return null
            }
            fun text(key: String) = json.optString(key).trim().takeIf { it.isNotEmpty() && !json.isNull(key) }
            val content = text("content") ?: return null
            if (json.optInt("length") < MIN_LENGTH) return null
            return ReaderArticle(
                url = url,
                title = text("title") ?: pageTitle,
                byline = text("byline"),
                siteName = text("siteName"),
                language = text("lang")?.takeIf { LANGUAGE.matches(it) },
                rightToLeft = text("dir").equals("rtl", ignoreCase = true),
                content = content,
                privateProfile = privateProfile,
            )
        }

        private const val MAX_ELEMENTS = 100_000

        /** In characters; below it there is nothing to read. */
        private const val MIN_LENGTH = 100
        private val LANGUAGE = Regex("[A-Za-z0-9-]{1,35}")
    }
}

/** Articles being read. They stay in memory: too large for an intent, and private ones must not reach the disk. */
object ReaderArticles {
    private val open = ConcurrentHashMap<String, ReaderArticle>()

    fun put(article: ReaderArticle): String = UUID.randomUUID().toString().also { open[it] = article }

    fun get(id: String?): ReaderArticle? = id?.let { open[it] }

    fun remove(id: String?) {
        if (id != null) open.remove(id)
    }
}
