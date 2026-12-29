package io.github.hooh24.tobira.reader

/** The page the reader shows (#167). */
object ReaderHtml {

    /** CSS colors. */
    data class Colors(
        val background: String,
        val text: String,
        val strong: String,
        val secondary: String,
        val border: String,
        val accent: String,
    )

    /**
     * The policy keeps whatever is left in the article from running or embedding anything; scripts
     * are off in the WebView as well.
     */
    private const val POLICY =
        "default-src 'none'; img-src * data: blob:; media-src * data: blob:; style-src 'unsafe-inline'; " +
            "form-action 'none'; base-uri 'none'"

    fun build(article: ReaderArticle, colors: Colors): String {
        val source = listOfNotNull(article.siteName, article.byline).distinct().joinToString(" · ")
        val direction = if (article.rightToLeft) "rtl" else "auto"
        return """
            <!doctype html>
            <html lang="${escape(article.language.orEmpty())}" dir="$direction">
            <head>
            <meta charset="utf-8">
            <meta http-equiv="Content-Security-Policy" content="$POLICY">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>${escape(article.title)}</title>
            <style>${css(colors)}</style>
            </head>
            <body>
            <header>
            <h1>${escape(article.title)}</h1>
            ${if (source.isEmpty()) "" else "<p>${escape(source)}</p>"}
            </header>
            <main>
        """.trimIndent() + article.content + "</main></body></html>"
    }

    fun color(argb: Int): String = "#%06X".format(argb and 0xFFFFFF)

    internal fun escape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun css(c: Colors) = """
        html { background: ${c.background}; -webkit-text-size-adjust: 100%; }
        body { margin: 0 auto; max-width: 42em; padding: 20px 20px 64px; color: ${c.text};
          font: 17px/1.85 sans-serif; overflow-wrap: anywhere; }
        h1, h2, h3, h4, h5, h6 { color: ${c.strong}; line-height: 1.4; margin: 1.6em 0 .6em; }
        header { border-bottom: 1px solid ${c.border}; margin-bottom: 1.4em; }
        header h1 { font-size: 1.45em; margin: 0 0 .4em; }
        header p { color: ${c.secondary}; font-size: .85em; margin: 0 0 1em; }
        main h1 { font-size: 1.35em; } main h2 { font-size: 1.25em; } main h3 { font-size: 1.1em; }
        p { margin: 0 0 1.1em; }
        a { color: ${c.accent}; }
        img, video, svg { max-width: 100%; height: auto; }
        figure { margin: 1.4em 0; }
        figcaption { color: ${c.secondary}; font-size: .85em; }
        blockquote { border-inline-start: 3px solid ${c.border}; color: ${c.secondary}; margin: 1.2em 0; padding-inline-start: 1em; }
        pre, code { font-family: monospace; font-size: .9em; }
        pre { border: 1px solid ${c.border}; border-radius: 6px; overflow-x: auto; padding: 12px; overflow-wrap: normal; }
        table { border-collapse: collapse; display: block; overflow-x: auto; }
        td, th { border: 1px solid ${c.border}; padding: 6px 10px; }
        hr { border: 0; border-top: 1px solid ${c.border}; }
        iframe, object, embed, form { display: none; }
    """.trimIndent()
}
