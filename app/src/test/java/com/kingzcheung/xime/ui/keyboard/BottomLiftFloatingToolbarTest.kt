package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.keyboard.ToolbarButton
import org.junit.Assert.assertEquals
import org.junit.Test

class BottomLiftFloatingToolbarTest {
    private val base = listOf(
        ToolbarButton.EMOJI.id,
        ToolbarButton.EDIT.id,
        ToolbarButton.VOICE.id,
    )

    @Test fun dockedOrDisabledOrShortLiftLeavesToolbarUnchanged() {
        assertEquals(
            base,
            mergeBottomLiftToolbarButtons(base, false, true, 40, BottomLiftAction.LANGUAGE, BottomLiftAction.CLIPBOARD),
        )
        assertEquals(
            base,
            mergeBottomLiftToolbarButtons(base, true, false, 40, BottomLiftAction.LANGUAGE, BottomLiftAction.CLIPBOARD),
        )
        assertEquals(
            base,
            mergeBottomLiftToolbarButtons(base, true, true, BOTTOM_LIFT_ACTION_BUTTON_MIN_HEIGHT_DP - 1, BottomLiftAction.LANGUAGE, BottomLiftAction.CLIPBOARD),
        )
    }

    @Test fun floatingPlacesLeftAtStartAndRightAtEndWhenHeightReachesThreshold() {
        val merged = mergeBottomLiftToolbarButtons(
            base,
            isFloatingMode = true,
            bottomLiftActionsEnabled = true,
            bottomPaddingDp = BOTTOM_LIFT_ACTION_BUTTON_MIN_HEIGHT_DP,
            leftAction = BottomLiftAction.LANGUAGE,
            rightAction = BottomLiftAction.CLIPBOARD,
        )
        assertEquals(
            listOf(ToolbarButton.LANGUAGE.id) + base + listOf(ToolbarButton.CLIPBOARD.id),
            merged,
        )
    }

    @Test fun duplicateWithToolbarPreservesExistingPosition() {
        val toolbar = listOf(ToolbarButton.EMOJI.id, ToolbarButton.CLIPBOARD.id, ToolbarButton.LANGUAGE.id)
        assertEquals(
            toolbar,
            mergeBottomLiftToolbarButtons(toolbar, true, true, 36, BottomLiftAction.LANGUAGE, BottomLiftAction.CLIPBOARD),
        )
        assertEquals(
            listOf(ToolbarButton.DARK_MODE.id) + toolbar,
            mergeBottomLiftToolbarButtons(toolbar, true, true, 36, BottomLiftAction.DARK_MODE, BottomLiftAction.CLIPBOARD),
        )
        assertEquals(
            toolbar + listOf(ToolbarButton.DARK_MODE.id),
            mergeBottomLiftToolbarButtons(toolbar, true, true, 36, BottomLiftAction.LANGUAGE, BottomLiftAction.DARK_MODE),
        )
    }

    @Test fun sameActionOnBothSidesInsertsOnceAndHideKeyboardIsSkipped() {
        assertEquals(
            listOf(ToolbarButton.DARK_MODE.id) + base,
            mergeBottomLiftToolbarButtons(base, true, true, 36, BottomLiftAction.DARK_MODE, BottomLiftAction.DARK_MODE),
        )
        assertEquals(
            base + listOf(ToolbarButton.CLIPBOARD.id),
            mergeBottomLiftToolbarButtons(base, true, true, 36, BottomLiftAction.HIDE_KEYBOARD, BottomLiftAction.CLIPBOARD),
        )
        assertEquals(
            listOf(ToolbarButton.LANGUAGE.id) + base,
            mergeBottomLiftToolbarButtons(base, true, true, 36, BottomLiftAction.LANGUAGE, BottomLiftAction.HIDE_KEYBOARD),
        )
    }
}
