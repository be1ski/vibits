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
import space.be1ski.vibits.core.strings.generated.label_base_url
import space.be1ski.vibits.core.strings.generated.label_server_key
import space.be1ski.vibits.core.strings.generated.msg_data_load_failure
import space.be1ski.vibits.core.strings.generated.msg_fill_all_fields
import space.be1ski.vibits.core.strings.generated.msg_https_required
import space.be1ski.vibits.core.strings.generated.msg_key_unknown
import space.be1ski.vibits.core.strings.generated.msg_no_server_here
import space.be1ski.vibits.core.strings.generated.msg_save_failed
import space.be1ski.vibits.core.strings.generated.msg_storage_down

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
    label = { Text(stringResource(Res.string.label_server_key)) },
    enabled = enabled,
    modifier = Modifier.fillMaxWidth(),
    inputTransformation = fields.token,
  )
}

@Composable
fun credentialValidationErrorMessage(error: CredentialValidationError): String =
  when (error) {
    CredentialValidationError.FillAllFields -> stringResource(Res.string.msg_fill_all_fields)
    CredentialValidationError.NoServer -> stringResource(Res.string.msg_no_server_here)
    CredentialValidationError.UnknownKey -> stringResource(Res.string.msg_key_unknown)
    is CredentialValidationError.StorageDown -> stringResource(Res.string.msg_storage_down, error.reason)
    CredentialValidationError.HttpsRequired -> stringResource(Res.string.msg_https_required)
    CredentialValidationError.Unreadable -> stringResource(Res.string.msg_data_load_failure)
    CredentialValidationError.SaveFailed -> stringResource(Res.string.msg_save_failed)
  }
