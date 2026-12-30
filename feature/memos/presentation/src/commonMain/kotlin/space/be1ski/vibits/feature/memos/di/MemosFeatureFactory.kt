package space.be1ski.vibits.feature.memos.di

import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.isFilled
import space.be1ski.vibits.feature.memos.presentation.MemosFeature
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosCredentialsEffectHandler
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffectHandler
import space.be1ski.vibits.feature.memos.presentation.effect.MemosLoadEffectHandler
import space.be1ski.vibits.feature.memos.presentation.effect.MemosSyncEffectHandler
import space.be1ski.vibits.feature.memos.presentation.effect.MemosWriteEffectHandler
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.restoreDrafts

fun createMemosFeature(
  dependencies: MemosDependencies,
  appMode: AppMode,
  savedDrafts: String? = null,
): Feature<MemosAction, MemosState, MemosEffect, Nothing> {
  val creds = dependencies.loadCredentials()
  val account = dependencies.onlineAccountStore.load()
  val isOfflineMode = appMode == AppMode.OFFLINE || appMode == AppMode.DEMO

  val emptyState =
    MemosState(
      baseUrl = creds.baseUrl,
      token = creds.token,
      credentialsMode = !isOfflineMode && !creds.isFilled,
      isOfflineMode = isOfflineMode,
    )

  return MemosFeature(
    initialState = savedDrafts?.let { emptyState.restoreDrafts(it, account?.user) } ?: emptyState,
    effectHandler =
      MemosEffectHandler(
        credentialsHandler =
          MemosCredentialsEffectHandler(
            loadCredentials = dependencies.loadCredentials,
          ),
        loadHandler =
          MemosLoadEffectHandler(
            loadMemos = dependencies.loadMemos,
            loadCachedMemos = dependencies.loadCachedMemos,
          ),
        writeHandler =
          MemosWriteEffectHandler(
            createMemo = dependencies.createMemo,
            updateMemo = dependencies.updateMemo,
            deleteMemo = dependencies.deleteMemo,
          ),
        syncHandler =
          MemosSyncEffectHandler(
            syncEngine = dependencies.syncEngine,
            syncQueueRepository = dependencies.syncQueueRepository,
            loadSyncDebounceDuration = dependencies.loadSyncDebounceDuration,
          ),
      ),
    initialCommands =
      buildList {
        // A load started before a mode is chosen would send the queue.
        if (appMode != AppMode.NOT_SELECTED) add(MemosEffect.LoadCachedMemos)
        add(MemosEffect.ObserveSyncStatus)
      },
  )
}
