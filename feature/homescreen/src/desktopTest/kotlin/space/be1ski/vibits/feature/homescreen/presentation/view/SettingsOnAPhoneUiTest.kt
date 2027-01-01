package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_copied
import space.be1ski.vibits.core.strings.generated.action_export
import space.be1ski.vibits.core.strings.generated.action_reset
import space.be1ski.vibits.core.strings.generated.action_view_logs
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import space.be1ski.vibits.feature.settings.presentation.view.SettingsDialog
import space.be1ski.vibits.feature.settings.presentation.view.SettingsTestTags
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The screen of a Pixel 9 Pro XL is 448 dp wide, the content of a dialog on it 272 dp. */
@OptIn(ExperimentalTestApi::class)
class SettingsOnAPhoneUiTest {
  private val valuesByMode =
    mapOf(
      AppMode.ONLINE to listOf("android", "SharedPreferences(memos_credentials)", "1.0.7", "0.30.4", "1.8.2"),
      AppMode.OFFLINE to listOf("android", ".../files/Documents/memos.json", "1.8.2"),
    )
  private val wholePaths =
    mapOf(
      ".../files/Documents/memos.json" to "/storage/emulated/0/Android/data/space.be1ski.vibits/files/Documents/memos.json",
    )
  private val contentWidth = 272f
  private val clipboard = FakeClipboardManager()

  @Test
  fun `when Settings open on a phone then the text of every action is in one line and whole in every language`() =
    onAPhone { mode, language -> assertActionsAreWhole("$language $mode") }

  @Test
  fun `when Settings open on a phone then the arrow of the export button has its room in every language`() =
    onAPhone { mode, language ->
      val label = getString(Res.string.action_export)
      val button = onNode(hasText(label) and hasClickAction()).getUnclippedBoundsInRoot()
      val text = button(Res.string.action_export).getUnclippedBoundsInRoot()

      // 12 dp of padding on each side and the arrow of 18 dp
      assertEquals(42f, (button.width - text.width).value, 0.5f, "the room beside $label in $language $mode")
    }

  @Test
  fun `when the export button stands on a second line then its menu opens at the button`() =
    withLocale("ru") {
      runOnAPhone(AppMode.ONLINE) {
        val button = onNode(hasText("Экспорт") and hasClickAction())
        val logs = onNode(hasText("Открыть логи") and hasClickAction()).fetchSemanticsNode().boundsInWindow
        val bounds = button.fetchSemanticsNode().boundsInWindow
        assertTrue(bounds.top >= logs.bottom, "the export button $bounds is not under $logs")

        button.performClick()
        waitForIdle()

        val item = onNodeWithText("Экспортировать логи").fetchSemanticsNode().boundsInWindow
        assertEquals(bounds.left, item.left, "the left edge of the menu")
        assertEquals(bounds.bottom, item.top, 16f, "the top of the menu")
      }
    }

  @Test
  fun `when Settings open on a phone then every value is there to its last character in every language`() =
    onAPhone { mode, language ->
      valuesByMode.getValue(mode).forEach { value -> assertValueIsWhole(value, "$value in $language $mode") }
    }

  @Test
  fun `when the font is 1_3 times as large then every value is there to its last character and every action is whole`() =
    onAPhone(listOf("ru", "ar"), fontScale = 1.3f) { mode, language ->
      valuesByMode.getValue(mode).forEach { value -> assertValueIsWhole(value, "$value in $language $mode") }
      assertActionsAreWhole("$language $mode")
    }

  @Test
  fun `when a value is copied on a phone then the value and the word Copied are whole in every language`() =
    onAPhone { mode, language ->
      valuesByMode.getValue(mode).forEach { value ->
        value(value).performScrollTo().performClick()
        waitForIdle()

        assertEquals(wholePaths[value] ?: value, clipboard.getText()?.text)
        assertValueIsWhole(value, "copied $value in $language $mode")
        val inTheRowOfTheValue = hasAnyAncestor(hasClickAction() and hasAnyDescendant(hasText(value, substring = true)))
        val copied = onNode(hasText(getString(Res.string.action_copied)) and inTheRowOfTheValue, useUnmergedTree = true)
        assertEquals(1, copied.textLayout().lineCount, "lines of Copied at $value in $language $mode")
        copied.assertNothingCut("Copied at $value in $language $mode")

        val valueBounds = value(value).getUnclippedBoundsInRoot()
        val copiedBounds = copied.getUnclippedBoundsInRoot()
        val isUnder = copiedBounds.top >= valueBounds.bottom
        val isBeside = copiedBounds.left >= valueBounds.right || copiedBounds.right <= valueBounds.left
        assertTrue(isUnder || isBeside, "Copied $copiedBounds lies over $value $valueBounds in $language $mode")
        if (value == "SharedPreferences(memos_credentials)") {
          assertTrue(isUnder, "Copied $copiedBounds is not under $value $valueBounds in $language $mode")
        }
      }
    }

