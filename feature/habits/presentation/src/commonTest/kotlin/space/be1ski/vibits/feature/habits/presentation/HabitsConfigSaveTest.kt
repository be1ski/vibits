package space.be1ski.vibits.feature.habits.presentation

import space.be1ski.vibits.core.elm.test.ReducerTestScope
import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.parseConfigFromContent
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.reducer.habitsReducer
import space.be1ski.vibits.feature.habits.presentation.state.EditableHabit
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals

private typealias HabitsTestScope = ReducerTestScope<HabitsAction, HabitsState, HabitsEffect, Nothing>

class HabitsConfigSaveTest {
  private val blue = HabitColor(0xFF2196F3L)
  private val gym = HabitConfig("gym", "gym", blue)
  private val configMemo = Memo(name = "memos/config", content = "#habits/config\n\ngym | #habits/gym | #2196F3\n")

  @Test
  fun `when renamed habit leaves its name to a new one then new config has two tags`() =
    habitsReducer.test(HabitsState()) {
      renameGymAndAddGym(existingMemo = null)

      send(HabitsAction.Config.SaveConfigDialog)

      assertCommands(
        HabitsEffect.SaveConfig(
          "#habits/config\n\nЗал | #habits/gym | #2196F3\ngym | #habits/gym_2 | #4CAF50\n",
          openedMemo = null,
          saveId = 1,
        ),
      )
    }

  @Test
  fun `when renamed habit leaves its name to a new one then edited config has two tags`() =
    habitsReducer.test(HabitsState()) {
      renameGymAndAddGym(existingMemo = configMemo)

      send(HabitsAction.Config.SaveConfigDialog)
      send(HabitsAction.ConfigWarning.ConfirmEditExistingConfig)

      assertCommands(
        HabitsEffect.UpdateMemo(configMemo, "#habits/config\n\nЗал | #habits/gym | #2196F3\ngym | #habits/gym_2 | #4CAF50\n", saveId = 1),
      )
    }

  @Test
  fun `when renamed habit leaves its name to a new one then config created instead has two tags`() =
    habitsReducer.test(HabitsState()) {
      renameGymAndAddGym(existingMemo = configMemo)

      send(HabitsAction.Config.SaveConfigDialog)
      send(HabitsAction.ConfigWarning.CreateNewConfigInstead)

      assertCommands(
        HabitsEffect.CreateMemo("#habits/config\n\nЗал | #habits/gym | #2196F3\ngym | #habits/gym_2 | #4CAF50\n", saveId = 1),
      )
    }

  @Test
  fun `when new habits have one name then each gets its own tag`() =
    assertSaved(
      listOf(new("gym"), new("gym"), new("gym")),
      "gym | #habits/gym | #2196F3\ngym | #habits/gym_2 | #2196F3\ngym | #habits/gym_3 | #2196F3\n",
    )

  @Test
  fun `when the next number is taken too then new habit gets the one after it`() =
    assertSaved(
      listOf(existing("gym", "Зал"), new("gym"), existing("gym_2", "Legs")),
      "Зал | #habits/gym | #2196F3\ngym | #habits/gym_3 | #2196F3\nLegs | #habits/gym_2 | #2196F3\n",
    )

  @Test
  fun `when a later new habit has the numbered tag as its name then an earlier one skips that number`() =
    habitsReducer.test(HabitsState()) {
      renameGymAndDelete("gym 2" to "gym_2")
      addHabit("gym")
      addHabit("gym 2")

      send(HabitsAction.Config.SaveConfigDialog)

      assertCommands(
        HabitsEffect.SaveConfig(
          "#habits/config\n\nЗал | #habits/gym | #2196F3\ngym | #habits/gym_3 | #4CAF50\ngym 2 | #habits/gym_2 | #4CAF50\n",
          openedMemo = null,
          saveId = 1,
        ),
      )
    }

  @Test
  fun `when an earlier new habit has the numbered tag as its name then a later one skips that number`() =
    habitsReducer.test(HabitsState()) {
      renameGymAndDelete("gym 2" to "gym_2")
      addHabit("gym 2")
      addHabit("gym")

      send(HabitsAction.Config.SaveConfigDialog)

      assertCommands(
        HabitsEffect.SaveConfig(
          "#habits/config\n\nЗал | #habits/gym | #2196F3\ngym 2 | #habits/gym_2 | #4CAF50\ngym | #habits/gym_3 | #4CAF50\n",
          openedMemo = null,
          saveId = 1,
        ),
      )
    }

  @Test
  fun `when a later new habit has the numbered tag as its name with two prefixes then an earlier one skips that number`() =
    habitsReducer.test(HabitsState()) {
      renameGymAndDelete("gym 2" to "gym_2", "gym 3" to "gym_3")
      addHabit("gym")
      addHabit("gym 2")
      addHabit("#habit/#habit/gym 3")

      send(HabitsAction.Config.SaveConfigDialog)

      assertCommands(
        HabitsEffect.SaveConfig(
          "#habits/config\n\nЗал | #habits/gym | #2196F3\ngym | #habits/gym_4 | #4CAF50\n" +
            "gym 2 | #habits/gym_2 | #4CAF50\n#habit/#habit/gym 3 | #habits/gym_3 | #4CAF50\n",
          openedMemo = null,
          saveId = 1,
        ),
      )
    }

