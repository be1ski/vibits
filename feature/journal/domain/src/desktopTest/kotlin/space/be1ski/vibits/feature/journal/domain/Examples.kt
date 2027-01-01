package space.be1ski.vibits.feature.journal.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File

/** The files of the contract by their names without `.json`. */
internal val examples: Map<String, JsonObject> =
  File("../../../contract/examples").listFiles().orEmpty().associate {
    it.nameWithoutExtension to Json.parseToJsonElement(it.readText()).jsonObject
  }
