package space.be1ski.vibits.feature.habits.domain

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.model.ContributionDay
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HabitContentBuilderTest {
  // buildDailyContent tests

  @Test
  fun `when selections have done habits then includes them`() {
    val date = LocalDate(2024, 1, 15)
    val config =
      listOf(
        HabitConfig("#habits/exercise", "Exercise"),
        HabitConfig("#habits/reading", "Reading"),
      )
    val selections =
      mapOf(
        "#habits/exercise" to true,
        "#habits/reading" to false,
      )

    val result = buildDailyContent(date, config, selections)

    assertTrue(result.contains("#habits/daily 2024-01-15"))
    assertTrue(result.contains("#habits/exercise"))
    assertTrue(!result.contains("#habits/reading"))
  }

  @Test
  fun `when no habits selected then only has header`() {
    val date = LocalDate(2024, 1, 15)
    val config = listOf(HabitConfig("#habits/exercise", "Exercise"))
    val selections = mapOf("#habits/exercise" to false)

    val result = buildDailyContent(date, config, selections)

    assertEquals("#habits/daily 2024-01-15\n\n", result)
  }

  @Test
  fun `when all habits selected then includes all`() {
    val date = LocalDate(2024, 1, 15)
    val config =
      listOf(
        HabitConfig("#habits/exercise", "Exercise"),
        HabitConfig("#habits/reading", "Reading"),
      )
    val selections =
      mapOf(
        "#habits/exercise" to true,
        "#habits/reading" to true,
      )

    val result = buildDailyContent(date, config, selections)

    assertTrue(result.contains("#habits/exercise"))
    assertTrue(result.contains("#habits/reading"))
  }

  // setHabitMarks tests

  @Test
  fun `when bare header gets marks then tags follow a blank line in the order of marks`() {
    val result = setHabitMarks("#habits/daily 2026-12-30", mapOf("#habits/gym" to true, "#habits/water" to false, "#habits/art" to true))

    assertEquals("#habits/daily 2026-12-30\n\n#habits/gym\n#habits/art\n", result)
  }

  @Test
  fun `when marks already have the wanted state then content stays the same`() {
    val content = "#habits/daily 2026-12-30  \n\n\n- [x]   #habit/gym\n- [ ] #habits/read\nknee hurts"

    val result = setHabitMarks(content, mapOf("#habits/gym" to true, "#habits/read" to false, "#habits/water" to false))

    assertEquals(content, result)
  }

  @Test
  fun `when one habit is marked then marks of other habits survive`() {
    val content = "#habits/daily 2026-12-30\n\n#habits/dropped\n#habits/gym\n"

    val result = setHabitMarks(content, mapOf("#habits/read" to true))

    assertEquals("#habits/daily 2026-12-30\n\n#habits/dropped\n#habits/gym\n#habits/read\n", result)
  }

  @Test
  fun `when one habit is unmarked then marks of other habits survive`() {
    val content = "#habits/daily 2026-12-30\n\n#habits/dropped\n#habits/gym\n#habits/read\n"

    val result = setHabitMarks(content, mapOf("#habits/gym" to false))

    assertEquals("#habits/daily 2026-12-30\n\n#habits/dropped\n#habits/read\n", result)
  }

  @Test
  fun `when another habit is marked then legacy checkbox lines survive`() {
    val content = "#daily 2026-01-12\n\n- [x] #habit/gym\n- [ ] #habit/reading\n"

    val result = setHabitMarks(content, mapOf("#habits/water" to true))

    assertEquals("#daily 2026-01-12\n\n- [x] #habit/gym\n- [ ] #habit/reading\n#habits/water\n", result)
  }

  @Test
  fun `when legacy habit is unmarked then its checkbox line goes away`() {
    val content = "#daily 2026-01-12\n\n- [x] #habit/gym\n- [ ] #habit/reading\n"

    val result = setHabitMarks(content, mapOf("#habits/gym" to false))

    assertEquals("#daily 2026-01-12\n\n- [ ] #habit/reading\n", result)
  }

  @Test
  fun `when habit is written with both prefixes then unmarking removes every tag of it`() {
    val content = "#habits/daily 2026-12-30\n\n#habits/gym\n* #habit/gym\n- [ ] #habits/gym\n#habits/read\n"

    val result = setHabitMarks(content, mapOf("#habits/gym" to false))

    assertEquals("#habits/daily 2026-12-30\n\n#habits/read\n", result)
  }

  @Test
  fun `when tag has two prefixes then unmarking the inner habit keeps it`() {
    val content = "#habits/daily 2026-12-30\n\n#habits/gym\n#habits/#habit/gym\n"

    val result = setHabitMarks(content, mapOf("#habits/gym" to false))

    assertEquals("#habits/daily 2026-12-30\n\n#habits/#habit/gym\n", result)
  }

  @Test
  fun `when plain tags are next to a checkbox then marking keeps both`() {
    val content = "#habits/daily 2026-12-30\n\n#habits/gym\n- [x] #habits/read\n"

    val result = setHabitMarks(content, mapOf("#habits/water" to true))

    assertEquals("#habits/daily 2026-12-30\n\n#habits/gym\n- [x] #habits/read\n#habits/water\n", result)
  }

  @Test
  fun `when memo has free text then marking and unmarking keep it`() {
    val content = "#habits/daily 2026-12-30\n\nran 5k, knee hurts\n\n#habits/gym\n\n- \nbought shoes"

    val marked = setHabitMarks(content, mapOf("#habits/read" to true))
    val unmarked = setHabitMarks(marked, mapOf("#habits/gym" to false, "#habits/read" to false))

    assertEquals("#habits/daily 2026-12-30\n\nran 5k, knee hurts\n\n#habits/gym\n\n- \nbought shoes\n#habits/read\n", marked)
    assertEquals("#habits/daily 2026-12-30\n\nran 5k, knee hurts\n\n\n- \nbought shoes\n", unmarked)
  }

  @Test
  fun `when unmarked tag shares a line with text then only the tag goes away`() {
    val content = "#habits/daily 2026-12-30\n\n- [x] #habits/gym leg day\nran #habits/run in the park\n"

    val result = setHabitMarks(content, mapOf("#habits/gym" to false, "#habits/run" to false))

    assertEquals("#habits/daily 2026-12-30\n\n- [x] leg day\nran in the park\n", result)
  }

  @Test
  fun `when unmarked tag is a prefix of another tag then the longer tag survives`() {
    val content = "#habits/daily 2026-12-30\n\n#habits/reading\n#habits/read\n"

    val result = setHabitMarks(content, mapOf("#habits/read" to false))

    assertEquals("#habits/daily 2026-12-30\n\n#habits/reading\n", result)
  }

  @Test
  fun `when several tags are on one line then only the unmarked one goes away`() {
    val content = "#habits/daily 2026-12-30\n\n#habits/gym #habits/read #habits/water\n"

    val result = setHabitMarks(content, mapOf("#habits/read" to false))

    assertEquals("#habits/daily 2026-12-30\n\n#habits/gym #habits/water\n", result)
  }

  @Test
  fun `when tags are on the header line then unmarking keeps the header and other tags`() {
    val content = "#habits/daily 2026-12-30 #habits/gym #habits/read\n"

    val result = setHabitMarks(content, mapOf("#habits/gym" to false))

    assertEquals("#habits/daily 2026-12-30 #habits/read\n", result)
  }

  @Test
  fun `when habit is tagged daily then unmarking it keeps the header marker`() {
    val content = "#habits/daily 2026-12-30\n\n#habits/daily\n#habits/gym\n"

    val result = setHabitMarks(content, mapOf("#habits/daily" to false))

    assertEquals("#habits/daily 2026-12-30\n\n#habits/gym\n", result)
  }

  @Test
  fun `when unchecked habit is marked then its box is replaced by a plain tag`() {
    val content = "#habits/daily 2026-12-30\n\n- [ ] #habits/gym\n- [ ] #habits/read\n"

    val result = setHabitMarks(content, mapOf("#habits/gym" to true))

    assertEquals("#habits/daily 2026-12-30\n\n- [ ] #habits/read\n#habits/gym\n", result)
  }

  @Test
  fun `when content has CRLF line endings then edited content has LF`() {
    val content = "#habits/daily 2026-12-30\r\n\r\n#habits/gym\r\nknee hurts\r\n#habits/read\r\n"

    val result = setHabitMarks(content, mapOf("#habits/gym" to false, "#habits/water" to true))

    assertEquals("#habits/daily 2026-12-30\n\nknee hurts\n#habits/read\n#habits/water\n", result)
  }

  @Test
  fun `when CRLF content has no final line break then unmarking and marking keep tags apart`() {
    val content = "#habits/daily 2026-12-30\r\n\r\nknee hurts\r\n#habits/gym"

    val result = setHabitMarks(content, mapOf("#habits/gym" to false, "#habits/water" to true))

    assertEquals("#habits/daily 2026-12-30\n\nknee hurts\n#habits/water\n", result)
  }

  @Test
  fun `when CRLF content needs no change then it stays the same`() {
    val content = "#habits/daily 2026-12-30\r\n\r\n#habits/gym\r\n"

    assertEquals(content, setHabitMarks(content, mapOf("#habits/gym" to true)))
  }

  @Test
  fun `when markup follows the unmarked tag then it stays`() {
    val content = "#habits/daily 2026-12-30\n\n#habits/gym *\n#habits/gym -\n* #habits/gym\n- [x] #habits/gym\n"

    val result = setHabitMarks(content, mapOf("#habits/gym" to false))

    assertEquals("#habits/daily 2026-12-30\n\n*\n-\n", result)
  }

  @Test
  fun `when header text ends with blanks then marking keeps them`() {
    val result = setHabitMarks("#habits/daily 2026-12-30 evening  \n\n\n", mapOf("#habits/gym" to true))

    assertEquals("#habits/daily 2026-12-30 evening  \n\n#habits/gym\n", result)
  }

  @Test
  fun `when tag is also inside a link then unmarking keeps the link`() {
    val content = "#habits/daily 2026-12-30\n\nsee https://example.org/log#habits/gym for notes\n#habits/gym\n"

    val result = setHabitMarks(content, mapOf("#habits/gym" to false))

    assertEquals("#habits/daily 2026-12-30\n\nsee https://example.org/log#habits/gym for notes\n", result)
  }

  @Test
  fun `when tag follows a bracket without a space then unmarking keeps it`() {
    val content = "#habits/daily 2026-12-30\n\nsee https://[::1]#habits/gym for notes\n- [x]#habits/gym\n#habits/gym\n"

    val result = setHabitMarks(content, mapOf("#habits/gym" to false))

    assertEquals("#habits/daily 2026-12-30\n\nsee https://[::1]#habits/gym for notes\n- [x]#habits/gym\n", result)
  }

  @Test
  fun `when tag is only inside a link then marking adds a tag and keeps the link`() {
    val content = "#habits/daily 2026-12-30\n\nsee https://example.org/log#habits/gym for notes\n"

    val result = setHabitMarks(content, mapOf("#habits/gym" to true))

    assertEquals("#habits/daily 2026-12-30\n\nsee https://example.org/log#habits/gym for notes\n#habits/gym\n", result)
  }

  @Test
  fun `when unchecked box has a no-break space then marking replaces its line`() {
    val content = "#habits/daily 2026-12-30\n\n- [ ]\u00A0#habit/gym\n"

    val result = setHabitMarks(content, mapOf("#habits/gym" to true))

    assertEquals("#habits/daily 2026-12-30\n\n#habits/gym\n", result)
  }

  @Test
  fun `when tags are separated by a no-break space then unmarking one keeps the other`() {
    val content = "#habits/daily 2026-12-30\n\n#habit/gym\u00A0#habits/read\n"

    val result = setHabitMarks(content, mapOf("#habits/read" to false))

    assertEquals(setOf("#habits/gym"), extractDoneHabitTags(result))
  }

  @Test
  fun `when habit name has a no-break space then its mark is read back`() {
    val tag = normalizeHabitTag("morning\u00A0run")

    val result = setHabitMarks("#habits/daily 2026-12-30", mapOf(tag to true))

    assertEquals(setOf(tag), extractDoneHabitTags(result))
  }

  // hasOnlyDailyHeader tests

  @Test
  fun `when nothing follows the date then only the daily header is left`() {
    assertTrue(hasOnlyDailyHeader("#habits/daily 2026-12-30"))
    assertTrue(hasOnlyDailyHeader("\n#daily  2026-12-30 \r\n\r\n"))
  }

  @Test
  fun `when anything follows the date then more than the daily header is left`() {
    assertFalse(hasOnlyDailyHeader("#habits/daily 2026-12-30 evening"))
    assertFalse(hasOnlyDailyHeader("#habits/daily 2026-12-30\n\nknee hurts"))
    assertFalse(hasOnlyDailyHeader("#habits/daily 2026-12-30\n\n- [ ] #habits/gym\n"))
    assertFalse(hasOnlyDailyHeader("#daily"))
    assertFalse(hasOnlyDailyHeader(""))
  }

  // habitsFromMemo tests

  @Test
  fun `when memo has done and unchecked tags then each is a habit with a label from its tag`() {
    val habits = habitsFromMemo("#habits/daily 2026-12-30\n\n#habits/morning_run\n- [ ] #habit/gym\n#habits/morning_run\nknee hurts\n")

    assertEquals(
      listOf(
        HabitConfig("#habits/morning_run", "morning run", HabitColor(0xFF4CAF50L)),
        HabitConfig("#habits/gym", "gym", HabitColor(0xFF4CAF50L)),
      ),
      habits,
    )
  }

  // buildHabitsEditorSelections tests

  @Test
  fun `when day has habit statuses then builds selections from them`() {
    val day =
      ContributionDay(
        date = LocalDate(2024, 1, 15),
        count = 1,
        totalHabits = 2,
        completionRatio = 0.5f,
        habitStatuses =
          listOf(
            HabitStatus("#habits/exercise", "Exercise", done = true),
            HabitStatus("#habits/reading", "Reading", done = false),
          ),
        dailyMemos = emptyList(),
        inRange = true,
      )
    val config =
      listOf(
        HabitConfig("#habits/exercise", "Exercise"),
        HabitConfig("#habits/reading", "Reading"),
      )

    val result = buildHabitsEditorSelections(day, config)

    assertEquals(true, result["#habits/exercise"])
    assertEquals(false, result["#habits/reading"])
  }

  @Test
  fun `when config has habit not in day then defaults to false`() {
    val day =
      ContributionDay(
        date = LocalDate(2024, 1, 15),
        count = 0,
        totalHabits = 0,
        completionRatio = 0f,
        habitStatuses = emptyList(),
        dailyMemos = emptyList(),
        inRange = true,
      )
    val config = listOf(HabitConfig("#habits/new_habit", "New Habit"))

    val result = buildHabitsEditorSelections(day, config)

    assertEquals(false, result["#habits/new_habit"])
  }

  // buildHabitsConfigContentFromList tests

  @Test
  fun `when entries exist then builds config content with header`() {
    val entries =
      listOf(
        HabitConfig("#habits/exercise", "Exercise", HabitColor(0xFF4CAF50L)),
        HabitConfig("#habits/reading", "Reading", HabitColor(0xFF2196F3L)),
      )

    val result = buildHabitsConfigContentFromList(entries)

    assertTrue(result.startsWith("#habits/config\n\n"))
    assertTrue(result.contains("Exercise | #habits/exercise | #4CAF50"))
    assertTrue(result.contains("Reading | #habits/reading | #2196F3"))
  }

  @Test
  fun `when entries empty then returns only header`() {
    val result = buildHabitsConfigContentFromList(emptyList())

    assertEquals("#habits/config\n\n", result)
  }

  @Test
  fun `when labels have bars and tags then built config is read back equal`() {
    val entries =
      listOf(
        HabitConfig("#habits/gym", "Gym | evening", HabitColor(0xFF4CAF50L)),
        HabitConfig("#habits/legs", "Gym |  legs || evening", HabitColor(0xFF2196F3L)),
        HabitConfig("#habits/end", "Gym |", HabitColor(0xFFFF9800L)),
        HabitConfig("#habits/start", "| Gym", HabitColor(0xFF9C27B0L)),
        HabitConfig("#habits/tight", "Gym|evening", HabitColor(0xFF00BCD4L)),
        HabitConfig("#habits/x", "see #habits/read | x", HabitColor(0xFFE91E63L)),
        HabitConfig("#habits/read_more", "#habits/read", HabitColor(0xFF607D8BL)),
        HabitConfig("#habits/singular", "Read | #habit/read", HabitColor(0xFFF44336L)),
      )

    assertEquals(entries, parseConfigFromContent(buildHabitsConfigContentFromList(entries)))
  }

  // extractDateFromTrackingContent tests

  @Test
  fun `when habits daily header has a date then card date is read`() {
    assertEquals(LocalDate(2026, 11, 29), extractDateFromTrackingContent("#habits/daily 2026-11-29\n\n#habits/gym"))
  }

  @Test
  fun `when habits daily header is upper case then card date is read`() {
    assertEquals(LocalDate(2026, 11, 29), extractDateFromTrackingContent("#HABITS/DAILY 2026-11-29\n\n#habits/gym"))
  }

  @Test
  fun `when legacy daily header has checkbox habits then card date is null`() {
    val content = "#daily 2026-01-12\n\n- [x] #habit/gym\n- [ ] #habit/reading"

    assertEquals(null, extractDateFromTrackingContent(content))
  }

  @Test
  fun `when date is glued to habits daily marker then card date is null`() {
    assertEquals(null, extractDateFromTrackingContent("#habits/daily2026-11-28\n#daily 2026-11-29"))
  }
}
