package space.be1ski.vibits.feature.feed.presentation.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.msg_no_habits_tracked
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.core.ui.date.DateFormatter
import space.be1ski.vibits.core.ui.habits.localizedHabitLabel
import space.be1ski.vibits.core.ui.icons.Icons
import space.be1ski.vibits.feature.feed.presentation.FeedCard
import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.demoHabit
import space.be1ski.vibits.feature.habits.domain.toHabitConfigs

@Composable
internal fun DayContent(
  card: FeedCard.OfDay,
  dateFormatter: DateFormatter,
  demoMode: Boolean,
) {
  val colors = card.list.toHabitConfigs().associate { it.tag to it.color }
  val doneHabits = card.shown.habits.filter { it.done }
  Column(verticalArrangement = Arrangement.spacedBy(Indent.xs)) {
    Row(
      horizontalArrangement = Arrangement.SpaceBetween,
      modifier = Modifier.fillMaxWidth(),
    ) {
      HeaderText(dateFormatter.monthDayYear(card.day.date))
      if (card.shown.of > 0) HeaderText("${card.shown.done}/${card.shown.of}")
    }
    doneHabits.forEach { DoneHabitRow(HabitConfig(it.id, it.label, colors[it.id] ?: DefaultHabitColor), demoMode) }
    if (doneHabits.isEmpty()) {
      Text(
        text = stringResource(Res.string.msg_no_habits_tracked),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun HeaderText(text: String) =
  Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun DoneHabitRow(
  habit: HabitConfig,
  demoMode: Boolean,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(Indent.s),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = Icons.Filled.CheckCircle,
      contentDescription = null,
      tint = Color(habit.color.argb),
      modifier = Modifier.size(20.dp),
    )
    Text(
      text = localizedHabitLabel(habit.label, habit.demoHabit(), demoMode),
      style = MaterialTheme.typography.bodyMedium,
    )
  }
}