  @Test
  fun `when Settings open in Arabic then every value still reads from left to right`() =
    withLocale("ar") {
      valuesByMode.forEach { (mode, values) ->
        runOnAPhone(mode) {
          values.forEach { value ->
            val layout = value(value).textLayout()
            val start = layout.layoutInput.text.indexOf(value)
            value.indices.groupBy { layout.getLineForOffset(start + it) }.forEach { (line, characters) ->
              val lefts = characters.map { layout.getBoundingBox(start + it).left }
              assertEquals(lefts.sorted(), lefts, "line $line of $value")
            }
          }
        }
      }
    }

  private val meta = Meta(api = 1, server = "1.0.7", storage = "ok", account = "account-1", memos = "0.30.4")

  private fun onAPhone(
    languages: List<String> = LANGUAGES,
    fontScale: Float = 1f,
    block: suspend ComposeUiTest.(AppMode, language: String) -> Unit,
  ) = languages.forEach { language ->
    valuesByMode.keys.forEach { mode ->
      withLocale(language) { runOnAPhone(mode, fontScale) { block(mode, language) } }
    }
  }

  @Suppress("DEPRECATION")
  private fun runOnAPhone(
    mode: AppMode,
    fontScale: Float = 1f,
    block: suspend ComposeUiTest.() -> Unit,
  ) = runDesktopComposeUiTest(width = 448, height = 997) {
    val state = SettingsState(isOpen = true, appMode = mode, appDetails = androidAppDetails, meta = meta)
    val direction = if (Locale.getDefault().language == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
    setThemedContent(wideLayout = false) {
      CompositionLocalProvider(
        LocalClipboardManager provides clipboard,
        LocalLayoutDirection provides direction,
        LocalDensity provides Density(1f, fontScale),
      ) {
        SettingsDialog(state, dispatch = {}, testConfig().exportService)
      }
    }
    waitForIdle()
    assertEquals(320.dp, onNodeWithTag(SettingsTestTags.SETTINGS_DIALOG).getUnclippedBoundsInRoot().width)
    block()
  }

  private suspend fun ComposeUiTest.button(label: StringResource): SemanticsNodeInteraction =
    onNode(hasText(getString(label)) and hasAnyAncestor(hasClickAction()), useUnmergedTree = true)

  private fun ComposeUiTest.value(value: String): SemanticsNodeInteraction =
    onNode(hasText(value, substring = true), useUnmergedTree = true)

  private suspend fun ComposeUiTest.assertActionsAreWhole(where: String) =
    listOf(Res.string.action_view_logs, Res.string.action_reset, Res.string.action_export).forEach { action ->
      val text = button(action)
      val name = "${getString(action)} in $where"
      assertEquals(1, text.textLayout().lineCount, "lines of $name")
      text.assertNothingCut(name)
    }

  /** A line may break behind a space and behind "/". What stands between them breaks only if it is wider than the dialog. */
  private fun ComposeUiTest.assertValueIsWhole(
    value: String,
    name: String,
  ) {
    val text = value(value)
    val layout = text.textLayout()
    text.assertNothingCut(name)
    Regex("[^ /]+/?").findAll(layout.layoutInput.text).forEach { part ->
      val isInOneLine = layout.getLineForOffset(part.range.first) == layout.getLineForOffset(part.range.last)
      val width = part.range.map { layout.getBoundingBox(it).width }.sum()
      assertTrue(isInOneLine || width > contentWidth, "${part.value} is $width of $contentWidth dp wide and broken, $name")
    }
  }

  /** Keeps the tests away from the clipboard of the computer they run on. */
  @Suppress("DEPRECATION")
  private class FakeClipboardManager : ClipboardManager {
    private var text: AnnotatedString? = null

    override fun setText(annotatedString: AnnotatedString) {
      text = annotatedString
    }

    override fun getText(): AnnotatedString? = text
  }
}
