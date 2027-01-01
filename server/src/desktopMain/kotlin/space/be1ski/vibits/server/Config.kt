package space.be1ski.vibits.server

import kotlinx.datetime.toJavaZoneId
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.io.IOException
import java.net.URI
import java.nio.file.Path
import java.time.Instant

private const val LAST_PORT = 65535
private val MEMOS_URL = Regex("""https?://([A-Za-z0-9._-]+|\[[0-9A-Fa-f:.]+])(:(?<port>\d{1,5}))?(/[^/?#\s]+)*""")
private val TOKEN = Regex("[!-~]+")

private const val OCTET = """(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)"""

/** Four numbers, or a name: a browser takes what ends in a number for an address and writes it as four. */
private const val WEB_HOST = """($OCTET(\.$OCTET){3}|(?!(.*\.)?\d+(:|$))[a-z0-9._-]+|\[[0-9a-f:.]+])"""

/** As a browser sends it, without the port that the scheme has anyway. */
private val WEB_ORIGIN = Regex("""(http(?!.*:80$)|https(?!.*:443$))://$WEB_HOST(:(?<port>[1-9]\d{0,4}))?""")
private val PREFIX = Regex("[A-Za-z0-9][A-Za-z0-9-]{0,23}")
private const val PREFIX_OF_DAILY_HABITS = "habits"

/** A hyphen alone stands in the log for a key that is not known. */
private val KEY_NAME = Regex("(?!-$)[A-Za-z0-9_-]+")
private val DIGEST = Regex("[0-9a-f]{64}")

internal class Settings(
  val port: Int,
  val oldTexts: Path,
  val memosUrl: String,
  val memosToken: String,
  val elapsed: ElapsedSettings,
  val clients: Clients,
)

/** [message] names a field and never its value. */
internal class SettingsProblem(
  message: String,
) : Exception(message)

internal fun readSettings(file: Path): Settings {
  val all = Fields("", parse(file), "port", "oldTexts", "memos", "webOrigins", "elapsed", "keys")
  val memos = Fields("memos", all["memos"], "url", "tokenFile")
  val elapsed = Fields("elapsed", all["elapsed"], "prefix", "zone")
  return Settings(
    port = port(all["port"]),
    oldTexts = all.text("oldTexts", "a folder that can be read and written to", ::folder),
    memosUrl = memos.text("url", "http(s)://host[:port][/path] without a slash at the end") { it.takeIf(MEMOS_URL::isAddress) },
    memosToken = memos.text("tokenFile", "a file with one word of printable ASCII", ::token),
    elapsed =
      ElapsedSettings(
        prefix =
          elapsed.text("prefix", "1 to 24 letters, digits or hyphens, the first no hyphen, and not habits") {
            it.takeIf { PREFIX.matches(it) && !it.equals(PREFIX_OF_DAILY_HABITS, ignoreCase = true) }
          },
        zone =
          elapsed.text("zone", "a name of the time zone database whose clock does not change again") { name ->
            zoneOrNull(name)?.takeIf { it.toJavaZoneId().rules.nextTransition(Instant.now()) == null }
          },
      ),
    clients = Clients(keys(all["keys"]), webOrigins(all["webOrigins"])),
  )
}

/** The messages of the library quote what it read, so they are not passed on. */
private fun parse(file: Path): JsonElement =
  try {
    Json.parseToJsonElement(file.toFile().readText())
  } catch (ignored: IOException) {
    throw SettingsProblem("The file of the settings cannot be read")
  } catch (ignored: SerializationException) {
    throw SettingsProblem("The file of the settings is not JSON")
  }

private fun port(value: JsonElement?): Int {
  val port = (value as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
  return port?.takeIf { it in 1..LAST_PORT } ?: throw SettingsProblem("port has to be a number from 1 to $LAST_PORT")
}

private fun Regex.isAddress(text: String): Boolean {
  val address = matchEntire(text) ?: return false
  val isPortInRange = address.groups["port"]?.let { it.value.toInt() in 1..LAST_PORT } ?: true
  // Whether what stands in brackets is an address at all.
  return isPortInRange && runCatching { URI(text) }.isSuccess
}

private fun folder(path: String): Path? = File(path).takeIf { it.isDirectory && it.canRead() && it.canWrite() && it.canExecute() }?.toPath()

private fun token(path: String): String? =
  try {
    File(path).readText().trim().takeIf(TOKEN::matches)
  } catch (_: IOException) {
    null
  }

private fun webOrigins(value: JsonElement?): List<String> {
  val origins = value as? JsonArray ?: throw SettingsProblem("webOrigins has to be a list")
  return origins.mapIndexed { index, origin ->
    origin.text("webOrigins[$index]", "http(s)://host[:port] as a browser sends it") { it.takeIf(WEB_ORIGIN::isAddress) }
  }
}

private fun keys(value: JsonElement?): Map<String, String> {
  val digests = value as? JsonObject ?: throw SettingsProblem("keys has to be an object")
  val names =
    digests.entries.associate { (name, digest) ->
      demand(KEY_NAME.matches(name), "keys has a name that is not one word of letters, digits, - and _")
      digest.text("keys.$name", "64 hex digits in lower case") { it.takeIf(DIGEST::matches) } to name
    }
  demand(names.isNotEmpty(), "keys has to name at least one key")
  demand(names.size == digests.size, "keys has one digest under two names")
  return names
}

/** An object with exactly the fields [names]. */
private class Fields(
  private val place: String,
  value: JsonElement?,
  vararg names: String,
) {
  private val values = value as? JsonObject ?: throw SettingsProblem("${place.ifEmpty { "The file of the settings" }} has to be an object")

  init {
    values.keys.forEach { demand(it in names, "Unknown field ${pathOf(it)}") }
    names.forEach { demand(it in values, "Missing field ${pathOf(it)}") }
  }

  operator fun get(name: String): JsonElement? = values[name]

  fun <T : Any> text(
    name: String,
    rule: String,
    convert: (String) -> T?,
  ): T = values[name].text(pathOf(name), rule, convert)

  private fun pathOf(name: String) = if (place.isEmpty()) name else "$place.$name"
}

/** What [convert] makes of a text; null from it means that the text breaks the [rule]. */
private fun <T : Any> JsonElement?.text(
  field: String,
  rule: String,
  convert: (String) -> T?,
): T = (this as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(convert) ?: throw SettingsProblem("$field has to be $rule")

private fun demand(
  holds: Boolean,
  message: String,
) {
  if (!holds) throw SettingsProblem(message)
}
