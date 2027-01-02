package space.be1ski.vibits.feature.homescreen

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import space.be1ski.vibits.core.platform.app.DesktopStoragePaths
import space.be1ski.vibits.core.platform.test.MemoryPreferences
import space.be1ski.vibits.core.platform.test.useMemoryPreferences
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import java.io.File
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.prefs.Preferences
import kotlin.io.path.createTempDirectory
import kotlin.time.Duration.Companion.seconds

private const val NOON = 12

/** A home folder, an environment and preferences for one test: nothing it starts can reach the stores of the user. Midnight is far. */
class TestHome(
  environment: String,
) : AutoCloseable {
  private val original = listOf("user.home", "vibits.env").associateWith { System.getProperty(it) }
  private val zone = TimeZone.getDefault()
  val preferences: MemoryPreferences = useMemoryPreferences()
  val folder: File = createTempDirectory("vibits-$environment").toFile()

  init {
    System.setProperty("user.home", folder.path)
    System.setProperty("vibits.env", environment)
    TimeZone.setDefault(TimeZone.getTimeZone("GMT%+d".format(NOON - OffsetDateTime.now(ZoneOffset.UTC).hour)))
    // On Linux a variable can name another folder for the data
    if (!DesktopStoragePaths.appDataDir().startsWith(folder.toPath())) {
      close()
      error("The data of the app is outside of $folder")
    }
  }

  /** What 1.9.0 kept, under the names it had: a database with its side files, and the address and the token of a Memos. */
  fun putOldStores() {
    val old = DesktopStoragePaths.oldDataDir().toFile().also { it.mkdirs() }
    listOf("memos.db", "memos.db-wal", "memos.db-shm").forEach { File(old, it).writeText("old") }
    with(oldNode(Preferences.userRoot())) {
      put("base_url", "https://memos.example")
      put("token", "old-token")
      put("app_mode", "ONLINE")
      flush()
    }
  }

  /** A connection, by default to nobody, and the copy of an account without records. */
  fun putOnlineCopy(address: String = "http://127.0.0.1:1") {
    val data = DesktopStoragePaths.appDataDir().toFile()
    mapOf("queue" to """{"account":"alice","unsent":[]}""", "habits" to """{"lists":[],"days":[]}""", "thoughts" to """{"thoughts":[]}""")
      .forEach { (name, text) -> File(data, "$name.json").writeText(text) }
    Preferences.userRoot().node(DesktopStoragePaths.preferencesNode()).put("connection", "$address\na-key")
  }

  private fun oldNode(root: Preferences) = root.node(DesktopStoragePaths.oldPreferencesNode())

  /** The files in the home folder by their path, without the library that draws, and the nodes of the preferences. */
  fun names(): List<String> =
    folder
      .walk()
      .filter { it.isFile }
      .map { it.relativeTo(folder).invariantSeparatorsPath }
      .filterNot { it.startsWith(".skiko/") }
      .sorted()
      .toList() + preferences.childrenNames().sorted()

  override fun close() {
    TimeZone.setDefault(zone)
    original.forEach { (name, value) -> if (value == null) System.clearProperty(name) else System.setProperty(name, value) }
    folder.deleteRecursively()
  }
}

internal fun AppFeatures.saveThought(text: String) {
  feed.send(FeedAction.CreateDialog.ShowCreateDialog)
  feed.send(FeedAction.CreateDialog.UpdateCreateContent(text))
  feed.send(FeedAction.CreateDialog.ConfirmCreateDialog)
}

/** The disk takes no write before [block] has counted the latch down or is over. */
internal suspend fun <T> holdingTheDisk(block: suspend CoroutineScope.(CountDownLatch) -> T): T =
  coroutineScope {
    val diskAnswers = CountDownLatch(1)
    // All the threads it is written from
    repeat(maxOf(64, Runtime.getRuntime().availableProcessors())) { launch(Dispatchers.IO) { diskAnswers.await() } }
    try {
      block(diskAnswers)
    } finally {
      diskAnswers.countDown()
    }
  }

/** Returns when the write has begun. Only for a held disk: a fast one can be done before anyone looks. */
internal suspend fun AppFeatures.beginThought(text: String) {
  saveThought(text)
  feed.state.first { it.createDialogSaving }
}

internal fun onMainThread(block: suspend CoroutineScope.() -> Unit) =
  runBlocking {
    withTimeout(30.seconds) { withContext(Dispatchers.Main) { block() } }
  }
