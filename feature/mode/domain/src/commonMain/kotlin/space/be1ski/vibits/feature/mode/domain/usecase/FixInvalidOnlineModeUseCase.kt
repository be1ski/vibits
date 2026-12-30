package space.be1ski.vibits.feature.mode.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.isFilled
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase

/**
 * The Android cloud backup holds the mode but not the token, so after a restore Online mode has no credentials.
 */
@Inject
class FixInvalidOnlineModeUseCase(
  private val loadAppModeUseCase: LoadAppModeUseCase,
  private val saveAppModeUseCase: SaveAppModeUseCase,
  private val loadCredentialsUseCase: LoadCredentialsUseCase,
) {
  operator fun invoke(): AppMode {
    val mode = loadAppModeUseCase()

    if (mode == AppMode.ONLINE) {
      val credentials = loadCredentialsUseCase()
      if (!credentials.isFilled) {
        saveAppModeUseCase(AppMode.NOT_SELECTED)
        return AppMode.NOT_SELECTED
      }
    }

    return mode
  }
}
