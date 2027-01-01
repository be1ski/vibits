package space.be1ski.vibits.contract

import kotlinx.serialization.json.Json

fun Json.encodeAnswer(answer: CommandAnswer): String =
  when (answer) {
    is DayAnswer -> encodeToString(answer)
    is HabitListAnswer -> encodeToString(answer)
    is ThoughtAnswer -> encodeToString(answer)
    is ElapsedHabitAnswer -> encodeToString(answer)
    is EventAnswer -> encodeToString(answer)
    is DeletedAnswer -> encodeToString(answer)
  }

/** Reads the answer to [command]; its shape depends on the type of the command alone. */
fun Json.decodeAnswer(
  command: Command,
  text: String,
): CommandAnswer =
  when (command) {
    is SetMarks -> decodeFromString<DayAnswer>(text)
    is PutHabitList -> decodeFromString<HabitListAnswer>(text)
    is PutThought -> decodeFromString<ThoughtAnswer>(text)
    is PutElapsedHabit -> decodeFromString<ElapsedHabitAnswer>(text)
    is PutEvent -> decodeFromString<EventAnswer>(text)
    is DeleteHabitList, is DeleteThought, is DeleteEvent -> decodeFromString<DeletedAnswer>(text)
  }

fun Json.encodeAnswer(answer: ReadAnswer): String =
  when (answer) {
    is Meta -> encodeToString(answer)
    is DailyHabits -> encodeToString(answer)
    is DailySummary -> encodeToString(answer)
    is ElapsedHabits -> encodeToString(answer)
    is Thoughts -> encodeToString(answer)
  }
