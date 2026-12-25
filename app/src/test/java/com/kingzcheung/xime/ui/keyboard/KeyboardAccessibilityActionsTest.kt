package com.kingzcheung.xime.ui.keyboard

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class KeyboardAccessibilityActionsTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun tolerantClickExposesClickLongClickAndDisabledSemantics() {
        var clicks = 0
        var longClicks = 0
        rule.setContent {
            MaterialTheme {
                Box(
                    Modifier
                        .size(48.dp)
                        .testTag("enabled-item")
                        .tolerantClick(
                            onLongClick = { longClicks++ },
                            onClick = { clicks++ },
                        ),
                )
                Box(
                    Modifier
                        .size(48.dp)
                        .testTag("disabled-item")
                        .tolerantClick(
                            enabled = false,
                            onClick = { clicks++ },
                        ),
                )
            }
        }
        rule.onNodeWithTag("enabled-item").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("enabled-item").performSemanticsAction(SemanticsActions.OnLongClick)
        rule.onNodeWithTag("disabled-item").assertIsNotEnabled()
        assertEquals(1, clicks)
        assertEquals(1, longClicks)
    }

    @Test
    fun keyButtonAndSpaceKeyExposeButtonClickSemantics() {
        var keyClicks = 0
        var keyLongClicks = 0
        var spaceClicks = 0
        rule.setContent {
            CompositionLocalProvider(LocalKeyboardInputPreferences provides KeyboardInputPreferences()) {
                MaterialTheme {
                    Box(Modifier.size(64.dp)) {
                        KeyButton(
                            text = "a",
                            onClick = { keyClicks++ },
                            onLongClick = { keyLongClicks++ },
                            backgroundColor = Color.White,
                            textColor = Color.Black,
                            modifier = Modifier.testTag("test-key"),
                        )
                    }
                    Box(Modifier.size(160.dp, 56.dp)) {
                        SpaceKeyButton(
                            onClick = { spaceClicks++ },
                            backgroundColor = Color.White,
                            textColor = Color.Black,
                        )
                    }
                }
            }
        }
        rule.onNodeWithTag("test-key").assert(
            androidx.compose.ui.test.SemanticsMatcher.expectValue(
                SemanticsProperties.Role,
                androidx.compose.ui.semantics.Role.Button,
            ),
        )
        rule.onNodeWithTag("test-key").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("test-key").performSemanticsAction(SemanticsActions.OnLongClick)

        rule.onNodeWithTag("space-key").assert(
            androidx.compose.ui.test.SemanticsMatcher.expectValue(
                SemanticsProperties.Role,
                androidx.compose.ui.semantics.Role.Button,
            ),
        )
        rule.onNodeWithTag("space-key").performSemanticsAction(SemanticsActions.OnClick)

        assertTrue(keyClicks == 1)
        assertTrue(keyLongClicks == 1)
        assertTrue(spaceClicks == 1)
    }
}
