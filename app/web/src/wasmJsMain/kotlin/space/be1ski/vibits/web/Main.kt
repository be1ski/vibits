package space.be1ski.vibits.web

import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document
import kotlinx.coroutines.cancel
import space.be1ski.vibits.feature.homescreen.di.AppGraph
import space.be1ski.vibits.feature.homescreen.presentation.view.AppRoot
import kotlin.coroutines.CoroutineContext

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
  var isStopped = false
  var effects: CoroutineContext? = null

  runAsLiveTab(
    start = { savedDrafts ->
      val dependencies = AppGraph.createAppDependencies()
      if (savedDrafts != null) {
        // AppRoot corrects the mode too, but these features are created before it and read the mode from the store
        dependencies.fixInvalidOnlineMode()
        AppGraph.getFeaturesHolder().current(savedDrafts)
      }
      ComposeViewport(document.getElementById("root")!!) {
        // Skiko can still be loading when the page is stopped, and then the first composition comes after that
        if (!isStopped) {
          effects = rememberCompositionContext().effectCoroutineContext
          AppRoot(dependencies)
        }
      }
    },
    stop = {
      isStopped = true
      effects?.cancel()
      AppGraph.resetGraph()
    },
  )
}
