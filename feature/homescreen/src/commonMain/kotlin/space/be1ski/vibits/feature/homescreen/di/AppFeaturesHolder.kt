package space.be1ski.vibits.feature.homescreen.di

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.job
import kotlinx.coroutines.plus
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.feature.homescreen.domain.usecase.LoadAppDetailsUseCase
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.memos.presentation.state.saveDrafts

/** The features of the app. They live until [release] or a reset of the graph, not as long as a screen. */
@SingleIn(AppScope::class)
@Inject
class AppFeaturesHolder(
  private val factory: AppFeaturesFactory,
  appScope: CoroutineScope,
  private val loadAppDetails: LoadAppDetailsUseCase,
) {
  // A child of the app scope: a reset cancels that one, and release() must stop nothing else in it
  private val featuresScope = appScope + SupervisorJob(appScope.coroutineContext.job)
  private var features: AppFeatures? = null
  private var released = false

  /** The current features. [savedDrafts] is used only if this call creates the first ones, and ignored otherwise. */
  fun current(savedDrafts: String?): AppFeatures =
    features ?: factory.create(featuresScope, loadAppDetails(), savedDrafts.takeUnless { released }).also { features = it }

  /** The unsaved texts of the current features for the next process, or null when there are none. */
  fun saveDrafts(): String? = features?.run { memos.state.value.saveDrafts() }

  /** Stops the current features; the next [current] creates new ones, without saved drafts: those are from before. */
  fun release() {
    featuresScope.coroutineContext.cancelChildren()
    features = null
    released = true
  }
}
