package com.confettifolk.preview

/**
 * Works out which component preview page belongs to a file, from its path alone.
 *
 * invites_web keeps each component as `src/components/<folder>/<Name>.astro`, with its sample
 * data in `<Name>.examples.ts` and sometimes a script in `<Name>.browser.ts` beside it. The dev
 * server shows a component with examples at `/admin/components/<folder>/<Name>`.
 */
object ComponentPaths {
    private const val MARKER = "/src/components/"

    /** File names that belong to a component, besides the `.astro` file itself. */
    private val SUFFIXES = listOf(".examples.ts", ".browser.ts", ".browser.js", ".astro")

    /** A component found from a file: where its examples live and its preview path. */
    data class Component(
        /** e.g. `invite/Envelope`, the part after `/admin/components/`. */
        val path: String,
        /** e.g. `Envelope`. */
        val name: String,
        /** Absolute path of the `.examples.ts` file that must exist for a preview. */
        val examplesFile: String,
    )

    /**
     * The component [filePath] belongs to, or null when it isn't part of one (any file outside
     * `src/components/`, or a helper there such as `registry.ts`). Doesn't check that the
     * examples file exists: the caller does, because it has the file system.
     */
    fun componentFor(filePath: String): Component? {
        val path = filePath.replace('\\', '/')
        val at = path.lastIndexOf(MARKER)
        if (at < 0) return null
        val relative = path.substring(at + MARKER.length)
        val slash = relative.lastIndexOf('/')
        val folder = if (slash < 0) "" else relative.substring(0, slash)
        val fileName = relative.substring(slash + 1)
        val suffix = SUFFIXES.firstOrNull { fileName.endsWith(it) } ?: return null
        val name = fileName.removeSuffix(suffix)
        if (name.isEmpty() || name.contains('.')) return null
        val previewPath = if (folder.isEmpty()) name else "$folder/$name"
        val dir = path.substring(0, at + MARKER.length) + (if (folder.isEmpty()) "" else "$folder/")
        return Component(previewPath, name, "$dir$name.examples.ts")
    }

    /** A page under `src/pages/`: its route with Astro's `[param]` parts still in it. */
    data class Page(
        /** e.g. `/design/[eventId]/invite`, or `/` for `index.astro`. */
        val route: String,
    ) {
        /** The names of the route's `[param]` and `[...param]` parts, in order. */
        val params: List<String>
            get() = PARAM.findAll(route).map { it.groupValues[1] }.toList()

        /** The URL path with each parameter filled from [values]; null if one is missing. */
        fun fill(values: (String) -> String?): String? {
            var missing = false
            val path = PARAM.replace(route) { match ->
                values(match.groupValues[1])?.trim('/')?.takeIf { it.isNotEmpty() } ?: run {
                    missing = true
                    ""
                }
            }
            return if (missing) null else path
        }
    }

    private const val PAGES = "/src/pages/"
    private val PARAM = Regex("""\[(?:\.\.\.)?([^\]]+)\]""")
    private val PAGE_EXTENSIONS = listOf(".astro", ".md", ".mdx", ".html")

    /**
     * The page [filePath] is, or null when it isn't one: outside `src/pages/`, an endpoint
     * (`.ts`/`.js`, which answers with data rather than a page), or a file Astro ignores
     * (its name or a folder starting with `_`).
     */
    fun pageFor(filePath: String): Page? {
        val path = filePath.replace('\\', '/')
        val at = path.lastIndexOf(PAGES)
        if (at < 0) return null
        val relative = path.substring(at + PAGES.length)
        val extension = PAGE_EXTENSIONS.firstOrNull { relative.endsWith(it) } ?: return null
        val parts = relative.removeSuffix(extension).split('/')
        if (parts.any { it.startsWith("_") }) return null
        val segments = if (parts.last() == "index") parts.dropLast(1) else parts
        return Page("/" + segments.joinToString("/"))
    }

    /** The preview page URL for [component] at [baseUrl], showing [width] frames. */
    fun previewUrl(baseUrl: String, component: Component?, width: Width): String {
        val base = baseUrl.trimEnd('/') + "/admin/components"
        val page = if (component == null) base else "$base/${component.path}"
        // ?panel: just the examples, without the page's own list and headings.
        return if (width == Width.BOTH) "$page?panel" else "$page?panel&only=${width.query}"
    }

    /** The page for one example of [component] alone, filling the panel: index from 0. */
    fun exampleUrl(baseUrl: String, component: Component, index: Int): String =
        baseUrl.trimEnd('/') + "/admin/components/${component.path}/$index"

    /**
     * The example names listed on [component]'s preview page ([html]), in order. Each one is a
     * link `<a href="/admin/components/<path>/<index>">Name</a>`.
     */
    fun exampleNames(html: String, component: Component): List<String> {
        val link = Regex("""<a href="/admin/components/${Regex.escape(component.path)}/(\d+)"[^>]*>([^<]*)</a>""")
        return link.findAll(html)
            .map { it.groupValues[1].toInt() to unescape(it.groupValues[2].trim()) }
            .distinctBy { it.first }
            .sortedBy { it.first }
            .map { it.second }
            .toList()
    }

    private fun unescape(text: String) = text
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&#x27;", "'").replace("&amp;", "&")

    enum class Width(val query: String, val label: String) {
        BOTH("", "Phone and desktop"),
        PHONE("phone", "Phone only"),
        DESKTOP("desktop", "Desktop only"),
    }
}
