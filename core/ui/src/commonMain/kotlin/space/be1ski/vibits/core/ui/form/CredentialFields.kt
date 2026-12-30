package space.be1ski.vibits.core.ui.form

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.hint_base_url
import space.be1ski.vibits.core.strings.generated.label_access_token
import space.be1ski.vibits.core.strings.generated.label_base_url
import space.be1ski.vibits.core.strings.generated.msg_connection_failed
import space.be1ski.vibits.core.strings.generated.msg_fill_all_fields
import space.be1ski.vibits.core.strings.generated.msg_https_required
import space.be1ski.vibits.core.strings.generated.msg_save_failed

@Composable
fun CredentialFields(
  fields: CredentialFormFields,
  enabled: Boolean = true,
) {
  TextField(
    state = fields.baseUrl.state,
    label = { Text(stringResource(Res.string.label_base_url)) },
    placeholder = { Text(stringResource(Res.string.hint_base_url)) },
    enabled = enabled,
    modifier = Modifier.fillMaxWidth(),
    inputTransformation = fields.baseUrl,
    lineLimits = TextFieldLineLimits.SingleLine,
  )
  SecureTextField(
    state = fields.token.state,
    label = { Text(stringResource(Res.string.label_access_token)) },
    enabled = enabled,
    modifier = Modifier.fillMaxWidth(),
    inputTransformation = fields.token,
  )
}

@Composable
fun credentialValidationErrorMessage(error: CredentialValidationError): String =
  when (error) {
    CredentialValidationError.FILL_ALL_FIELDS -> stringResource(Res.string.msg_fill_all_fields)
    CredentialValidationError.CONNECTION_FAILED -> stringResource(Res.string.msg_connection_failed)
    CredentialValidationError.HTTPS_REQUIRED -> stringResource(Res.string.msg_https_required)
    CredentialValidationError.SAVE_FAILED -> stringResource(Res.string.msg_save_failed)
  }
