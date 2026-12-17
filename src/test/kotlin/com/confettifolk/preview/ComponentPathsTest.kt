package com.confettifolk.preview

import com.confettifolk.preview.ComponentPaths.Width
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComponentPathsTest {
    private val root = "/Users/me/local-dev/invites_web"

    @Test
    fun astroFile() {
        val c = ComponentPaths.componentFor("$root/src/components/invite/Envelope.astro")!!
        assertEquals("invite/Envelope", c.path)
        assertEquals("Envelope", c.name)
        assertEquals("$root/src/components/invite/Envelope.examples.ts", c.examplesFile)
    }

    @Test
    fun siblingFilesPointAtTheirComponent() {
        for (f in listOf("Envelope.examples.ts", "Envelope.browser.ts", "Envelope.browser.js")) {
            assertEquals("invite/Envelope", ComponentPaths.componentFor("$root/src/components/invite/$f")?.path)
        }
    }

    @Test
    fun nestedFolders() {
        val c = ComponentPaths.componentFor("$root/src/components/designer/card-text/CardText.astro")!!
        assertEquals("designer/card-text/CardText", c.path)
    }

    @Test
    fun componentAtTheTopOfComponents() {
        assertEquals("Thing", ComponentPaths.componentFor("$root/src/components/Thing.astro")?.path)
    }

    @Test
    fun windowsPaths() {
        assertEquals(
            "ui/Button",
            ComponentPaths.componentFor("C:\\dev\\invites_web\\src\\components\\ui\\Button.astro")?.path,
        )
    }

    @Test
    fun filesThatAreNotComponents() {
        assertNull(ComponentPaths.componentFor("$root/src/pages/index.astro"))
        assertNull(ComponentPaths.componentFor("$root/src/components/invite/sections/registry.ts"))
        assertNull(ComponentPaths.componentFor("$root/src/components/invite/sample.ts"))
        assertNull(ComponentPaths.componentFor("$root/src/components/designer/README.md"))
    }

    @Test
    fun urls() {
        val c = ComponentPaths.componentFor("$root/src/components/invite/Envelope.astro")
        assertEquals(
            "http://localhost:8788/admin/components/invite/Envelope?panel",
            ComponentPaths.previewUrl("http://localhost:8788/", c, Width.BOTH),
        )
        assertEquals(
            "http://localhost:8788/admin/components/invite/Envelope?panel&only=phone",
            ComponentPaths.previewUrl("http://localhost:8788", c, Width.PHONE),
        )
        assertEquals(
            "http://localhost:8788/admin/components?panel",
            ComponentPaths.previewUrl("http://localhost:8788", null, Width.BOTH),
        )
    }

    @Test
    fun exampleNamesFromThePreviewPage() {
        val c = ComponentPaths.componentFor("$root/src/components/invite/Envelope.astro")!!
        val html = """
            <h2 class="astro-x"><a href="/admin/components/invite/Envelope/0" class="astro-vkmuf4ol">Sample</a></h2>
            <iframe src="/admin/components/invite/Envelope/0"></iframe>
            <h2><a href="/admin/components/invite/Envelope/1" class="astro-vkmuf4ol">Seal &amp; a note</a></h2>
            <a href="/admin/components/invite/EnvelopeFace/0">Not this one</a>
        """
        assertEquals(listOf("Sample", "Seal & a note"), ComponentPaths.exampleNames(html, c))
        assertEquals(
            "http://localhost:8788/admin/components/invite/Envelope/1",
            ComponentPaths.exampleUrl("http://localhost:8788/", c, 1),
        )
    }

    @Test
    fun pages() {
        assertEquals("/", ComponentPaths.pageFor("$root/src/pages/index.astro")?.route)
        assertEquals("/admin/bench", ComponentPaths.pageFor("$root/src/pages/admin/bench.astro")?.route)
        assertEquals("/design", ComponentPaths.pageFor("$root/src/pages/design/index.astro")?.route)
        assertEquals("/404", ComponentPaths.pageFor("$root/src/pages/404.astro")?.route)
        val invite = ComponentPaths.pageFor("$root/src/pages/design/[eventId]/invite.astro")!!
        assertEquals("/design/[eventId]/invite", invite.route)
        assertEquals(listOf("eventId"), invite.params)
        assertEquals("/design/ev_1/invite", invite.fill { if (it == "eventId") "ev_1" else null })
        assertNull(invite.fill { null })
        val rest = ComponentPaths.pageFor("$root/src/pages/admin/components/[...path].astro")!!
        assertEquals(listOf("path"), rest.params)
        assertEquals("/admin/components/ui/Button", rest.fill { "ui/Button" })
    }

    @Test
    fun filesThatAreNotPages() {
        assertNull(ComponentPaths.pageFor("$root/src/pages/design/new.ts"))
        assertNull(ComponentPaths.pageFor("$root/src/pages/_helpers/thing.astro"))
        assertNull(ComponentPaths.pageFor("$root/src/components/ui/Button.astro"))
        assertNull(ComponentPaths.pageFor("$root/src/layouts/Base.astro"))
    }
}
