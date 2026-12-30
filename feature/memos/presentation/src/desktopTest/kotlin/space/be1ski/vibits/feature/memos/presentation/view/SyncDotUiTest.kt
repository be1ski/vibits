package space.be1ski.vibits.feature.memos.presentation.view

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.hasClickAction
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class SyncDotUiTest {
  private val systemLocale = Locale.getDefault()

  @BeforeTest
  fun useEnglish() = Locale.setDefault(Locale.ENGLISH)

  @AfterTest
  fun restoreLocale() = Locale.setDefault(systemLocale)

  @Test
  fun `when everything is sent then the dot is named synced`() = assertName("Synced", pendingCount = 0, isSyncing = false, hasError = false)

  @Test
  fun `when changes wait then the dot is named with their count`() =
    assertName("2 pending changes", pendingCount = 2, isSyncing = false, hasError = false)

  @Test
  fun `when the sync failed with changes waiting then the dot is named failed`() =
    assertName("Sync failed", pendingCount = 2, isSyncing = false, hasError = true)

  @Test
  fun `when a sync runs after a failed one then the dot is named syncing`() =
    assertName("Syncing...", pendingCount = 2, isSyncing = true, hasError = true)

  @Test
  fun `when the dot is shown then it is a button`() =
    runCompactUiTest {
      setThemedContent { SyncDot(SyncStatus(), isSyncing = false, hasError = false, onClick = {}) }

      onNode(hasClickAction()).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    }

  private fun assertName(
    expected: String,
    pendingCount: Int,
    isSyncing: Boolean,
    hasError: Boolean,
  ) = runCompactUiTest {
    setThemedContent { SyncDot(SyncStatus(pendingCount = pendingCount), isSyncing, hasError, onClick = {}) }

    onNode(hasClickAction()).assertContentDescriptionEquals(expected)
  }
}
