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
}
