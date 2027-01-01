package space.be1ski.vibits.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import space.be1ski.vibits.core.platform.app.DesktopStoragePaths
import space.be1ski.vibits.core.platform.app.RESTART_VARIABLE
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.desktop.view.VibitsMenuBar
import space.be1ski.vibits.feature.homescreen.di.AppGraph
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.view.AppRoot
import java.awt.Dimension
import kotlin.system.exitProcess
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val MIN_WINDOW_WIDTH = 640
private const val MIN_WINDOW_HEIGHT = 480
private val POSTS_LIST_HEIGHT = 200.dp
private val RESTART_PATIENCE = 3.seconds

fun main() {
  val dataFolder = DesktopStoragePaths.appDataDir()
  val patience = if (System.getenv(RESTART_VARIABLE) == null) Duration.ZERO else RESTART_PATIENCE
  if (!lockDataFolder(dataFolder, patience)) {
    System.err.println("Vibits is already running and works on $dataFolder")
    exitProcess(1)
  }
  application {
    val dependencies = AppGraph.createAppDependencies()
    var features by remember { mutableStateOf<AppFeatures?>(null) }
    var appliedLanguage by remember { mutableStateOf<AppLanguage?>(null) }
    val windowState =
      rememberWindowState(
        width = 900.dp,
        height = 700.dp,
      )

    features?.let { f ->
      val appState by f.app.state.collectAsState()
      val postsVisible = appState.selectedScreen == Screen.STATS && appState.postsListExpanded
      var previousPostsVisible by remember { mutableStateOf(postsVisible) }
      LaunchedEffect(postsVisible) {
        if (postsVisible != previousPostsVisible) {
          val delta = if (postsVisible) POSTS_LIST_HEIGHT else -POSTS_LIST_HEIGHT
          windowState.size =
            DpSize(
              width = windowState.size.width,
              height = (windowState.size.height + delta).coerceAtLeast(MIN_WINDOW_HEIGHT.dp),
            )
          previousPostsVisible = postsVisible
        }
      }
    }

    Window(
      onCloseRequest = ::exitApplication,
      title = "Vibits",
      state = windowState,
      icon = painterResource("icon.png"),
    ) {
      window.minimumSize = Dimension(MIN_WINDOW_WIDTH, MIN_WINDOW_HEIGHT)
      key(appliedLanguage) {
        features?.let { VibitsMenuBar(it) }
      }
      AppRoot(
        dependencies = dependencies,
        onFeaturesReady = { features = it },
        onLanguageApplied = { appliedLanguage = it },
      )
    }
  }
}
