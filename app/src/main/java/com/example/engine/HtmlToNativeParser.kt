package com.example.engine

sealed class NativeUiNode {
    data class HeroBanner(
        val badge: String?,
        val title: String,
        val subtitle: String,
        val ctaLabel: String?
    ) : NativeUiNode()

    data class Heading(val level: Int, val text: String) : NativeUiNode()

    data class Paragraph(val text: String) : NativeUiNode()

    data class NativeCard(
        val title: String,
        val body: String,
        val actionLabel: String?,
        val actionScript: String?
    ) : NativeUiNode()

    data class ActionButton(
        val label: String,
        val actionScript: String?,
        val isPrimary: Boolean = true
    ) : NativeUiNode()

    data class InputField(
        val label: String,
        val placeholder: String,
        val inputType: String
    ) : NativeUiNode()

    data class ListGroup(val items: List<String>) : NativeUiNode()

    data class NavBar(val items: List<String>) : NativeUiNode()

    data object Divider : NativeUiNode()
}

data class ParsedNativeApp(
    val title: String,
    val themeColorHex: String?,
    val nodes: List<NativeUiNode>,
    val detectedScripts: Int,
    val detectedStyles: Int
) {
    val cardCount: Int get() = nodes.count { it is NativeUiNode.NativeCard || it is NativeUiNode.HeroBanner }
    val buttonCount: Int get() = nodes.count { it is NativeUiNode.ActionButton || (it is NativeUiNode.NativeCard && it.actionLabel != null) }
    val inputCount: Int get() = nodes.count { it is NativeUiNode.InputField }
    val navCount: Int get() = nodes.filterIsInstance<NativeUiNode.NavBar>().sumOf { it.items.size }
}

object HtmlToNativeParser {

