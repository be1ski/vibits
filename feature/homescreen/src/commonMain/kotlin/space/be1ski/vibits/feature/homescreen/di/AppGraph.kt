package space.be1ski.vibits.feature.homescreen.di

import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.createGraph
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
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
import space.be1ski.vibits.core.utils.date.currentLocalDate
import space.be1ski.vibits.feature.auth.data.platform.CredentialsStore
import space.be1ski.vibits.feature.auth.data.platform.createCredentialsStore
import space.be1ski.vibits.feature.changelog.data.GitHubReleasesApi
import space.be1ski.vibits.feature.changelog.data.platform.createInstallationSource
import space.be1ski.vibits.feature.changelog.domain.repository.InstallationSource
import space.be1ski.vibits.feature.journal.data.DocumentName
import space.be1ski.vibits.feature.journal.data.Documents
import space.be1ski.vibits.feature.journal.data.JournalsImpl
import space.be1ski.vibits.feature.journal.data.LocalJournal
import space.be1ski.vibits.feature.journal.data.demoDocuments
import space.be1ski.vibits.feature.journal.data.platform.createDocuments
import space.be1ski.vibits.feature.journal.domain.DEMO_OWNER
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.NewId
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER
import space.be1ski.vibits.feature.journal.domain.OfflineData
import space.be1ski.vibits.feature.memos.data.platform.createMemoCache
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.mode.data.platform.AppModeStore
import space.be1ski.vibits.feature.mode.data.platform.createAppModeStore
import space.be1ski.vibits.feature.mode.domain.repository.CountUnsent
import space.be1ski.vibits.feature.mode.domain.usecase.CheckConnectionUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.CheckServer
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectOnlineUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectServer
import space.be1ski.vibits.feature.sync.data.platform.LocalTransaction
import space.be1ski.vibits.feature.sync.data.platform.SyncOperationStore
import space.be1ski.vibits.feature.sync.data.platform.createLocalTransaction
import space.be1ski.vibits.feature.sync.data.platform.createSyncOperationStore
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations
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

    /** Of the graphs that were left and can still be writing. */
    private var workOfLeft: List<Job> = emptyList()

    internal fun getGraph(): AppGraph = instance ?: createGraph<AppGraph>().also { instance = it }

    fun createAppDependencies(): AppDependencies = getGraph().appDependencies

    fun getFeaturesHolder(): AppFeaturesHolder = getGraph().featuresHolder

    fun resetGraph() {
      leaveGraph()
      // The saved state of the activity can be older than the reset, and its drafts must not come back
      getFeaturesHolder().release()
    }

    /** Ends the app of this process. Returns once all work it had begun is over, and unlike [resetGraph] makes no new graph. */
    suspend fun endGraph() {
      leaveGraph()
      workOfLeft.joinAll()
    }

    private fun leaveGraph() {
      val work = instance?.appCoroutineScope?.coroutineContext?.job
      instance = null
      work?.cancel()
      workOfLeft = workOfLeft.filterNot { it.isCompleted } + listOfNotNull(work)
    }
  }

  private val workBefore = workOfLeft

  @Provides
  @SingleIn(AppScope::class)
  fun httpClient(): HttpClient = createHttpClient()

  @Provides
  @SingleIn(AppScope::class)
  fun credentialsStore(): CredentialsStore = createCredentialsStore()

  @Provides
  @SingleIn(AppScope::class)
  fun memoCache(): MemoCache = createMemoCache()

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
  fun documents(): Documents = DocumentsAfter(workBefore, createDocuments())

  @Provides
  @SingleIn(AppScope::class)
  fun offlineJournal(documents: Documents): LocalJournal = LocalJournal(documents, OFFLINE_OWNER, asksConflicts = true)

  @Provides
  fun offlineData(offlineJournal: LocalJournal): OfflineData = offlineJournal

  /** None is entered yet: that is what `AppFeaturesFactory` begins with. */
  @Provides
  @SingleIn(AppScope::class)
  fun journals(
    bridge: MemosJournal,
    offlineJournal: LocalJournal,
    appCoroutineScope: CoroutineScope,
  ): Journals = BridgeJournals(bridge, JournalsImpl(bridge, offlineJournal, ::createDemoJournal, appCoroutineScope, AppMode.NOT_SELECTED))

  @Provides
  fun checkServer(old: CheckConnectionUseCase): CheckServer = old

  @Provides
  fun connectServer(old: ConnectOnlineUseCase): ConnectServer = old

  // The old queue tells that something waits, but not how much.
  @Provides
  fun countUnsent(operations: OfflineFirstMemoOperations): CountUnsent = CountUnsent { if (operations.hasUnsentChanges()) 1 else 0 }

  @OptIn(ExperimentalUuidApi::class)
  @Provides
  @SingleIn(AppScope::class)
  fun newId(): NewId = NewId { Uuid.random().toString() }

  @Provides
  @SingleIn(AppScope::class)
  fun syncOperationStore(): SyncOperationStore = createSyncOperationStore()

  @Provides
  @SingleIn(AppScope::class)
  fun localTransaction(): LocalTransaction = createLocalTransaction()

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

/** [documents] once [work] is over: a change that is still being written would come behind the first reading and be lost. */
private class DocumentsAfter(
  private val work: List<Job>,
  private val documents: Documents,
) : Documents {
  override suspend fun read(name: DocumentName): String? {
    work.joinAll()
    return documents.read(name)
  }

  override suspend fun write(
    name: DocumentName,
    text: String,
  ) {
    work.joinAll()
    documents.write(name, text)
  }

  override suspend fun delete(name: DocumentName) {
    work.joinAll()
    documents.delete(name)
  }
}

/** In Demo nothing can be lost, so an edit whose thought is gone makes it anew. */
private fun createDemoJournal(): LocalJournal =
  LocalJournal(demoDocuments(currentLocalDate(), TimeZoneContext.System.currentTimeZone()), DEMO_OWNER, asksConflicts = false)

/** `immediate`: when `send` returns on the main thread, the typed text and a started reset are already in the state. */
internal fun createAppCoroutineScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
