package space.be1ski.vibits.feature.homescreen.di

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.job
import kotlinx.coroutines.plus
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.repository.OnlineAccountStore
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.homescreen.domain.usecase.LoadAppDetailsUseCase
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.memos.presentation.state.saveDrafts
import space.be1ski.vibits.feature.mode.domain.usecase.LoadAppModeUseCase

/** The features of the app. They live until [release] or a reset of the graph, not as long as a screen. */
@SingleIn(AppScope::class)
@Inject
class AppFeaturesHolder(
  private val factory: AppFeaturesFactory,
  appScope: CoroutineScope,
  private val loadAppDetails: LoadAppDetailsUseCase,
  private val loadAppMode: LoadAppModeUseCase,
  private val loadCredentials: LoadCredentialsUseCase,
  private val onlineAccountStore: OnlineAccountStore,
) {
  // A child of the app scope: a reset cancels that one, and release() must stop nothing else in it
  private val featuresScope = appScope + SupervisorJob(appScope.coroutineContext.job)
  private var features: AppFeatures? = null
  private var released = false

  /** The app is on the mode screen because of a reset that left something behind. Until a mode is chosen that screen says so. */
  var isResetFailed = false

  /** The current features. [savedDrafts] is used only if this call creates the first ones, and ignored otherwise. */
  fun current(savedDrafts: String?): AppFeatures {
    val hasStoredMode = loadAppMode() != AppMode.NOT_SELECTED
    // The mode choice was stored, but its screen went before it could release them
    if (hasStoredMode && features?.run { app.state.value.appMode } == AppMode.NOT_SELECTED) release()
    // Without a stored mode the drafts are from before a reset
    val drafts = savedDrafts.takeIf { hasStoredMode && !released }
    return features ?: factory.create(featuresScope, loadAppDetails(), drafts).also { features = it }
  }

  /**
   * Whether the stores have another mode or account than the current features. Those hear of it from a notification of
   * Settings, which waits while no screen is there.
   */
  fun isBehindStores(): Boolean =
    features?.run {
      val mode = app.state.value.appMode
      val pair = memos.state.value.run { Credentials(baseUrl, token) }
      mode != loadAppMode() || (mode == AppMode.ONLINE && pair != loadCredentials())
    } ?: false

  /** The unsaved texts of the current features for the next process, or null when there are none. */
  fun saveDrafts(): String? = features?.run { memos.state.value.saveDrafts(onlineAccountStore.load()?.user) }

  /** Stops the current features; the next [current] creates new ones, without saved drafts: those are from before. */
  fun release() {
    featuresScope.coroutineContext.cancelChildren()
    features = null
    released = true
    isResetFailed = false
  }
}
