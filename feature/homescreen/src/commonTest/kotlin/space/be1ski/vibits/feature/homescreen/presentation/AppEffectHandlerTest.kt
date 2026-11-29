package space.be1ski.vibits.feature.homescreen.presentation
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.homescreen.presentation.effect.AppEffect
import space.be1ski.vibits.feature.homescreen.presentation.effect.AppEffectHandler
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.SavePostsTimeRangeTabUseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppEffectHandlerTest {
  @Test
  fun `when SavePostsTimeRangeTab then saves tab for POSTS screen`() =
    runTest {
      val prefsRepo = FakePreferencesRepository()
      val handler = AppEffectHandler(SavePostsTimeRangeTabUseCase(prefsRepo))

      val actions = handler(AppEffect.SavePostsTimeRangeTab(TimeRangeTab.QUARTERS)).toList()

      assertTrue(actions.isEmpty())
      assertEquals(TimeRangeTab.QUARTERS, prefsRepo.stored.postsTimeRangeTab)
    }
}
