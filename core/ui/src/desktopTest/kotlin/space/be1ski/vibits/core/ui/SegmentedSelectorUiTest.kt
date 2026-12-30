package space.be1ski.vibits.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val LONG_OPTION = "Habit tracking"

@OptIn(ExperimentalTestApi::class)
class SegmentedSelectorUiTest {
  @Test
  fun `when the selector gets narrow and wide again then the text shrinks to 10 sp and gets its full size back`() =
    runDesktopComposeUiTest(width = 900, height = 200) {
      var width by mutableStateOf(800.dp)
      setContent {
        Box(Modifier.width(width)) { Selector() }
      }
      assertOptionSize(14.sp)

      width = 160.dp
      waitForIdle()
      assertOptionSize(10.sp)

      width = 800.dp
      waitForIdle()
      assertOptionSize(14.sp)
    }

  @Test
  fun `when the full size is no whole number of steps away then the text stays less than half an sp below it`() =
    runDesktopComposeUiTest(width = 900, height = 200) {
      // Rounding at this scale puts the last step just above 14 sp.
      setContent { CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 1.3f)) { Selector() } }

      val layout = optionLayout()

      assertTrue(layout.width() > layout.widthAt(13.5.sp), "width ${layout.width()}, at 13.5 sp ${layout.widthAt(13.5.sp)}")
    }

  @Composable
  private fun Selector() =
    SegmentedSelector(
      label = "Filter",
      options = listOf("All", LONG_OPTION),
      selected = "All",
      onSelect = {},
      optionLabel = { it },
    )

  private fun ComposeUiTest.assertOptionSize(expected: TextUnit) {
    val layout = optionLayout()
    assertEquals(layout.widthAt(expected), layout.width())
    assertEquals(1, layout.lineCount)
  }

  private fun ComposeUiTest.optionLayout(): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    onNodeWithText(LONG_OPTION, useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(results)) }
    return results.single()
  }

  /** Sizes are compared by widths: the style in the semantics does not tell the font size the auto size has chosen. */
  private fun TextLayoutResult.width(): Float = multiParagraph.intrinsics.maxIntrinsicWidth

  private fun TextLayoutResult.widthAt(fontSize: TextUnit): Float =
    with(layoutInput) {
      TextMeasurer(fontFamilyResolver, defaultLocaleList, density, layoutDirection).measure(text, style.copy(fontSize = fontSize)).width()
    }
}
