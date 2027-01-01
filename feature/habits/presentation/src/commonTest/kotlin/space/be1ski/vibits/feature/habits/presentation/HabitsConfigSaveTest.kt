package space.be1ski.vibits.feature.habits.presentation

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.feature.habits.domain.dateIn
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.effect.HabitsEffect
import space.be1ski.vibits.feature.habits.presentation.reducer.habitsReducer
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.day
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Clock
import kotlin.time.Instant

/** What the buttons of the habit settings send. */
class HabitsConfigSaveTest {
  private val now = moment("2027-01-05T08:00:00Z")
  private val gym = Habit("gym", "Gym", "#2196F3")
  private val renamedGym = gym.copy(label = "Weights")
  private val older = HabitList("older", moment("2026-12-20T08:00:00Z"), listOf(gym, Habit("read", "Read", "#2196F3")))
  private val recent = HabitList("recent", moment("2026-12-28T08:00:00Z"), listOf(gym))
  private val ofToday = recent.copy(id = "today", since = now)
  private val ofTomorrow = recent.copy(id = "tomorrow", since = moment("2027-01-06T08:00:00Z"))

  // region Save

  @Test
  fun `when the newest list is from an earlier day then Save makes a new one on it`() =
    assertSent(newList(listOf(renamedGym), base = recent.habits), lists = listOf(older, recent)) { renameAndSave() }

  @Test
  fun `when the newest list is from today or later then Save edits it`() =
    listOf(ofToday, ofTomorrow).forEach { newest ->
      assertSent(editOf(newest, listOf(renamedGym)), lists = listOf(older, newest)) { renameAndSave() }
    }

  @Test
  fun `when there is no list then Save makes the first one on nothing`() =
    assertSent(newList(listOf(Habit("Water", "Water", "#4CAF50")), base = null, firstId = 2), lists = emptyList()) {
      addHabit("Water") // its row takes the first id
      send(HabitsAction.Config.SaveConfigDialog)
    }

  // endregion

  // region A list opened from the feed

  @Test
  fun `when a list of the past is edited then its own habits are the base`() =
    assertSent(editOf(older, listOf(renamedGym, older.habits[1])), lists = listOf(older, recent), opened = older) {
      renameAndSave()
      send(HabitsAction.ConfigWarning.ConfirmEditExistingConfig)
    }

  @Test
  fun `when a list of the past becomes valid again then a new one is made on the newest`() =
    assertSent(newList(older.habits, base = recent.habits), lists = listOf(older, recent), opened = older) {
      send(HabitsAction.Config.SaveConfigDialog)
      assertState { showEditConfigWarning && replacedListDate == null }
      send(HabitsAction.ConfigWarning.CreateNewConfigInstead)
    }

  @Test
  fun `when a new list would share its day with the newest or lie behind it then the question names that day and the newest changes`() =
    listOf(ofToday, ofTomorrow).forEach { newest ->
      assertSent(editOf(newest, older.habits), lists = listOf(older, newest), opened = older) {
        send(HabitsAction.Config.SaveConfigDialog)
        assertState { showEditConfigWarning && replacedListDate == dateHere(newest) }
        send(HabitsAction.ConfigWarning.CreateNewConfigInstead)
        assertState { !showEditConfigWarning && replacedListDate == null }
      }
    }

  @Test
  fun `when the clock goes back under the question then it names the day first and the newest list changes only after that`() {
    var time = "2027-01-05T08:00:00Z"
    val clock =
      object : Clock {
        override fun now(): Instant = Instant.parse(time)
      }
    habitsReducer(newId = { "id 1" }, clock).test(HabitsState()) {
      send(HabitsAction.Config.OpenConfigDialog(journal(lists = listOf(older, recent)), "offline", older))
      send(HabitsAction.Config.SaveConfigDialog)
      assertState { replacedListDate == null }

      time = "2026-12-28T09:00:00Z"
      send(HabitsAction.ConfigWarning.CreateNewConfigInstead)
      assertState { showEditConfigWarning && !isSaving && replacedListDate == dateHere(recent) }
      assertNoCommands()

      send(HabitsAction.ConfigWarning.CreateNewConfigInstead)
      assertCommands(HabitsEffect.Send(editOf(recent, older.habits), "offline", saveId = 1))
    }
  }

  @Test
  fun `when the day of the newest list got another date under the question then it names that first`() =
    habitsReducer(newId = { "id 1" }, clockAt("2027-01-05T08:00:00Z"))
      .test(
        HabitsState(showConfigDialog = true, showEditConfigWarning = true, newestList = ofToday, replacedListDate = LocalDate(2027, 1, 1)),
      ) {
        send(HabitsAction.ConfigWarning.CreateNewConfigInstead)

        assertState { showEditConfigWarning && !isSaving && replacedListDate == dateHere(ofToday) }
        assertNoCommands()
      }

  @Test
  fun `when the newest list itself is opened from the feed and is from today then a new config changes it`() =
    assertSent(editOf(ofToday, listOf(renamedGym)), lists = listOf(older, ofToday), opened = ofToday) {
      renameAndSave()
      send(HabitsAction.ConfigWarning.CreateNewConfigInstead)
    }

  @Test
  fun `when a list is deleted then its habits at the opening are the base`() =
    assertSent(DeleteHabitList("id 1", older.id, older.habits), lists = listOf(older, recent), opened = older) {
      send(HabitsAction.Config.UpdateHabitLabel("habit_0", "Weights"))
      send(HabitsAction.ConfigDelete.RequestDeleteConfig)
      send(HabitsAction.ConfigDelete.ConfirmDeleteConfig)
    }

