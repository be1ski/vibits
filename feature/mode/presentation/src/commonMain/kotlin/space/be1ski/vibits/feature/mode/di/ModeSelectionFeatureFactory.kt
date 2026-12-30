package space.be1ski.vibits.feature.mode.di

import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.elm.FeatureImpl
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionCredentialsEffectHandler
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffectHandler
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionModeEffectHandler
import space.be1ski.vibits.feature.mode.presentation.reducer.modeSelectionReducer
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState

fun createModeSelectionFeature(
  dependencies: ModeSelectionDependencies,
  initialState: ModeSelectionState = ModeSelectionState(),
): Feature<ModeSelectionAction, ModeSelectionState, ModeSelectionEffect.Command, ModeSelectionEffect.Notification> =
  FeatureImpl(
    name = "mode selection",
    initialState = initialState,
    reducer = modeSelectionReducer,
    effectHandler =
      ModeSelectionEffectHandler(
        credentialsHandler =
          ModeSelectionCredentialsEffectHandler(
            checkConnection = dependencies.checkConnection,
            connectOnline = dependencies.connectOnline,
            loadStoredOrConfiguredCredentials = dependencies.loadStoredOrConfiguredCredentials,
            loadCredentials = dependencies.loadCredentials,
            loadKeychainCredentials = dependencies.loadKeychainCredentials,
          ),
        modeHandler =
          ModeSelectionModeEffectHandler(
            saveAppMode = dependencies.saveAppMode,
          ),
      ),
    initialCommands = listOf(ModeSelectionEffect.Command.InitializeFromLocalConfig),
  )
