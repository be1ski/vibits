package space.be1ski.vibits.feature.settings.di

import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.elm.FeatureImpl
import space.be1ski.vibits.core.platform.app.AppDetails
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsCredentialsEffectHandler
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffectHandler
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsExportEffectHandler
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsModeEffectHandler
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsPreferencesEffectHandler
import space.be1ski.vibits.feature.settings.presentation.reducer.settingsReducer
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState

fun createSettingsFeature(
  dependencies: SettingsDependencies,
  initialMode: AppMode,
  appDetails: AppDetails,
  initialState: SettingsState = SettingsState(),
): Feature<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification> =
  FeatureImpl(
    name = "settings",
    initialState =
      initialState.copy(
        appMode = initialMode,
        appDetails = appDetails,
      ),
    reducer = settingsReducer,
    effectHandler =
      SettingsEffectHandler(
        credentialsHandler =
          SettingsCredentialsEffectHandler(
            checkServer = dependencies.checkServer,
            connectServer = dependencies.connectServer,
          ),
        modeHandler =
          SettingsModeEffectHandler(
            switchAppMode = dependencies.switchAppMode,
            resetApp = dependencies.resetApp,
            countUnsent = dependencies.countUnsent,
          ),
        preferencesHandler =
          SettingsPreferencesEffectHandler(
            saveLanguage = dependencies.saveLanguage,
            saveTheme = dependencies.saveTheme,
            saveSyncDebounce = dependencies.saveSyncDebounce,
          ),
        exportHandler = SettingsExportEffectHandler(dependencies.exportService),
      ),
  )
