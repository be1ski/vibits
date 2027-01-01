package space.be1ski.vibits.feature.feed.presentation.view

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.ElapsedCommand
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.contract.listOn
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_delete
import space.be1ski.vibits.core.strings.generated.format_habit_marks_for
import space.be1ski.vibits.core.strings.generated.hint_held_clock
import space.be1ski.vibits.core.strings.generated.hint_held_hidden_content
import space.be1ski.vibits.core.strings.generated.hint_held_list_conflict
import space.be1ski.vibits.core.strings.generated.hint_held_other
import space.be1ski.vibits.core.strings.generated.hint_held_reserved_text
import space.be1ski.vibits.core.strings.generated.hint_held_unknown_habit
import space.be1ski.vibits.core.strings.generated.hint_refused_day_too_long
import space.be1ski.vibits.core.strings.generated.hint_refused_text_too_long
import space.be1ski.vibits.core.strings.generated.label_deleted_memo
import space.be1ski.vibits.core.strings.generated.label_habits_config
import space.be1ski.vibits.core.strings.generated.msg_deleted_elsewhere
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.core.ui.date.rememberDateFormatter
import space.be1ski.vibits.feature.habits.domain.toHabitConfigs
import space.be1ski.vibits.feature.journal.domain.Held

/** What the change was. [lists] are those of the journal: they know the names of the habits. */
@Composable
internal fun HeldCommand(
  command: Command,
  lists: List<HabitList>,
) {
  when (command) {
    is PutThought -> HeldText(command.text)
    is DeleteThought -> {
      TitleText(stringResource(Res.string.label_deleted_memo))
      HeldText(command.base)
    }
    is PutHabitList -> {
      TitleText(stringResource(Res.string.label_habits_config))
      HabitRows(command.habits)
    }
    is DeleteHabitList -> {
      TitleText("${stringResource(Res.string.action_delete)}: ${stringResource(Res.string.label_habits_config)}")
      HabitRows(command.base)
    }
    is SetMarks -> {
      TitleText(stringResource(Res.string.format_habit_marks_for, rememberDateFormatter().monthDayYear(command.date)))
      HeldMarks(command, lists)
    }
    is ElapsedCommand -> Unit // The app sends none
  }
}

/** Why the change is held, for a thought with another text there the two versions say it. */
@Composable
internal fun HeldReason(
  held: Held,
  command: Command,
) {
  when (held) {
    is Held.ThoughtChanged -> ReasonText(stringResource(Res.string.msg_deleted_elsewhere))
    is Held.ListChanged -> {
      val listThere = held.now
      if (listThere == null) {
        ReasonText(stringResource(Res.string.msg_deleted_elsewhere))
      } else {
        ReasonText(stringResource(Res.string.hint_held_list_conflict))
        HabitListContent(listThere, rememberDateFormatter(), TimeZoneContext.System.currentTimeZone(), demoMode = false)
      }
    }
    is Held.Refused -> ReasonText(hintOf(held, command))
  }
}

@Composable
private fun hintOf(
  refused: Held.Refused,
  command: Command,
): String {
  val serverTime = (refused.error as? ApiError.Clock)?.serverTime
  return when {
    refused.code == "too_long" && command is PutThought -> stringResource(Res.string.hint_refused_text_too_long)
    refused.code == "too_long" && command is SetMarks -> stringResource(Res.string.hint_refused_day_too_long)
    refused.code == "reserved_text" -> stringResource(Res.string.hint_held_reserved_text)
    refused.code == "hidden_content" -> stringResource(Res.string.hint_held_hidden_content)
    refused.code == "unknown_habit" -> stringResource(Res.string.hint_held_unknown_habit)
    serverTime != null -> {
      val localTime = serverTime.instant.toLocalDateTime(TimeZoneContext.System.currentTimeZone())
      stringResource(Res.string.hint_held_clock, rememberDateFormatter().dateTime(localTime))
    }
    else -> stringResource(Res.string.hint_held_other, refused.code)
  }
}

@Composable
internal fun ReasonText(text: String) =
  Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** A long text scrolls in its own place, so that the buttons stay near. It can be copied: sometimes that is all that is left. */
@Composable
internal fun HeldText(text: String) {
  Box(
    modifier =
      Modifier
        .fillMaxWidth()
        .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small)
        .heightIn(max = 160.dp)
        .verticalScroll(rememberScrollState())
        .padding(Indent.xs),
  ) {
    SelectionContainer { Text(text, style = MaterialTheme.typography.bodyMedium) }
  }
}

@Composable
private fun TitleText(text: String) = Text(text, style = MaterialTheme.typography.titleSmall)

@Composable
private fun HabitRows(habits: List<Habit>) = habits.toHabitConfigs().forEach { HabitRow(it, demoMode = false) }

/** Set or taken away: the person may have to make the change again. */
@Composable
private fun HeldMarks(
  command: SetMarks,
  lists: List<HabitList>,
) {
  val names =
    lists
      .listOn(command.date, TimeZoneContext.System.currentTimeZone())
      ?.habits
      .orEmpty()
      .associate { it.id to it.label }
  command.marks.forEach { mark ->
    Row(
      modifier = Modifier.semantics(mergeDescendants = true) { toggleableState = ToggleableState(mark.done) },
      horizontalArrangement = Arrangement.spacedBy(Indent.xs),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Checkbox(checked = mark.done, onCheckedChange = null, enabled = false)
      Text(names[mark.habit] ?: mark.habit.replace('_', ' '), style = MaterialTheme.typography.bodyMedium)
    }
  }
}
