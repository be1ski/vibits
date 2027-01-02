package space.be1ski.vibits.feature.homescreen.di

import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.createGraph
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.core.env.BuildConfig
import space.be1ski.vibits.core.platform.app.AppDetailsProvider
import space.be1ski.vibits.core.platform.app.AppUpdater
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.platform.env.LocalConfigProvider
import space.be1ski.vibits.core.platform.env.createLocalConfigProvider
import space.be1ski.vibits.core.platform.export.FileExporter
import space.be1ski.vibits.core.platform.export.createFileExporter
import space.be1ski.vibits.core.platform.locale.LocaleProvider
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.network.createHttpClient
import space.be1ski.vibits.core.platform.storage.KeyValueStore
import space.be1ski.vibits.core.platform.storage.OldOfflineData
import space.be1ski.vibits.core.platform.storage.createKeyValueStore
import space.be1ski.vibits.core.platform.storage.createOldOfflineData
import space.be1ski.vibits.core.platform.storage.deleteOldStores
import space.be1ski.vibits.core.utils.date.currentLocalDate
import space.be1ski.vibits.feature.auth.data.platform.CredentialsStore
import space.be1ski.vibits.feature.auth.data.platform.createCredentialsStore
import space.be1ski.vibits.feature.auth.domain.model.isFilled
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.changelog.data.GitHubReleasesApi
import space.be1ski.vibits.feature.changelog.data.platform.createInstallationSource
import space.be1ski.vibits.feature.changelog.domain.repository.InstallationSource
import space.be1ski.vibits.feature.journal.data.HttpVibitsApi
import space.be1ski.vibits.feature.journal.data.JournalsImpl
import space.be1ski.vibits.feature.journal.data.LocalJournal
import space.be1ski.vibits.feature.journal.data.ServerCheckImpl
import space.be1ski.vibits.feature.journal.data.ServerJournal
import space.be1ski.vibits.feature.journal.data.VibitsApi
import space.be1ski.vibits.feature.journal.data.demoDocuments
import space.be1ski.vibits.feature.journal.data.platform.createDocuments
import space.be1ski.vibits.feature.journal.data.platform.isHttpsOnly
import space.be1ski.vibits.feature.journal.domain.DEMO_OWNER
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.NewId
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER
import space.be1ski.vibits.feature.journal.domain.OfflineData
import space.be1ski.vibits.feature.journal.domain.OnlineJournal
import space.be1ski.vibits.feature.journal.domain.ServerCheck
import space.be1ski.vibits.feature.mode.data.platform.AppModeStore
import space.be1ski.vibits.feature.mode.data.platform.createAppModeStore
import space.be1ski.vibits.feature.mode.domain.repository.CountUnsent
import space.be1ski.vibits.feature.mode.domain.usecase.CheckServer
import space.be1ski.vibits.feature.mode.domain.usecase.CheckServerUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectServer
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectServerUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.LoadAppModeUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@Suppress("TooManyFunctions")
@SingleIn(AppScope::class)
@DependencyGraph(AppScope::class)
abstract class AppGraph {
  abstract val appDependencies: AppDependencies
  abstract val featuresHolder: AppFeaturesHolder
  abstract val appCoroutineScope: CoroutineScope

  companion object {
    private var instance: AppGraph? = null

    /** They outlive a reset: what a screen has begun to write is in them, and other ones would read the documents from before. */
    private var offline: LocalJournal? = null
    private var online: ServerJournal? = null

    /** Of the passes of [online]. */
    private var onlineScope: CoroutineScope? = null

    internal fun getGraph(): AppGraph = instance ?: startGraph().also { instance = it }

    private fun startGraph(): AppGraph {
      // Before a store is opened
      deleteOldStores()
      return createGraph<AppGraph>()
    }

    fun createAppDependencies(): AppDependencies = getGraph().appDependencies

    fun getFeaturesHolder(): AppFeaturesHolder = getGraph().featuresHolder

    fun resetGraph() {
      instance?.appCoroutineScope?.cancel()
      instance = null
      // The saved state of the activity can be older than the reset, and its drafts must not come back
      getFeaturesHolder().release()
    }

    /** Ends the app of this process. Returns once all work it had begun is over, and unlike [resetGraph] makes no new graph. */
    suspend fun endGraph() {
      val scopes = listOfNotNull(instance?.appCoroutineScope, onlineScope)
      instance = null
      scopes.forEach { it.coroutineContext.job.cancelAndJoin() }
      // A screen writes outside that work. These wait behind it
      offline?.synchronize()
      online?.endPass()
      offline = null
      online = null
    }
  }

