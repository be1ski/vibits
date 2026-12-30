package space.be1ski.vibits.feature.habits.domain

import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HabitParserTest {
  // parseHabitConfigLine tests

  @Test
  fun `when line has label and tag then parses both`() {
    val result = parseHabitConfigLine("Exercise | #habits/exercise")
    assertEquals("Exercise", result?.label)
    assertEquals("#habits/exercise", result?.tag)
  }

  @Test
  fun `when line has only tag then derives label`() {
    val result = parseHabitConfigLine("#habits/morning_workout")
    assertEquals("morning workout", result?.label)
    assertEquals("#habits/morning_workout", result?.tag)
  }

  @Test
  fun `when line has only label then derives tag`() {
    val result = parseHabitConfigLine("Morning Run")
    assertEquals("Morning Run", result?.label)
    assertEquals("#habits/Morning_Run", result?.tag)
  }

  @Test
  fun `when line is blank then returns null`() {
    assertNull(parseHabitConfigLine(""))
    assertNull(parseHabitConfigLine("   "))
  }

  @Test
  fun `when line has extra whitespace then trims`() {
    val result = parseHabitConfigLine("  Exercise  |  #habits/exercise  ")
    assertEquals("Exercise", result?.label)
  }

  @Test
  fun `when line has label tag and color then parses all three`() {
    val result = parseHabitConfigLine("Exercise | #habits/exercise | #4CAF50")
    assertEquals("Exercise", result?.label)
    assertEquals("#habits/exercise", result?.tag)
    assertEquals(HabitColor(0xFF4CAF50L), result?.color)
  }

  @Test
  fun `when line has label tag and color with spaces then parses correctly`() {
    val result = parseHabitConfigLine("  Morning Run  |  #habits/morning_run  |  #FF5733  ")
    assertEquals("Morning Run", result?.label)
    assertEquals("#habits/morning_run", result?.tag)
    assertEquals(HabitColor(0xFFFF5733L), result?.color)
  }

  @Test
  fun `when line has label tag and invalid color then uses default color`() {
    val result = parseHabitConfigLine("Exercise | #habits/exercise | invalid")
    assertEquals("Exercise", result?.label)
    assertEquals("#habits/exercise", result?.tag)
    assertEquals(DefaultHabitColor, result?.color)
  }

  @Test
  fun `when line has tag and color without label then label comes from the tag`() =
    assertLine("#habits/exercise | #2196F3", HabitConfig("#habits/exercise", "exercise", HabitColor(0xFF2196F3L)))

  @Test
  fun `when field before the tag is empty then label comes from the tag`() =
    assertLine("| #habits/morning_run | #2196F3", HabitConfig("#habits/morning_run", "morning run", HabitColor(0xFF2196F3L)))

  @Test
  fun `when label has a bar then label keeps it and tag and color are read`() =
    assertLine("Gym | evening | #habits/gym | #2196F3", HabitConfig("#habits/gym", "Gym | evening", HabitColor(0xFF2196F3L)))

  @Test
  fun `when label has a bar and line has no color then default color is used`() =
    assertLine("Gym | evening | #habits/gym", HabitConfig("#habits/gym", "Gym | evening", DefaultHabitColor))

  @Test
  fun `when label has a bar and color is invalid then default color is used`() =
    assertLine("Gym | evening | #habits/gym | green", HabitConfig("#habits/gym", "Gym | evening", DefaultHabitColor))

  @Test
  fun `when label has several bars then label keeps them as typed`() =
    assertLine(
      "Gym |  legs || evening | #habits/gym | #2196F3",
      HabitConfig("#habits/gym", "Gym |  legs || evening", HabitColor(0xFF2196F3L)),
    )

  @Test
  fun `when label ends with a bar then label keeps it`() =
    assertLine("Gym | | #habits/gym | #2196F3", HabitConfig("#habits/gym", "Gym |", HabitColor(0xFF2196F3L)))

  @Test
  fun `when label has a bar without spaces then label keeps it as typed`() =
    assertLine("Gym|evening | #habits/gym | #2196F3", HabitConfig("#habits/gym", "Gym|evening", HabitColor(0xFF2196F3L)))

  @Test
  fun `when label holds a tag and a bar then the last tag is the tag`() =
    assertLine(
      "see #habits/read | x | #habits/gym | #2196F3",
      HabitConfig("#habits/gym", "see #habits/read | x", HabitColor(0xFF2196F3L)),
    )

  @Test
  fun `when label is a tag then the last tag is the tag`() =
    assertLine("#habits/read | #habits/gym | #2196F3", HabitConfig("#habits/gym", "#habits/read", HabitColor(0xFF2196F3L)))

  @Test
  fun `when tag after a label with a bar has the habit prefix then it is normalized`() =
    assertLine("Gym | evening | #habit/gym | #2196F3", HabitConfig("#habits/gym", "Gym | evening", HabitColor(0xFF2196F3L)))

  @Test
  fun `when old app wrote a bar into the tag then line keeps its old reading`() =
    assertLine("Gym | evening | #habits/Gym_|_evening | #2196F3", HabitConfig("#habits/evening", "Gym", DefaultHabitColor))

  @Test
  fun `when only empty fields follow a tag then label comes from the tag`() =
    assertLine("#habits/exercise | |", HabitConfig("#habits/exercise", "exercise", DefaultHabitColor))

  @Test
  fun `when line has no tag field then its first fields are label tag and color`() =
    assertLine("Gym | gym | #2196F3", HabitConfig("#habits/gym", "Gym", HabitColor(0xFF2196F3L)))

  @Test
  fun `when old app wrote a tag from a name with a bar at its end then line keeps its old reading`() =
    assertLine("Gym | | #habits/Gym_| | #2196F3", HabitConfig("#habits/Gym_|_|_#2196F3", "Gym", DefaultHabitColor))

  @Test
  fun `when old app wrote a tag from a name with a bar at its start then line keeps its old reading`() =
    assertLine("| Gym | #habits/|_Gym | #2196F3", HabitConfig("#habits/|_Gym_|_#2196F3", "Gym", DefaultHabitColor))

  @Test
  fun `when tag of a line has a second habits prefix then it stays`() =
    assertLine("x | #habits/#habits/x | #2196F3", HabitConfig("#habits/#habits/x", "x", HabitColor(0xFF2196F3L)))

  @Test
  fun `when tag of a line has a habit prefix after the habits one then both are read as one`() =
    assertLine("x | #habits/#habit/x | #2196F3", HabitConfig("#habits/x", "x", HabitColor(0xFF2196F3L)))

  private fun assertLine(
    line: String,
    expected: HabitConfig,
  ) = assertEquals(expected, parseHabitConfigLine(line))

  // normalizeHabitTag tests

  @Test
  fun `when tag has habits prefix then keeps it`() {
    assertEquals("#habits/exercise", normalizeHabitTag("#habits/exercise"))
  }

  @Test
  fun `when tag has habit prefix then normalizes to habits`() {
    assertEquals("#habits/exercise", normalizeHabitTag("#habit/exercise"))
  }

  @Test
  fun `when tag has no prefix then adds habits prefix`() {
    assertEquals("#habits/exercise", normalizeHabitTag("exercise"))
  }

  @Test
  fun `when tag has spaces then replaces with underscores`() {
    assertEquals("#habits/morning_run", normalizeHabitTag("morning run"))
  }

  @Test
  fun `when tag has multiple spaces then collapses to single underscore`() {
    assertEquals("#habits/morning_run", normalizeHabitTag("morning   run"))
  }

  @Test
  fun `when tag has a no-break space then replaces it with underscore`() {
    assertEquals("#habits/morning_run", normalizeHabitTag("morning\u00A0run"))
  }

  @Test
  fun `when tag has a bar with spaces around then all become one underscore`() {
    assertEquals("#habits/Gym_evening", normalizeHabitTag("Gym | evening"))
  }

  @Test
  fun `when tag has a bar without spaces then replaces it with underscore`() {
    assertEquals("#habits/Gym_evening", normalizeHabitTag("Gym|evening"))
  }

  @Test
  fun `when tag has cyrillic characters then preserves them`() {
    assertEquals("#habits/фывфывфывфыв", normalizeHabitTag("фывфывфывфыв"))
  }

  @Test
  fun `when name starts with several prefixes then only those that reading would remove go away`() {
    assertEquals("#habits/gym", normalizeHabitTag("#habit/#habit/gym"))
    assertEquals("#habits/#habits/gym", normalizeHabitTag("#habits/#habits/gym"))
    assertEquals("#habits/#habits/#habit/gym", normalizeHabitTag("#habit/#habits/#habit/gym"))
    assertEquals("#habits/#habits/", normalizeHabitTag("#habits/#habits/"))
  }

  @Test
  fun `when tag made from a name is written to a line then the same tag is read back`() {
    listOf(
      "#habit/#habit/gym",
      "#habits/#habits/gym",
      "#habit/#habits/#habit/gym",
      "#habits/gym",
      "Gym | evening",
      "Gym |",
      "| Gym",
      "morning\u00A0run",
    ).forEach { name ->
      val tag = normalizeHabitTag(name)

      assertEquals(tag, parseHabitConfigLine("$name | $tag | #2196F3")?.tag, name)
    }
  }

  // singleLineLabel tests

  @Test
  fun `when name has line breaks then its lines are joined with one space`() {
    assertEquals("Gym Legs Arms", singleLineLabel(" Gym \r\n\r\n Legs\nArms\n"))
  }

  @Test
  fun `when name is one line then it is only trimmed`() {
    assertEquals("Gym |  evening", singleLineLabel(" Gym |  evening "))
  }

  // labelFromTag tests

  @Test
  fun `when tag has habits prefix then removes it`() {
    assertEquals("exercise", labelFromTag("#habits/exercise"))
  }

  @Test
  fun `when tag has underscores then replaces with spaces`() {
    assertEquals("morning run", labelFromTag("#habits/morning_run"))
  }

  // extractCompletedHabits tests

  @Test
  fun `when content has checked checkboxes then extracts habits`() {
    val content =
      """
      - [x] Did #habits/exercise
      - [ ] #habits/reading
      - [X] Completed #habits/meditation
      """.trimIndent()
    val habits = setOf("#habits/exercise", "#habits/reading", "#habits/meditation")

    val result = extractCompletedHabits(content, habits)

    assertEquals(setOf("#habits/exercise", "#habits/meditation"), result)
  }

  @Test
  fun `when content has no checkboxes then extracts tags directly`() {
    val content =
      """
      #habits/daily 2024-01-15

      #habits/exercise
      #habits/meditation
      """.trimIndent()
    val habits = setOf("#habits/exercise", "#habits/meditation", "#habits/reading")

    val result = extractCompletedHabits(content, habits)

    assertEquals(setOf("#habits/exercise", "#habits/meditation"), result)
  }

  @Test
  fun `when checkboxes are mixed with plain tags then checked and plain habits are done`() {
    val content =
      """
      #habits/daily 2026-12-30

      - [x] #habits/exercise
      - [ ] #habits/meditation
      #habits/reading
      """.trimIndent()
    val habits = setOf("#habits/exercise", "#habits/meditation", "#habits/reading")

    val result = extractCompletedHabits(content, habits)

    assertEquals(setOf("#habits/exercise", "#habits/reading"), result)
  }

  @Test
  fun `when tag has singular habit prefix then counts it as the habits tag`() {
    val content = "#habits/daily 2026-12-30\n\n#habit/gym\n- [x] #habit/read\n- [ ] #habit/water\n"

    val result = extractCompletedHabits(content, setOf("#habits/gym", "#habits/read", "#habits/water"))

    assertEquals(setOf("#habits/gym", "#habits/read"), result)
  }

  @Test
  fun `when tag has two prefixes then only the leading one is replaced`() {
    val content = "#habits/daily 2026-12-30\n\n#habits/gym\n#habits/#habit/gym\n#habit/#habits/read\n#habit/water\n"

    val result = extractDoneHabitTags(content)

    assertEquals(setOf("#habits/gym", "#habits/#habit/gym", "#habits/#habits/read", "#habits/water"), result)
  }

  @Test
  fun `when checkboxes have CRLF line endings then unchecked habit is not done`() {
    val content = "#habits/daily 2026-12-30\r\n\r\n- [x] #habits/gym\r\n- [ ] #habits/read\r\n#habits/water\r\n"

    val result = extractCompletedHabits(content, setOf("#habits/gym", "#habits/read", "#habits/water"))

    assertEquals(setOf("#habits/gym", "#habits/water"), result)
  }

  @Test
  fun `when tag is inside a link or a word then it is text`() {
    val content = "#habits/daily 2026-12-30\n\nsee https://example.org/log#habits/gym for notes\nfoo#habit/read\n#habits/water\n"

    val result = extractCompletedHabits(content, setOf("#habits/gym", "#habits/read", "#habits/water"))

    assertEquals(setOf("#habits/water"), result)
  }

  @Test
  fun `when tag follows a bracket without a space then it is text`() {
    val content = "#habits/daily 2026-12-30\n\n- [x]#habits/gym\n[ ]#habit/read\nsee https://[::1]#habits/water for notes\n#habits/art\n"

    val result = extractCompletedHabits(content, setOf("#habits/gym", "#habits/read", "#habits/water", "#habits/art"))

    assertEquals(setOf("#habits/art"), result)
  }

  @Test
  fun `when no-break space follows a box then the box decides`() {
    val content = "#habits/daily 2026-12-30\n\n- [ ]\u00A0#habit/gym\n- [x]\u00A0#habits/water\n"

    val result = extractCompletedHabits(content, setOf("#habits/gym", "#habits/water"))

    assertEquals(setOf("#habits/water"), result)
  }

  @Test
  fun `when no-break space is between tags then both are done`() {
    val content = "#habits/daily 2026-12-30\n\n#habit/gym\u00A0#habits/read\n"

    val result = extractCompletedHabits(content, setOf("#habits/gym", "#habits/read"))

    assertEquals(setOf("#habits/gym", "#habits/read"), result)
  }

  @Test
  fun `when no-break space follows a tag then the rest is text`() {
    val result = extractDoneHabitTags("#habits/daily 2026-12-30\n\n#habits/morning\u00A0run\n")

    assertEquals(setOf("#habits/morning"), result)
  }

  @Test
  fun `when no habits match then returns empty set`() {
    val content = "#habits/unknown"
    val habits = setOf("#habits/exercise")

    val result = extractCompletedHabits(content, habits)

    assertTrue(result.isEmpty())
  }

  // extractDoneHabitTags tests

  @Test
  fun `when content has habit tags then extracts them`() {
    val content = "#habits/exercise #habits/meditation"

    val result = extractDoneHabitTags(content)

    assertEquals(setOf("#habits/exercise", "#habits/meditation"), result)
  }

  @Test
  fun `when content has daily tag then excludes it`() {
    val content = "#habits/daily 2024-01-15 #habits/exercise"

    val result = extractDoneHabitTags(content)

    assertEquals(setOf("#habits/exercise"), result)
  }

  @Test
  fun `when daily memo has daily walk tag then extracts it`() {
    val content = "#habits/daily 2026-11-29\n\n#habits/daily_walk\n"

    val result = extractDoneHabitTags(content)

    assertEquals(setOf("#habits/daily_walk"), result)
  }

  @Test
  fun `when daily marker has different case then excludes it`() {
    val content = "#habits/DAILY 2026-11-29\n#habits/exercise"

    val result = extractDoneHabitTags(content)

    assertEquals(setOf("#habits/exercise"), result)
  }

  @Test
  fun `when daily memo has daily walk tag then counts it as completed`() {
    val content = "#habits/daily 2026-11-29\n\n#habits/daily_walk\n"
    val habits = setOf("#habits/daily_walk", "#habits/exercise")

    val result = extractCompletedHabits(content, habits)

    assertEquals(setOf("#habits/daily_walk"), result)
  }

  @Test
  fun `when daily memo lists habit named daily then counts it as completed`() {
    val content = "#habits/daily 2026-11-29\n\n#habits/daily\n"
    val habits = setOf("#habits/daily", "#habits/exercise")

    val result = extractCompletedHabits(content, habits)

    assertEquals(setOf("#habits/daily"), result)
  }

  @Test
  fun `when daily memo lists habit named daily then extracts its tag`() {
    val content = "#habits/daily 2026-11-29\n\n#habits/daily\n#habits/exercise\n"

    val result = extractDoneHabitTags(content)

    assertEquals(setOf("#habits/daily", "#habits/exercise"), result)
  }

  @Test
  fun `when checkbox lines are all unchecked then nothing is completed`() {
    val content = "#daily 2026-11-29\n- [ ] #habits/exercise\n- [ ] #habits/reading"
    val habits = setOf("#habits/exercise", "#habits/reading")

    val result = extractCompletedHabits(content, habits)

    assertTrue(result.isEmpty())
  }

  @Test
  fun `when checked line has longer tag of another habit then credits only the whole tag`() {
    val content = "#daily 2026-11-29\n- [x] #habits/daily_walk\n- [x] #habits/reading"
    val habits = linkedSetOf("#habits/daily", "#habits/read", "#habits/daily_walk", "#habits/reading")

    val result = extractCompletedHabits(content, habits)

    assertEquals(setOf("#habits/daily_walk", "#habits/reading"), result)
  }

  @Test
  fun `when content is blank then returns empty set`() {
    val result = extractDoneHabitTags("   ")
    assertTrue(result.isEmpty())
  }

  // buildHabitStatuses tests

  @Test
  fun `when content has completed habits then marks them done`() {
    val habits =
      listOf(
        HabitConfig("#habits/exercise", "Exercise"),
        HabitConfig("#habits/reading", "Reading"),
      )
    val content = "#habits/exercise"

    val result = buildHabitStatuses(content, habits)

    assertEquals(2, result.size)
    assertEquals(true, result.first { it.tag == "#habits/exercise" }.done)
    assertEquals(false, result.first { it.tag == "#habits/reading" }.done)
  }

  @Test
  fun `when habit was renamed to a name with a bar then its old marks are done`() {
    val habits = parseConfigFromContent("#habits/config\n\nGym | evening | #habits/gym | #4CAF50\n")

    val result = buildHabitStatuses("#habits/daily 2026-11-29\n\n#habits/gym\n", habits)

    assertEquals(listOf(HabitStatus("#habits/gym", "Gym | evening", done = true)), result)
  }

  @Test
  fun `when old app wrote marks with bars in the tag then they are still done`() {
    val habits = parseConfigFromContent("#habits/config\n\nGym | | #habits/Gym_| | #4CAF50\n| Run | #habits/|_Run | #4CAF50\n")

    val result = buildHabitStatuses("#habits/daily 2026-11-29\n\n#habits/Gym_|_|_#4CAF50\n#habits/|_Run_|_#4CAF50\n", habits)

    assertEquals(
      listOf(
        HabitStatus("#habits/Gym_|_|_#4CAF50", "Gym", done = true),
        HabitStatus("#habits/|_Run_|_#4CAF50", "Run", done = true),
      ),
      result,
    )
  }

  @Test
  fun `when content is null then all habits are not done`() {
    val habits = listOf(HabitConfig("#habits/exercise", "Exercise"))

    val result = buildHabitStatuses(null, habits)

    assertEquals(1, result.size)
    assertEquals(false, result.first().done)
  }

  @Test
  fun `when habits list is empty then returns empty list`() {
    val result = buildHabitStatuses("some content", emptyList())
    assertTrue(result.isEmpty())
  }

  // parseHexColor tests

  @Test
  fun `when hex color is valid 6 digits then parses with alpha`() {
    val result = parseHexColor("#FF5733")
    assertEquals(0xFFFF5733L, result) // Adds 0xFF alpha
  }

  @Test
  fun `when hex color without hash then parses with alpha`() {
    val result = parseHexColor("FF5733")
    assertEquals(0xFFFF5733L, result)
  }

  @Test
  fun `when hex color is invalid then returns null`() {
    assertNull(parseHexColor("invalid"))
    assertNull(parseHexColor("#GGG"))
  }

  @Test
  fun `when hex color is empty then returns null`() {
    assertNull(parseHexColor(""))
  }

  @Test
  fun `when hex color is 8 digits with alpha then parses correctly`() {
    val result = parseHexColor("#80FF5733")
    assertEquals(0x80FF5733L, result)
  }

  // formatHexColor tests

  @Test
  fun `when color is valid then formats with hash and uppercase`() {
    val result = formatHexColor(HabitColor(0xFF5733L))
    assertEquals("#FF5733", result)
  }

  @Test
  fun `when color has leading zeros then pads correctly`() {
    val result = formatHexColor(HabitColor(0x000033L))
    assertEquals("#000033", result)
  }

  // parseConfigFromContent tests

  @Test
  fun `when content is config memo then parses all habits`() {
    val content =
      """
      #habits/config
      Exercise | #habits/exercise | #4CAF50
      Reading | #habits/reading | #FF5733
      Meditation
      """.trimIndent()

    val result = parseConfigFromContent(content)

    assertEquals(3, result.size)
    assertEquals("Exercise", result[0].label)
    assertEquals("#habits/exercise", result[0].tag)
    assertEquals(HabitColor(0xFF4CAF50L), result[0].color)
    assertEquals("Reading", result[1].label)
    assertEquals("#habits/reading", result[1].tag)
    assertEquals(HabitColor(0xFFFF5733L), result[1].color)
    assertEquals("Meditation", result[2].label)
    assertEquals("#habits/Meditation", result[2].tag)
  }

  @Test
  fun `when content is config memo with alt tag then parses habits`() {
    val content =
      """
      #habits_config
      Exercise | #habits/exercise
      """.trimIndent()

    val result = parseConfigFromContent(content)

    assertEquals(1, result.size)
    assertEquals("Exercise", result[0].label)
    assertEquals("#habits/exercise", result[0].tag)
  }

  @Test
  fun `when content is not config memo then returns empty list`() {
    val content =
      """
      #habits/daily 2024-01-15
      #habits/exercise
      """.trimIndent()

    val result = parseConfigFromContent(content)

    assertTrue(result.isEmpty())
  }

  @Test
  fun `when config lists bare habit tags starting with config marker then parses them`() {
    val content = "#habits/config\n#habits/config_backup\n#habits/config\nExercise | #habits/exercise"

    val result = parseConfigFromContent(content)

    assertEquals(listOf("#habits/config_backup", "#habits/config", "#habits/exercise"), result.map { it.tag })
  }

  @Test
  fun `when config header has different case then parses habits`() {
    val content = "#Habits_Config\nExercise | #habits/exercise\nDaily | #habits/daily"

    val result = parseConfigFromContent(content)

    assertEquals(listOf("#habits/exercise", "#habits/daily"), result.map { it.tag })
  }

  @Test
  fun `when config marker is below the header then returns empty list`() {
    val content = "Notes\n#habits/config\nExercise | #habits/exercise"

    val result = parseConfigFromContent(content)

    assertTrue(result.isEmpty())
  }

  @Test
  fun `when content has duplicate tags then keeps only first occurrence`() {
    val content =
      """
      #habits/config
      Exercise | #habits/exercise | #4CAF50
      Different Label | #habits/exercise | #FF5733
      """.trimIndent()

    val result = parseConfigFromContent(content)

    assertEquals(1, result.size)
    assertEquals("Exercise", result[0].label)
    assertEquals("#habits/exercise", result[0].tag)
    assertEquals(HabitColor(0xFF4CAF50L), result[0].color)
  }

  @Test
  fun `when content has blank lines then ignores them`() {
    val content =
      """
      #habits/config

      Exercise | #habits/exercise

      Reading | #habits/reading
      """.trimIndent()

    val result = parseConfigFromContent(content)

    assertEquals(2, result.size)
  }
}
