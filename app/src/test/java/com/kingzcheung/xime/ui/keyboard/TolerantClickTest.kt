package com.kingzcheung.xime.ui.keyboard

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h400dp-mdpi")
class TolerantClickTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun draggingHorizontalLazyRowDoesNotFireClickOnRelease() {
        var clicks = 0
        rule.setContent {
            MaterialTheme {
                LazyRow(Modifier.requiredSize(300.dp, 60.dp).testTag("cand-row")) {
                    items(20) { index ->
                        Box(
                            modifier = Modifier
                                .width(80.dp)
                                .height(60.dp)
                                .testTag("row-item-$index")
                                .tolerantClick(
                                    showRipple = false,
                                    longPressTimeoutMillis = 400L,
                                    onLongClick = {},
                                    onClick = { clicks++ },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("词$index")
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("cand-row").performTouchInput {
            down(Offset(240f, 30f))
            repeat(12) { step ->
                advanceEventTime(16L)
                moveTo(Offset(240f - (step + 1) * 14f, 30f))
            }
            advanceEventTime(16L)
            up()
        }
        rule.waitForIdle()
        assertEquals("Dragging a horizontal candidate bar must never commit a candidate on release", 0, clicks)
    }

    @Test
    fun slowlyDraggingVerticalLazyColumnDoesNotTriggerLongPress() {
        var clicks = 0
        var longClicks = 0
        rule.setContent {
            MaterialTheme {
                LazyColumn(Modifier.requiredSize(300.dp, 200.dp).testTag("cand-col")) {
                    items(30) { index ->
                        Box(
                            modifier = Modifier
                                .width(300.dp)
                                .height(48.dp)
                                .testTag("col-item-$index")
                                .tolerantClick(
                                    showRipple = false,
                                    longPressTimeoutMillis = 350L,
                                    onLongClick = { longClicks++ },
                                    onClick = { clicks++ },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("展开候选$index")
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        // 慢速拖动超过长按超时（总计 640ms），条目随 LazyColumn 一起移动，绝不能误弹忘记候选词弹窗
        rule.onNodeWithTag("cand-col").performTouchInput {
            down(Offset(150f, 160f))
            repeat(16) { step ->
                advanceEventTime(40L)
                moveTo(Offset(150f, 160f - (step + 1) * 7f))
            }
            advanceEventTime(40L)
            up()
        }
        rule.waitForIdle()
        assertEquals("Slow vertical drag in expanded candidate page must not fire long-press", 0, longClicks)
        assertEquals("Slow vertical drag in expanded candidate page must not fire click", 0, clicks)
    }

    @Test
    fun lightTapWithSmallJitterStillFiresClick() {
        var clicks = 0
        var longClicks = 0
        rule.setContent {
            MaterialTheme {
                LazyRow(Modifier.requiredSize(300.dp, 60.dp)) {
                    items(5) { index ->
                        Box(
                            modifier = Modifier
                                .width(80.dp)
                                .height(60.dp)
                                .testTag("tap-item-$index")
                                .tolerantClick(
                                    showRipple = false,
                                    longPressTimeoutMillis = 400L,
                                    onLongClick = { longClicks++ },
                                    onClick = { clicks++ },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("轻点$index")
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("tap-item-1").performTouchInput {
            down(Offset(40f, 30f))
            advanceEventTime(20L)
            moveTo(Offset(44f, 32f))
            advanceEventTime(20L)
            up()
        }
        rule.waitForIdle()
        assertEquals(1, clicks)
        assertEquals(0, longClicks)
    }
}
