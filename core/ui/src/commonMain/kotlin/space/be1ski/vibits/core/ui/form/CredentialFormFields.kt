package space.be1ski.vibits.core.ui.form

import androidx.compose.runtime.Composable

/** Created next to the dialog, because its Save button has to [flush] the fields before it acts. */
class CredentialFormFields internal constructor(
  internal val baseUrl: FormField,
  internal val token: FormField,
) {
  fun flush() {
    baseUrl.flush()
    token.flush()
  }
}

/** The fields own their texts: [baseUrl] and [token] replace them only together with a new [fillId]. */
@Composable
fun rememberCredentialFormFields(
  baseUrl: String,
  token: String,
  fillId: Int,
  onBaseUrlChange: (String) -> Unit,
  onTokenChange: (String) -> Unit,
): CredentialFormFields =
  CredentialFormFields(
    baseUrl = rememberFormField(key = fillId, initialText = baseUrl, onTextChange = onBaseUrlChange),
    token = rememberFormField(key = fillId, initialText = token, onTextChange = onTokenChange),
  )