  @Test
  fun `when new habit has the tag of an existing one as its name with two prefixes then both are read back`() =
    habitsReducer.test(
      HabitsState(showConfigDialog = true, editingHabits = listOf(existing("gym", "Gym"), new("#habit/#habit/gym"))),
    ) {
      send(HabitsAction.Config.SaveConfigDialog)

      assertEquals(
        listOf(HabitConfig("#habits/gym", "Gym", blue), HabitConfig("#habits/gym_2", "#habit/#habit/gym", blue)),
        parseConfigFromContent(assertHasCommand<HabitsEffect.SaveConfig>().content),
      )
    }

  @Test
  fun `when existing habit is below a new one with its tag then existing habit keeps the tag`() =
    assertSaved(
      listOf(new("gym"), existing("gym", "Зал")),
      "gym | #habits/gym_2 | #2196F3\nЗал | #habits/gym | #2196F3\n",
    )

  @Test
  fun `when new habit has the name of a habit deleted in the same dialog then it takes over the tag`() =
    habitsReducer.test(HabitsState()) {
      send(HabitsAction.Config.OpenConfigDialog(listOf(gym), todayConfigMemo = null))
      send(HabitsAction.Config.DeleteHabit(state.editingHabits.single().id))
      addHabit("gym")

      send(HabitsAction.Config.SaveConfigDialog)

      assertCommands(HabitsEffect.SaveConfig("#habits/config\n\ngym | #habits/gym | #4CAF50\n", openedMemo = null, saveId = 1))
    }

  @Test
  fun `when habit with a second habits prefix is deleted and added again in one dialog then it keeps its tag`() =
    habitsReducer.test(HabitsState()) {
      send(
        HabitsAction.Config.OpenConfigDialog(listOf(HabitConfig("#habits/x", "#habits/#habits/x", blue)), todayConfigMemo = null),
      )
      send(HabitsAction.Config.DeleteHabit(state.editingHabits.single().id))
      addHabit("#habits/#habits/x")

      send(HabitsAction.Config.SaveConfigDialog)

      assertCommands(
        HabitsEffect.SaveConfig("#habits/config\n\n#habits/#habits/x | #habits/#habits/x | #4CAF50\n", openedMemo = null, saveId = 1),
      )
    }

  @Test
  fun `when namesake is not saved because of its empty label then new habit takes over the tag`() =
    assertSaved(listOf(existing("gym", " "), new("gym")), "gym | #habits/gym | #2196F3\n")

  @Test
  fun `when existing habits already share a tag then both keep it`() =
    assertSaved(
      listOf(existing("gym", "Gym"), existing("gym", "Зал")),
      "Gym | #habits/gym | #2196F3\nЗал | #habits/gym | #2196F3\n",
    )

  @Test
  fun `when new habit has a bar in its name then label keeps it and tag has an underscore`() =
    assertSaved(listOf(new("Gym | evening")), "Gym | evening | #habits/Gym_evening | #2196F3\n")

  @Test
  fun `when names have line breaks then each habit is one line`() =
    assertSaved(
      listOf(existing("gym", "Gym\nLegs"), new("Read\r\n\r\nbooks\n")),
      "Gym Legs | #habits/gym | #2196F3\nRead books | #habits/Read_books | #2196F3\n",
    )

  @Test
  fun `when an old habit without a name in its tag gets another color then it keeps that tag`() =
    habitsReducer.test(HabitsState()) {
      val old = HabitConfig("", "Reading", blue)
      send(HabitsAction.Config.OpenConfigDialog(listOf(old), todayConfigMemo = null))
      send(HabitsAction.Config.UpdateHabitColor(state.editingHabits.single().id, HabitColor(0xFFFF9800L)))

      send(HabitsAction.Config.SaveConfigDialog)

      assertCommands(HabitsEffect.SaveConfig("#habits/config\n\nReading | #habits/ | #FF9800\n", openedMemo = null, saveId = 1))
    }

  private fun HabitsTestScope.renameGymAndAddGym(existingMemo: Memo?) {
    send(HabitsAction.Config.OpenConfigDialog(listOf(gym), todayConfigMemo = null, existingMemo))
    send(HabitsAction.Config.UpdateHabitLabel(state.editingHabits.single().id, "Зал"))
    addHabit("gym")
  }

  private fun HabitsTestScope.renameGymAndDelete(vararg others: Pair<String, String>) {
    val otherHabits = others.map { (name, tag) -> HabitConfig(tag, name, blue) }
    send(HabitsAction.Config.OpenConfigDialog(listOf(gym) + otherHabits, todayConfigMemo = null))
    send(HabitsAction.Config.UpdateHabitLabel(state.editingHabits.first().id, "Зал"))
    state.editingHabits.drop(1).forEach { send(HabitsAction.Config.DeleteHabit(it.id)) }
  }

  private fun HabitsTestScope.addHabit(name: String) {
    send(HabitsAction.Config.AddHabit)
    send(HabitsAction.Config.UpdateHabitLabel(state.editingHabits.last().id, name))
  }

  private fun new(name: String) = EditableHabit(id = "new", tag = null, label = name, color = blue)

  private fun existing(
    tag: String,
    name: String,
  ) = EditableHabit(id = tag, tag = tag, label = name, color = blue)

  private fun assertSaved(
    habits: List<EditableHabit>,
    expectedLines: String,
  ) = habitsReducer.test(HabitsState(showConfigDialog = true, editingHabits = habits)) {
    send(HabitsAction.Config.SaveConfigDialog)

    assertCommands(HabitsEffect.SaveConfig("#habits/config\n\n$expectedLines", openedMemo = null, saveId = 1))
  }
}
