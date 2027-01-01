package space.be1ski.vibits.web.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_use_here
import space.be1ski.vibits.core.strings.generated.msg_open_in_other_tab
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.core.ui.theme.VibitsTheme

private val TEXT_MAX_WIDTH = 400.dp

/** In the theme and the language of the system: the settings belong to the tab that works. */
@Composable
internal fun OtherTabMessage(onUseHere: () -> Unit) {
  VibitsTheme {
    Surface(Modifier.fillMaxSize()) {
      Box(contentAlignment = Alignment.Center) {
        Column(
          modifier = Modifier.widthIn(max = TEXT_MAX_WIDTH).verticalScroll(rememberScrollState()).padding(Indent.xl),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(Indent.xl),
        ) {
          Text(
            text = stringResource(Res.string.msg_open_in_other_tab),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
          )
          Button(onClick = onUseHere) { Text(stringResource(Res.string.action_use_here)) }
        }
      }
    }
  }
}