    private val titleRegex = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val metaThemeRegex = Regex("<meta[^>]*name=[\"']theme-color[\"'][^>]*content=[\"']([^\"']+)[\"'][^>]*>", RegexOption.IGNORE_CASE)
    private val styleRegex = Regex("<style[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val scriptRegex = Regex("<script[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val navRegex = Regex("<nav[^>]*>(.*?)</nav>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val headerRegex = Regex("<header[^>]*>(.*?)</header>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val sectionOrCardRegex = Regex("<(section|article|div[^>]*class=[\"'][^\"']*(card|hero|panel|box|feature)[^\"']*[\"'])[^>]*>(.*?)</(section|article|div)>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val h1Regex = Regex("<h1[^>]*>(.*?)</h1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val h23Regex = Regex("<h([23])[^>]*>(.*?)</h\\1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val pRegex = Regex("<p[^>]*>(.*?)</p>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val buttonRegex = Regex("<button([^>]*)>(.*?)</button>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val linkBtnRegex = Regex("<a([^>]*)>(.*?)</a>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val inputRegex = Regex("<input([^>]*)/?>", RegexOption.IGNORE_CASE)
    private val textareaRegex = Regex("<textarea([^>]*)>(.*?)</textarea>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ulRegex = Regex("<[uo]l[^>]*>(.*?)</[uo]l>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val liRegex = Regex("<li[^>]*>(.*?)</li>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val hrRegex = Regex("<hr[^>]*/?>", RegexOption.IGNORE_CASE)
    private val tagStripRegex = Regex("<[^>]+>")

    private const val LARGE_HTML_FAST_PARSE_THRESHOLD = 80_000

    fun parse(rawSource: String, fallbackTitle: String = "My Native App"): ParsedNativeApp {
        if (rawSource.length > LARGE_HTML_FAST_PARSE_THRESHOLD) {
            val headWindow = rawSource.take(32_000)
            val title = titleRegex.find(headWindow)?.groupValues?.getOrNull(1)?.cleanText()
                ?.takeIf { it.isNotBlank() }
                ?: fallbackTitle
            val themeColor = metaThemeRegex.find(headWindow)?.groupValues?.getOrNull(1)?.trim()
            val stylesCount = countOccurrences(rawSource, "<style")
            val scriptsCount = countOccurrences(rawSource, "<script")
            return ParsedNativeApp(
                title = title,
                themeColorHex = themeColor,
                nodes = emptyList(),
                detectedScripts = scriptsCount,
                detectedStyles = stylesCount
            )
        }
        val html = PhpRuntimePreprocessor.evaluate(rawSource, fallbackTitle)
        val stylesCount = styleRegex.findAll(html).count()
        val scriptsCount = scriptRegex.findAll(html).count()
        val themeColor = metaThemeRegex.find(html)?.groupValues?.getOrNull(1)?.trim()
        val rawTitle = titleRegex.find(html)?.groupValues?.getOrNull(1)?.cleanText()
            ?: h1Regex.find(html)?.groupValues?.getOrNull(1)?.cleanText()
            ?: fallbackTitle

        // Strip style/script blocks before structural parsing
        var body = html
            .replace(styleRegex, " ")
            .replace(scriptRegex, " ")

        val bodyMatch = Regex("<body[^>]*>(.*)</body>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(body)
        if (bodyMatch != null) {
            body = bodyMatch.groupValues[1]
        }

        val nodes = mutableListOf<NativeUiNode>()
        var working = body

        // 1. Extract <nav>
        navRegex.findAll(working).forEach { match ->
            val inner = match.groupValues[1]
            val navItems = linkBtnRegex.findAll(inner).map { it.groupValues[2].cleanText() }
                .filter { it.isNotBlank() }
                .toList()
                .ifEmpty {
                    buttonRegex.findAll(inner).map { it.groupValues[2].cleanText() }.filter { it.isNotBlank() }.toList()
                }
            if (navItems.isNotEmpty()) {
                nodes.add(NativeUiNode.NavBar(navItems.take(5)))
            }
        }
        working = working.replace(navRegex, "\n")

        // 2. Extract <header> as HeroBanner
        headerRegex.find(working)?.let { match ->
            val inner = match.groupValues[1]
            val title = h1Regex.find(inner)?.groupValues?.getOrNull(1)?.cleanText()
                ?: h23Regex.find(inner)?.groupValues?.getOrNull(2)?.cleanText()
                ?: rawTitle
            val sub = pRegex.find(inner)?.groupValues?.getOrNull(1)?.cleanText().orEmpty()
            val cta = buttonRegex.find(inner)?.groupValues?.getOrNull(2)?.cleanText()
                ?: linkBtnRegex.find(inner)?.groupValues?.getOrNull(2)?.cleanText()
            nodes.add(
                NativeUiNode.HeroBanner(
                    badge = "NATIVE",
                    title = title.ifBlank { rawTitle },
                    subtitle = sub,
                    ctaLabel = cta?.takeIf { it.isNotBlank() }
                )
            )
            working = working.replaceFirst(match.value, "\n")
        }

        // 3. Extract <section>, <article>, or .card/.hero blocks
        val cardMatches = sectionOrCardRegex.findAll(working).toList()
        cardMatches.forEach { match ->
            val block = match.value
            val attrs = match.groupValues[1]
            val inner = match.groupValues[3]
            val title = h1Regex.find(inner)?.groupValues?.getOrNull(1)?.cleanText()
                ?: h23Regex.find(inner)?.groupValues?.getOrNull(2)?.cleanText()
                ?: "Section"
            val paragraphs = pRegex.findAll(inner).map { it.groupValues[1].cleanText() }
                .filter { it.isNotBlank() }
                .joinToString("\n")
            val btnMatch = buttonRegex.find(inner) ?: linkBtnRegex.find(inner)
            val btnLabel = btnMatch?.groupValues?.getOrNull(2)?.cleanText()?.takeIf { it.isNotBlank() }
            val btnAttrs = btnMatch?.groupValues?.getOrNull(1).orEmpty()
            val onclick = extractAttr(btnAttrs, "onclick") ?: extractAttr(btnAttrs, "href")

            if (attrs.contains("hero", ignoreCase = true) && nodes.none { it is NativeUiNode.HeroBanner }) {
                nodes.add(
                    NativeUiNode.HeroBanner(
                        badge = "FEATURED",
                        title = title,
                        subtitle = paragraphs.ifBlank { inner.cleanText().take(120) },
                        ctaLabel = btnLabel
                    )
                )
            } else {
                val fallbackBody = paragraphs.ifBlank {
                    inner.replace(h1Regex, "").replace(h23Regex, "").replace(buttonRegex, "").cleanText()
                }
                if (title.isNotBlank() || fallbackBody.isNotBlank()) {
                    nodes.add(
                        NativeUiNode.NativeCard(
                            title = title,
                            body = fallbackBody.take(280),
                            actionLabel = btnLabel,
                            actionScript = onclick
                        )
                    )
                }
            }
            // Extract inputs or lists inside the section too
            extractInputsFrom(inner, nodes)
            extractListsFrom(inner, nodes)
            working = working.replaceFirst(block, "\n")
        }

        // 4. Parse remaining top-level elements in document order
        val tokenRegex = Regex(
            "<h1[^>]*>.*?</h1>|<h[23][^>]*>.*?</h[23]>|<p[^>]*>.*?</p>|<button[^>]*>.*?</button>|<a[^>]*>.*?</a>|<input[^>]*/?>|<textarea[^>]*>.*?</textarea>|<[uo]l[^>]*>.*?</[uo]l>|<hr[^>]*/?>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )

        tokenRegex.findAll(working).forEach { match ->
            val token = match.value
            val lower = token.lowercase()
            when {
                lower.startsWith("<h1") -> {
                    val text = h1Regex.find(token)?.groupValues?.getOrNull(1)?.cleanText().orEmpty()
                    if (text.isNotBlank()) nodes.add(NativeUiNode.Heading(1, text))
                }
                lower.startsWith("<h2") || lower.startsWith("<h3") -> {
                    val m = h23Regex.find(token)
                    val level = m?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 2
                    val text = m?.groupValues?.getOrNull(2)?.cleanText().orEmpty()
                    if (text.isNotBlank()) nodes.add(NativeUiNode.Heading(level, text))
                }
                lower.startsWith("<p") -> {
                    val text = pRegex.find(token)?.groupValues?.getOrNull(1)?.cleanText().orEmpty()
                    if (text.isNotBlank()) nodes.add(NativeUiNode.Paragraph(text))
                }
                lower.startsWith("<button") -> {
                    val m = buttonRegex.find(token)
                    val attrs = m?.groupValues?.getOrNull(1).orEmpty()
                    val label = m?.groupValues?.getOrNull(2)?.cleanText().orEmpty()
                    val action = extractAttr(attrs, "onclick")
                    if (label.isNotBlank()) {
                        nodes.add(NativeUiNode.ActionButton(label = label, actionScript = action, isPrimary = true))
                    }
                }
                lower.startsWith("<a") -> {
                    val m = linkBtnRegex.find(token)
                    val attrs = m?.groupValues?.getOrNull(1).orEmpty()
                    val label = m?.groupValues?.getOrNull(2)?.cleanText().orEmpty()
                    val href = extractAttr(attrs, "href")
                    if (label.isNotBlank()) {
                        nodes.add(NativeUiNode.ActionButton(label = label, actionScript = href, isPrimary = false))
                    }
                }
                lower.startsWith("<input") -> {
                    extractInputsFrom(token, nodes)
                }
                lower.startsWith("<textarea") -> {
                    val m = textareaRegex.find(token)
                    val attrs = m?.groupValues?.getOrNull(1).orEmpty()
                    val placeholder = extractAttr(attrs, "placeholder") ?: "Enter message..."
                    val label = extractAttr(attrs, "name")?.replaceFirstChar { it.uppercase() } ?: "Text Area"
                    nodes.add(NativeUiNode.InputField(label = label, placeholder = placeholder, inputType = "multiline"))
                }
                lower.startsWith("<ul") || lower.startsWith("<ol") -> {
                    extractListsFrom(token, nodes)
                }
                lower.startsWith("<hr") -> {
                    nodes.add(NativeUiNode.Divider)
                }
            }
        }

        // Fallback if HTML has plain text without semantic tags
        if (nodes.isEmpty()) {
            val plain = body.cleanText()
            if (plain.isNotBlank()) {
                nodes.add(
                    NativeUiNode.NativeCard(
                        title = rawTitle,
                        body = plain.take(500),
                        actionLabel = null,
                        actionScript = null
                    )
                )
            }
        }

        return ParsedNativeApp(
            title = rawTitle.ifBlank { fallbackTitle },
            themeColorHex = themeColor,
            nodes = nodes,
            detectedScripts = scriptsCount,
            detectedStyles = stylesCount
        )
    }

    private fun extractInputsFrom(html: String, nodes: MutableList<NativeUiNode>) {
        inputRegex.findAll(html).forEach { m ->
            val attrs = m.groupValues[1]
            val type = extractAttr(attrs, "type")?.lowercase() ?: "text"
            if (type == "submit" || type == "button") {
                val label = extractAttr(attrs, "value") ?: "Submit"
                nodes.add(NativeUiNode.ActionButton(label = label, actionScript = extractAttr(attrs, "onclick"), isPrimary = true))
            } else if (type != "hidden") {
                val placeholder = extractAttr(attrs, "placeholder") ?: "Enter $type..."
                val label = extractAttr(attrs, "aria-label")
                    ?: extractAttr(attrs, "name")?.replaceFirstChar { it.uppercase() }
                    ?: placeholder
                nodes.add(NativeUiNode.InputField(label = label, placeholder = placeholder, inputType = type))
            }
        }
    }

    private fun extractListsFrom(html: String, nodes: MutableList<NativeUiNode>) {
        ulRegex.findAll(html).forEach { ul ->
            val items = liRegex.findAll(ul.groupValues[1])
                .map { it.groupValues[1].cleanText() }
                .filter { it.isNotBlank() }
                .toList()
            if (items.isNotEmpty()) {
                nodes.add(NativeUiNode.ListGroup(items))
            }
        }
    }

    private fun extractAttr(attrs: String, name: String): String? {
        val r = Regex("""$name\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
        return r.find(attrs)?.groupValues?.getOrNull(1)?.trim()
    }

    private fun String.cleanText(): String =
        replace(tagStripRegex, " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&quot;", "\"")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun countOccurrences(haystack: String, needle: String): Int {
        var count = 0
        var idx = 0
        while (idx >= 0) {
            idx = haystack.indexOf(needle, idx, ignoreCase = true)
            if (idx >= 0) {
                count++
                idx += needle.length
            }
        }
        return count
    }
}
