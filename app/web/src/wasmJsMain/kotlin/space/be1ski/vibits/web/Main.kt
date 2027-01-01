package space.be1ski.vibits.web

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import space.be1ski.vibits.feature.homescreen.di.AppDependencies
import space.be1ski.vibits.feature.homescreen.di.AppGraph
import space.be1ski.vibits.feature.homescreen.presentation.view.AppRoot
import space.be1ski.vibits.web.view.OtherTabMessage

private sealed interface Page {
  class App(
    val dependencies: AppDependencies,
  ) : Page

  class OtherTab(
    val useHere: () -> Unit,
  ) : Page
}

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
  var page by mutableStateOf<Page?>(null)
  var isStopped = false
  var effects: Job? = null

  fun show(next: Page) {
    val isFirst = page == null
    page = next
    if (!isFirst) return
    ComposeViewport(document.getElementById("root")!!) {
      when (val current = page) {
        // Skiko can still be loading when the page is stopped, and then the first composition comes after that
        is Page.App ->
          if (!isStopped) {
            effects = rememberCompositionContext().effectCoroutineContext[Job]
            AppRoot(current.dependencies)
          }
        is Page.OtherTab -> OtherTabMessage(current.useHere)
        null -> Unit
      }
    }
  }

  runAsLiveTab(
    start = { savedDrafts ->
      val dependencies = AppGraph.createAppDependencies()
      if (savedDrafts != null) {
        // AppRoot corrects the mode too, but these features are created before it and read the mode from the store
        dependencies.fixInvalidOnlineMode()
        AppGraph.getFeaturesHolder().current(savedDrafts)
      }
      show(Page.App(dependencies))
    },
    showTaken = { useHere -> show(Page.OtherTab(useHere)) },
    stop = {
      isStopped = true
      effects?.cancelAndJoin()
      AppGraph.endGraph()
    },
  )
}
