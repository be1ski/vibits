package space.be1ski.vibits.feature.mode.presentation.view

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.core.ui.form.credentialValidationErrorMessage

/** The message lies over the hidden description: the cards do not move, unless the message is the longer one. */
@Composable
internal fun ModeDescription(
  description: String,
  isUnsaved: Boolean,
  textAlign: TextAlign,
  minLines: Int,
) {
  Box(modifier = Modifier.fillMaxWidth(), propagateMinConstraints = true) {
    Text(
      text = description,
      modifier = if (isUnsaved) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = textAlign,
      minLines = minLines,
    )
    if (isUnsaved) {
      Text(
        text = credentialValidationErrorMessage(CredentialValidationError.SAVE_FAILED),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        textAlign = textAlign,
      )
    }
  }
}
