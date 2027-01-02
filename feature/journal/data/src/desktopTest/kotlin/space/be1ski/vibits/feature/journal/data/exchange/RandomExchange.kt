package space.be1ski.vibits.feature.journal.data.exchange

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DailyCommand
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.ElapsedCommand
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.feature.journal.domain.Held
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.held
import java.util.UUID
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

private const val ACTIONS = 300
private const val DAYS = 5

/** More than the storage takes for one text. */
private const val TOO_LONG = 9_000
private val habitIds = listOf("water", "reading", "walking", "music")

internal fun newId(): String = UUID.randomUUID().toString()

/** [devices] and the [agent] act at random, one action at a time. The [dice] decide everything but the ids. */
internal class RandomExchange(
  private val dice: Random,
  private val agent: Agent,
  private val devices: List<Device>,
  private val clock: TestClock,
) {
  /** What each device has taken and nobody has taken back, in the order of its queue. */
  private val given = devices.associateWith { mutableListOf<Command>() }

  /** What the agent has read, maybe a while ago. */
  private var seen = emptyJournal
  private var texts = 0
  private var where = "the start"

  suspend fun run() {
    try {
      devices.forEach { it.synchronize() }
      repeat(ACTIONS) {
        where = "action $it"
        clock.time += 1.hours
        if (dice.nextInt(10) < 3) agentActs() else acts(devices.random(dice))
      }
      where = "the end"
      settle()
    } catch (failure: AssertionError) {
      throw AssertionError("$where: ${failure.message}", failure)
    }
  }

  private suspend fun agentActs() {
    if (dice.nextBoolean()) seen = agent.reads()
    agent.tries(command(seen))
  }

  private suspend fun acts(device: Device) {
    when (dice.nextInt(10)) {
      in 0..5 -> give(device, command(device.view.journal))
      6 -> device.isConnected = !device.isConnected
      else -> device.held().randomOrNull(dice)?.let { answer(device, it) }
    }
    synchronize(device)
  }

  /** Then each change is done or in the queue, as it was given, and those about one thing in their order. */
  private suspend fun synchronize(device: Device) {
    device.synchronize()
    val commands = given.getValue(device)
    val found = device.done + device.view.unsent.map { it.command }
    for (thing in (commands + found).flatMap { it.things() }.distinct()) {
      assertEquals(commands.about(thing), found.about(thing), "what is done and waits is not what was given")
    }
  }

  private suspend fun give(
    device: Device,
    command: Command,
  ) {
    val news = if (command is SetMarks) command.newTo(device.view.journal) else command
    device.send(command)
    if (news != null) given.getValue(device) += news
  }

  /** Now and then it is left as it is. */
  private suspend fun answer(
    device: Device,
    entry: Unsent,
  ) {
    val held = entry.held()
    val kept = kept(entry.command, held)
    val choice = dice.nextInt(3)
    when {
      choice == 0 -> discard(device, entry)
      choice == 1 && kept != null -> {
        assertTrue(device.journal.replace(entry.command.id, kept), "${entry.command} was not replaced")
        given.getValue(device).replaceAll { if (it.id == entry.command.id) kept else it }
      }
      choice == 2 && held is Held.Refused -> device.journal.sendAgain(entry.command.id)
    }
  }

  private suspend fun discard(
    device: Device,
    entry: Unsent,
  ) {
    device.journal.discard(entry.command.id)
    given.getValue(device).removeAll { it.id == entry.command.id }
  }

  /** What takes the place of a held command when the person keeps their own. Null where the app offers nothing of the kind. */
  private fun kept(
    command: Command,
    held: Held?,
  ): Command? {
    val now = (held as? Held.ThoughtChanged)?.now
    val isOfText = held is Held.Refused && (held.error is ApiError.TooLong || held.error is ApiError.ReservedText)
    return when {
      now != null && command is PutThought -> command.copy(id = newId(), base = now)
      now != null && command is DeleteThought -> command.copy(id = newId(), base = now)
      isOfText && command is PutThought -> command.copy(id = newId(), text = text())
      else -> null
    }
  }

  /** Each device gives up what is held, one after the other, until its queue is empty. Then it reads what the other one has sent. */
  private suspend fun settle() {
    for (device in devices) {
      device.isConnected = true
      synchronize(device)
      while (device.view.unsent.isNotEmpty()) {
        discard(device, assertNotNull(device.held().firstOrNull(), "nothing holds back ${device.view.unsent}"))
        synchronize(device)
      }
    }
    devices.forEach { synchronize(it) }

    val reads = agent.reads()
    devices.forEach { assertEquals(reads, it.view.journal, "a device shows something else than the server") }
  }

  /** Made on [seen], as the screens make it. */
  private fun command(seen: Journal): Command {
    val list = seen.lists.randomOrNull(dice)
    val thought = seen.thoughts.randomOrNull(dice)
    val kind = dice.nextInt(12)
    return when {
      kind == 0 -> save(seen.lists.lastOrNull())
      kind == 1 && list != null -> DeleteHabitList(newId(), list.id, list.habits)
      kind == 2 && thought != null -> DeleteThought(newId(), thought.id, thought.text)
      kind in 3..4 && thought != null -> PutThought(newId(), thought.id, text(), thought.writtenAt, base = thought.text)
      kind == 5 -> PutThought(newId(), newId(), text(), Moment(clock.now()), base = null)
      else -> SetMarks(newId(), today().minus(dice.nextInt(DAYS), DateTimeUnit.DAY), marks(seen.lists))
    }
  }

  /** The list of today is edited, and without one a new list begins. */
  private fun save(newest: HabitList?): PutHabitList {
    val habits = habitIds.shuffled(dice).take(dice.nextInt(habitIds.size + 1)).map { Habit(it, "$it ${dice.nextInt(2)}", "#4CAF50") }
    val ofToday = newest?.takeIf { it.since.instant.date() == today() }
    return if (ofToday != null) {
      PutHabitList(newId(), ofToday.id, since = null, habits, ofToday.habits)
    } else {
      PutHabitList(newId(), newId(), Moment(clock.now()), habits, newest?.habits)
    }
  }

  /** Of the habits that [lists] show, and of any as long as they show none. */
  private fun marks(lists: List<HabitList>): List<Mark> {
    val shown =
      lists
        .flatMap { it.habits }
        .map { it.id }
        .distinct()
        .ifEmpty { habitIds }
    return shown.shuffled(dice).take(dice.nextInt(1, habitIds.size)).map { Mark(it, dice.nextBoolean()) }
  }

  private fun today() = clock.now().date()

  private fun text(): String {
    val text = "Text ${++texts}"
    return when (dice.nextInt(10)) {
      0 -> text + "x".repeat(TOO_LONG)
      1 -> "#habits/daily ${today()}\n$text"
      else -> text
    }
  }
}

/** Two commands about one of them keep their order. */
private fun Command.things(): List<Any> =
  when (this) {
    is SetMarks -> marks.map { date to it.habit }
    is DailyCommand -> listOf("lists")
    is PutThought -> listOf(thought)
    is DeleteThought -> listOf(thought)
    is ElapsedCommand -> emptyList()
  }

private fun List<Command>.about(thing: Any) = filter { thing in it.things() }

private fun Instant.date() = toLocalDateTime(TimeZone.UTC).date

/** Without the marks that [journal] shows already, null when none is left. */
private fun SetMarks.newTo(journal: Journal): SetMarks? {
  val shown =
    journal.days
      .find { it.date == date }
      ?.marks
      .orEmpty()
  return copy(marks = marks.filter { it.done != (Mark(it.habit, done = true) in shown) }).takeIf { it.marks.isNotEmpty() }
}
