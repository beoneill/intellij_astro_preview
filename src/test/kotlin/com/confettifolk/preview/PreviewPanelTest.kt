package com.confettifolk.preview

import com.intellij.openapi.util.Disposer
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/** Builds the panel inside a headless IntelliJ, as opening the tool window does. */
class PreviewPanelTest : BasePlatformTestCase() {
    fun testPanelBuilds() {
        val panel = PreviewPanel(project)
        Disposer.register(testRootDisposable, panel)
        assertNotNull(panel.content)
        assertNotNull(panel.toolbar)
    }
}
