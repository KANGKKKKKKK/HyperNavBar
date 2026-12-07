package io.github.NotWayOut.MIUINavBar.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewActionsLayoutTest {
    @Test
    fun normalPhoneKeepsThreeEqualButtonsInOneRow() {
        assertTrue(previewActionsFitInRow(344, 80, 8))
    }

    @Test
    fun bothGapsAreIncludedInTheExactFit() {
        assertTrue(previewActionsFitInRow(256, 80, 8))
        assertFalse(previewActionsFitInRow(255, 80, 8))
    }

    @Test
    fun splitScreenFallsBackBeforeLabelsAreSqueezed() {
        assertFalse(previewActionsFitInRow(220, 80, 8))
    }

    @Test
    fun measuredLargeFontsOrTranslationsCanSelectTheFallback() {
        assertFalse(previewActionsFitInRow(344, 120, 8))
        assertTrue(previewActionsFitInRow(600, 120, 8))
    }

    @Test
    fun widthArithmeticCannotOverflowIntoAnIncorrectFit() {
        assertFalse(previewActionsFitInRow(Int.MAX_VALUE, Int.MAX_VALUE, 8))
    }
}
