package com.example.accounting_app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTest {
    @Test fun anchoredLiftLeadsExpansionAndPreservesOvershoot() {
        for (lead in listOf(.82f, .85f, .95f)) {
            assertEquals(0f, Motion.lift(0f, lead), 0f)
            assertTrue(Motion.lift(.4f, lead) > .4f)
            assertEquals(1f, Motion.lift(1f, lead), 0f)
            assertTrue(Motion.lift(1.015f, lead) > 1f)
        }
    }

    @Test fun opacityStaysValidDuringSpringTravel() {
        assertEquals(0f, Motion.reveal(-.02f, .22f, .73f), 0f)
        assertEquals(.5f, Motion.reveal(.475f, .22f, .73f), .0001f)
        assertEquals(1f, Motion.reveal(1.02f, .22f, .73f), 0f)
    }

    @Test fun dockTracksContinuouslyAndClampsAtBothIcons() {
        assertEquals(0f, dockPosition(-.1f), 0f)
        assertEquals(0f, dockPosition(.25f), 0f)
        assertEquals(.5f, dockPosition(.5f), 0f)
        assertEquals(1f, dockPosition(.75f), 0f)
        assertEquals(1f, dockPosition(1.1f), 0f)
        for (i in 0..99) {
            val x = i / 100f
            assertTrue(dockPosition(x) <= dockPosition(x + .01f))
            assertEquals(1f, dockPosition(x) + dockPosition(1f - x), .0001f)
        }
    }

    @Test fun dismissedSheetIsRetainedUntilMiuixCompletesExit() {
        val nav = Navigation()
        val range = Sheet.Range(true)
        nav.open(range)
        nav.back()
        assertTrue(nav.closing)
        assertTrue(nav.sheet === range)
        nav.dismissed(range)
        assertTrue(nav.sheet == null && !nav.closing)
    }

    @Test fun delayedCallbackCannotDismissReopenedEditor() {
        val nav = Navigation()
        val first = Sheet.Edit()
        val second = Sheet.Edit()
        nav.open(first)
        nav.back()
        nav.open(second)
        nav.back()
        nav.dismissed(first)
        assertTrue(nav.sheet === second && nav.closing)
        nav.dismissed(second)
        assertTrue(nav.sheet == null)
    }

    @Test fun closingEditorKeepsSelectionUntilBack() {
        val nav = Navigation()
        nav.toggle("selected")
        val edit = Sheet.Edit()
        nav.open(edit)
        nav.back()
        nav.dismissed(edit)
        assertEquals(setOf("selected"), nav.selected)
        nav.back()
        assertTrue(nav.selected.isEmpty())
    }
}
