package space.be1ski.vibits.core.ui.form

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.filter
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.hint_base_url
import space.be1ski.vibits.core.strings.generated.label_access_token
import space.be1ski.vibits.core.strings.generated.label_base_url
import space.be1ski.vibits.core.strings.generated.msg_connection_failed
import space.be1ski.vibits.core.strings.generated.msg_fill_all_fields

@Composable
fun CredentialFields(
  baseUrl: String,
  token: String,
  onBaseUrlChange: (String) -> Unit,
  onTokenChange: (String) -> Unit,
  enabled: Boolean = true,
) {
  TextField(
    value = baseUrl,
    onValueChange = onBaseUrlChange,
    label = { Text(stringResource(Res.string.label_base_url)) },
    placeholder = { Text(stringResource(Res.string.hint_base_url)) },
    enabled = enabled,
    modifier = Modifier.fillMaxWidth(),
    singleLine = true,
  )
  val tokenState = rememberTextFieldState(token)
  val latestToken by rememberUpdatedState(token)
  val latestOnTokenChange by rememberUpdatedState(onTokenChange)
  LaunchedEffect(token) {
    if (tokenState.text.toString() != token) tokenState.setTextAndPlaceCursorAtEnd(token)
  }
  LaunchedEffect(tokenState) {
    snapshotFlow { tokenState.text.toString() }
      .filter { it != latestToken }
      .collect { latestOnTokenChange(it) }
  }
  SecureTextField(
    state = tokenState,
    label = { Text(stringResource(Res.string.label_access_token)) },
    enabled = enabled,
    modifier = Modifier.fillMaxWidth(),
  )
}

@Composable
fun credentialValidationErrorMessage(error: CredentialValidationError): String =
  when (error) {
    CredentialValidationError.FILL_ALL_FIELDS -> stringResource(Res.string.msg_fill_all_fields)
    CredentialValidationError.CONNECTION_FAILED -> stringResource(Res.string.msg_connection_failed)
  }
