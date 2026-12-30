package space.be1ski.vibits.core.ui.form

import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/**
 * A text field that owns its text and undo history and reports the text on the screen. Pass [state] and the object
 * itself, as the input transformation, to the field: an edit is then reported in the call that makes it, or reverted
 * while [acceptsText] is false. Undo and redo bypass the transformation, so call [flush] before acting on the text,
 * and clear the undo history of [state] when [acceptsText] becomes false.
 */
class FormField internal constructor(
  initialText: String,
  private val acceptsText: () -> Boolean,
  private val onTextChange: (String) -> Unit,
) : InputTransformation {
  val state = TextFieldState(initialText)
  private var reportedText by mutableStateOf(initialText)
  internal val hasUnreportedText: Boolean get() = state.text.toString() != reportedText

  override fun TextFieldBuffer.transformInput() {
    val text = asCharSequence().toString()
    if (acceptsText()) {
      report(text)
    } else if (text != originalText.toString()) {
      revertAllChanges()
    }
  }

  fun flush() {
    if (acceptsText()) report(state.text.toString())
  }

  private fun report(text: String) {
    if (text != reportedText) {
      reportedText = text
      onTextChange(text)
    }
  }
}

/** A new [key] starts a new field with [initialText]; without one a changed [initialText] is ignored. */
@Composable
fun rememberFormField(
  key: Int,
  initialText: String,
  acceptsText: () -> Boolean = { true },
  onTextChange: (String) -> Unit,
): FormField {
  val latestAcceptsText by rememberUpdatedState(acceptsText)
  val latestOnTextChange by rememberUpdatedState(onTextChange)
  // Not rememberTextFieldState: on Android it would also write the text, a token included, into the saved instance state
  val field = remember(key) { FormField(initialText, { latestAcceptsText() }, { latestOnTextChange(it) }) }
  // Reading the text here recomposes after undo and redo. A snapshotFlow would skip a text it has already seen
  if (field.hasUnreportedText) {
    SideEffect { field.flush() }
  }
  // Undo and redo are reported with the next frame, and Android can save the state of a stopped app before it
  LifecycleEventEffect(Lifecycle.Event.ON_STOP) { field.flush() }
  return field
}
