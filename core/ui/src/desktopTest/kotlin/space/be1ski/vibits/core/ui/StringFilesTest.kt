package space.be1ski.vibits.core.ui

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Reads the files and not the resources: at run time Compose replaces a missing string with the English one
 * and a missing plural category with `other`.
 */
class StringFilesTest {
  private val stringFiles =
    File("../strings/src/commonMain/composeResources")
      .listFiles()
      .orEmpty()
      .map { File(it, "strings.xml") }
      .filter { it.exists() }
      .associate { it.parentFile.name to parse(it) }

  private val pluralCategories =
    mapOf(
      "values" to listOf("other"),
      "values-ar" to listOf("zero", "one", "two", "few", "many", "other"),
      "values-az" to listOf("one", "other"),
      "values-be" to listOf("one", "few", "many", "other"),
      "values-de" to listOf("one", "other"),
      "values-en" to listOf("one", "other"),
      "values-es" to listOf("one", "many", "other"),
      "values-fr" to listOf("one", "many", "other"),
      "values-hi" to listOf("one", "other"),
      "values-ja" to listOf("other"),
      "values-ka" to listOf("one", "other"),
      "values-kk" to listOf("one", "other"),
      "values-ky" to listOf("one", "other"),
      "values-pt" to listOf("one", "many", "other"),
      "values-ro" to listOf("one", "few", "other"),
      "values-ru" to listOf("one", "few", "many", "other"),
      "values-tg" to listOf("one", "other"),
      "values-tk" to listOf("one", "other"),
      "values-uk" to listOf("one", "few", "many", "other"),
      "values-uz" to listOf("one", "other"),
      "values-zh" to listOf("other"),
    )

  private val datePatterns =
    mapOf(
      "format_month_day" to listOf("%1\$s", "%2\$d"),
      "format_month_day_year" to listOf("%1\$s", "%2\$d", "%3\$d"),
      "format_month_year" to listOf("%1\$s", "%2\$d"),
    )

  private val counts =
    mapOf(
      "format_conflicts_detected" to listOf("%1\$d"),
      "format_memos_count" to listOf("%1\$d"),
      "format_memos_today" to listOf("%1\$d"),
      "format_tooltip_memos" to listOf("%1\$s", "%2\$d"),
      "format_pending_sync" to listOf("%1\$d"),
    )

  private val serverTexts =
    listOf(
      "label_server_key",
      "msg_no_server_here",
      "msg_key_unknown",
      "msg_storage_down",
      "msg_other_data",
      "action_drop_copy",
      "msg_open_in_other_tab",
      "action_use_here",
      "hint_held_clock",
      "hint_held_hidden_content",
      "hint_held_reserved_text",
      "hint_held_list_conflict",
      "msg_new_config_replaces_newest",
      "hint_held_unknown_habit",
      "hint_held_other",
      "msg_deleted_elsewhere",
      "action_export_data",
      "action_save_old_data",
      "action_edit",
      "action_discard",
      "label_server_version",
      "label_memos_version",
    )

  // Arabic says none, one and two in words
  private val arabicWithoutNumber = listOf("zero", "one", "two")

  @Test
  fun `when a locale has a string file then its plural categories are listed here`() {
    assertEquals(pluralCategories.keys, stringFiles.keys)
  }

  @Test
  fun `when a date is written then the pattern of every locale has all placeholders`() {
    val problems =
      (stringFiles - "values-en").flatMap { (locale, strings) ->
        datePatterns.mapNotNull { (name, expected) ->
          val actual = strings["string", name]?.let { placeholders(it.textContent) }
          "$locale $name: $actual, expected $expected".takeIf { actual != expected }
        }
      }

    assertEquals(emptyList(), problems)
  }

  @Test
  fun `when things are counted then every locale has exactly the plural categories of its language`() {
    val problems =
      stringFiles.flatMap { (locale, strings) ->
        val expected = pluralCategories[locale]
        counts.keys.mapNotNull { name ->
          val actual = strings["plurals", name]?.items()?.map { it.getAttribute("quantity") }
          "$locale $name: $actual, expected $expected".takeIf { actual != expected }
        }
      }

    assertEquals(emptyList(), problems)
  }

  @Test
  fun `when things are counted then the text has all placeholders`() {
    val problems =
      stringFiles.flatMap { (locale, strings) ->
        counts.flatMap { (name, all) ->
          strings["plurals", name]?.items().orEmpty().mapNotNull { item ->
            val quantity = item.getAttribute("quantity")
            val numberInWords = locale == "values-ar" && quantity in arabicWithoutNumber
            val expected = if (numberInWords) all.filterNot { it.endsWith("d") } else all
            "$locale $name $quantity: ${item.textContent}".takeIf { placeholders(item.textContent) != expected }
          }
        }
      }

    assertEquals(emptyList(), problems)
  }

  @Test
  fun `when English has a file of its own then it holds only the counts`() {
    val names = stringFiles["values-en"]?.elements("*").orEmpty().map { it.getAttribute("name") }

    assertEquals(counts.keys, names.filter { it.isNotEmpty() }.toSet())
  }

  @Test
  fun `when the app talks to its own server then English has the texts for it`() {
    val missing = serverTexts.filter { stringFiles.getValue("values")["string", it] == null }

    assertEquals(emptyList(), missing)
  }

  @Test
  fun `when English has a text then every other locale has it with the same placeholders`() {
    val english = stringFiles.getValue("values")
    val problems =
      (stringFiles - "values" - "values-en").flatMap { (locale, strings) ->
        val missingStrings =
          english.elements("string").mapNotNull { expected ->
            val name = expected.getAttribute("name")
            val actual = strings["string", name]?.let { placeholders(it.textContent) }
            "$locale $name: $actual".takeIf { actual != placeholders(expected.textContent) }
          }
        val missingPlurals =
          english
            .elements("plurals")
            .map { it.getAttribute("name") }
            .filter { strings["plurals", it] == null }
            .map { "$locale $it: null" }
        missingStrings + missingPlurals
      }

    assertEquals(emptyList(), problems)
  }

  @Test
  fun `when a locale has a text about the server then it is not the English one`() {
    val english = stringFiles.getValue("values")
    val problems =
      (stringFiles - "values" - "values-en").flatMap { (locale, strings) ->
        serverTexts.mapNotNull { name ->
          val actual = strings["string", name]?.textContent
          "$locale $name: $actual".takeIf { actual == null || actual == english["string", name]?.textContent }
        }
      }

    assertEquals(emptyList(), problems)
  }

  private fun parse(file: File): Element =
    DocumentBuilderFactory
      .newInstance()
      .newDocumentBuilder()
      .parse(file)
      .documentElement

  private operator fun Element.get(
    tag: String,
    name: String,
  ): Element? = elements(tag).firstOrNull { it.getAttribute("name") == name }

  private fun Element.items() = elements("item")

  private fun Element.elements(tag: String): List<Element> {
    val nodes = getElementsByTagName(tag)
    return List(nodes.length) { nodes.item(it) as Element }
  }

  private fun placeholders(text: String) =
    Regex("""%\d+\$[sd]""")
      .findAll(text)
      .map { it.value }
      .sorted()
      .toList()
}
