package space.be1ski.vibits.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.platform.LocalConfiguration
import space.be1ski.vibits.feature.homescreen.di.AppGraph
import space.be1ski.vibits.feature.homescreen.presentation.view.AppRoot

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val dependencies = AppGraph.createAppDependencies()
    setContent {
      // With every configuration Android puts the default locale back to that of the system. Not in onConfigurationChanged:
      // a half turn, from one landscape to the other, does it too and does not call the activity.
      LocalConfiguration.current
      dependencies.localeProvider.configureLocale(dependencies.loadPreferences().language)
      AppRoot(dependencies)
    }
  }
}