  @Provides
  @SingleIn(AppScope::class)
  fun httpClient(): HttpClient = createHttpClient()

  @Provides
  @SingleIn(AppScope::class)
  fun credentialsStore(): CredentialsStore = createCredentialsStore()

  @Provides
  @SingleIn(AppScope::class)
  fun keyValueStore(): KeyValueStore = createKeyValueStore()

  @Provides
  @SingleIn(AppScope::class)
  fun localeProvider(): LocaleProvider = LocaleProvider()

  @Provides
  @SingleIn(AppScope::class)
  fun appDetailsProvider(): AppDetailsProvider = AppDetailsProvider()

  @Provides
  @SingleIn(AppScope::class)
  fun appModeStore(): AppModeStore = createAppModeStore()

  @Provides
  @SingleIn(AppScope::class)
  fun fileExporter(): FileExporter = createFileExporter()

  @Provides
  @SingleIn(AppScope::class)
  fun oldOfflineData(): OldOfflineData = createOldOfflineData()

  @Provides
  @SingleIn(AppScope::class)
  fun localConfigProvider(): LocalConfigProvider = createLocalConfigProvider()

  @Provides
  @SingleIn(AppScope::class)
  fun appCoroutineScope(): CoroutineScope = createAppCoroutineScope()

  @Provides
  @SingleIn(AppScope::class)
  fun clock(): Clock = Clock.System

  @Provides
  @SingleIn(AppScope::class)
  fun offlineJournal(): LocalJournal = offline ?: LocalJournal(createDocuments(), OFFLINE_OWNER, asksConflicts = true).also { offline = it }

  @Provides
  fun offlineData(offlineJournal: LocalJournal): OfflineData = offlineJournal

  @Provides
  @SingleIn(AppScope::class)
  fun vibitsApi(httpClient: HttpClient): VibitsApi = HttpVibitsApi(httpClient, isHttpsOnly)

  /** It keeps the stores of the first graph, which read the disk at every call. */
  @Provides
  @SingleIn(AppScope::class)
  fun onlineJournal(
    api: VibitsApi,
    loadAppMode: LoadAppModeUseCase,
    loadCredentials: LoadCredentialsUseCase,
    loadPreferences: LoadPreferencesUseCase,
    clock: Clock,
  ): OnlineJournal =
    online ?: ServerJournal(
      api = api,
      documents = createDocuments(),
      connection = { if (loadAppMode() == AppMode.ONLINE) loadCredentials().takeIf { it.isFilled } else null },
      sendDelay = { loadPreferences().memosAutoSyncDebounceDuration },
      scope = createAppCoroutineScope().also { onlineScope = it },
      clock = clock,
    ).also { online = it }

  /** None is entered yet: that is what `AppFeaturesFactory` begins with. */
  @Provides
  @SingleIn(AppScope::class)
  fun journals(
    onlineJournal: OnlineJournal,
    offlineJournal: LocalJournal,
    appCoroutineScope: CoroutineScope,
  ): Journals = JournalsImpl(onlineJournal, offlineJournal, ::createDemoJournal, appCoroutineScope, AppMode.NOT_SELECTED)

  @Provides
  fun serverCheck(api: VibitsApi): ServerCheck = ServerCheckImpl(api)

  @Provides
  fun checkServer(useCase: CheckServerUseCase): CheckServer = useCase

  @Provides
  fun connectServer(useCase: ConnectServerUseCase): ConnectServer = useCase

  @Provides
  fun countUnsent(onlineJournal: OnlineJournal): CountUnsent = CountUnsent { onlineJournal.kept().unsent }

  @OptIn(ExperimentalUuidApi::class)
  @Provides
  @SingleIn(AppScope::class)
  fun newId(): NewId = NewId { Uuid.random().toString() }

  @Provides
  @SingleIn(AppScope::class)
  fun gitHubReleasesApi(httpClient: HttpClient): GitHubReleasesApi = GitHubReleasesApi(httpClient, BuildConfig.RELEASES_URL)

  @Provides
  @SingleIn(AppScope::class)
  fun installationSource(): InstallationSource = createInstallationSource()

  @Provides
  @SingleIn(AppScope::class)
  fun appUpdater(): AppUpdater = AppUpdater()
}

/** In Demo nothing can be lost, so an edit whose thought is gone makes it anew. */
private fun createDemoJournal(): LocalJournal =
  LocalJournal(demoDocuments(currentLocalDate(), TimeZoneContext.System.currentTimeZone()), DEMO_OWNER, asksConflicts = false)

/** `immediate`: when `send` returns on the main thread, the typed text and a started reset are already in the state. */
internal fun createAppCoroutineScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