  // endregion

  // region Ids of new habits

  @Test
  fun `when a habit is renamed then it keeps its id and its old name gives a numbered one`() =
    assertEquals(
      listOf("gym" to "Зал", "gym_2" to "gym"),
      saved(journal(lists = listOf(recent))) {
        send(HabitsAction.Config.UpdateHabitLabel("habit_0", "Зал"))
        addHabit("gym")
      },
    )

  @Test
  fun `when new habits have one name then each gets its own id`() =
    assertEquals(
      listOf("gym" to "gym", "gym_2" to "gym", "gym_3" to "gym"),
      saved(emptyJournal) { repeat(3) { addHabit("gym") } },
    )

  @Test
  fun `when a habit is removed and added again in one dialog then it does not get the marks of the former one`() =
    assertEquals(
      listOf("gym_2" to "gym"),
      saved(journal(lists = listOf(recent))) {
        send(HabitsAction.Config.DeleteHabit("habit_0"))
        addHabit("gym")
      },
    )

  @Test
  fun `when only a former list or an old day has the id then a new habit gets another one`() =
    listOf(
      journal(lists = listOf(older, recent)),
      journal(lists = listOf(recent), days = listOf(day("2026-12-01", "read"))),
    ).forEach { journal -> assertEquals(listOf("gym" to "Gym", "read_2" to "read"), saved(journal) { addHabit("read") }) }

  @Test
  fun `when the opened list is not in the journal then its ids are taken too`() =
    assertEquals(
      listOf("gym_2" to "gym"),
      saved(emptyJournal, opened = recent) {
        send(HabitsAction.Config.DeleteHabit("habit_0"))
        addHabit("gym")
      },
    )

  @Test
  fun `when an old habit has an id that no new one can have then it keeps it`() {
    val old = listOf(Habit("", "Reading", "#2196F3"), Habit("#habits/x|y", "Old", "#2196F3"))

    val saved =
      saved(journal(lists = listOf(recent.copy(habits = old)))) {
        send(HabitsAction.Config.UpdateHabitColor("habit_0", HabitColor(0xFFFF9800L)))
      }

    assertEquals(listOf("" to "Reading", "#habits/x|y" to "Old"), saved)
  }

  // endregion

  // region Labels

  @Test
  fun `when names have line breaks then each label is one line and a row without a name is left out`() =
    assertEquals(
      listOf("gym" to "Gym Legs", "Read_books" to "Read books"),
      saved(journal(lists = listOf(recent))) {
        send(HabitsAction.Config.UpdateHabitLabel("habit_0", "Gym\nLegs"))
        addHabit("Read\r\n\r\nbooks\n")
        addHabit(" \u0085 ")
      },
    )

  @Test
  fun `when a name has a bar then the label keeps it and the id has an underscore`() =
    assertEquals(listOf("Gym_evening" to "Gym | evening"), saved(emptyJournal) { addHabit("Gym | evening") })

  // endregion

  private fun dateHere(list: HabitList): LocalDate = list.since.dateIn(TimeZoneContext.System.currentTimeZone())

  private fun newList(
    habits: List<Habit>,
    base: List<Habit>?,
    firstId: Int = 1,
  ) = PutHabitList(id = "id $firstId", list = "id ${firstId + 1}", since = now, habits = habits, base = base)

  private fun editOf(
    list: HabitList,
    habits: List<Habit>,
  ) = PutHabitList(id = "id 1", list = list.id, since = null, habits = habits, base = list.habits)

  private fun HabitsTestScope.renameAndSave() {
    send(HabitsAction.Config.UpdateHabitLabel("habit_0", "Weights"))
    send(HabitsAction.Config.SaveConfigDialog)
  }

  private fun HabitsTestScope.addHabit(name: String) {
    send(HabitsAction.Config.AddHabit)
    send(HabitsAction.Config.UpdateHabitLabel(state.editingHabits.last().rowId, name))
  }

  private fun assertSent(
    command: Command,
    lists: List<HabitList>,
    opened: HabitList? = null,
    block: HabitsTestScope.() -> Unit,
  ) = assertEquals(listOf(command), sent(journal(lists = lists), opened, block))

  /** The ids and the labels that Save sends after [block]. */
  private fun saved(
    journal: Journal,
    opened: HabitList? = null,
    block: HabitsTestScope.() -> Unit,
  ): List<Pair<String, String>> {
    val commands =
      sent(journal, opened) {
        block()
        send(HabitsAction.Config.SaveConfigDialog)
        if (opened != null) send(HabitsAction.ConfigWarning.ConfirmEditExistingConfig)
      }
    return assertIs<PutHabitList>(commands.single()).habits.map { it.id to it.label }
  }

  /** What the dialog over [journal] sends. */
  private fun sent(
    journal: Journal,
    opened: HabitList?,
    block: HabitsTestScope.() -> Unit,
  ): List<Command> {
    var ids = 0
    val sent = mutableListOf<Command>()
    habitsReducer(newId = { "id ${++ids}" }, clockAt("2027-01-05T08:00:00Z")).test(HabitsState()) {
      send(HabitsAction.Config.OpenConfigDialog(journal, "offline", opened))
      block()
      sent += allEmittedCommands.map { assertIs<HabitsEffect.Send>(it).command }
    }
    return sent
  }
}
