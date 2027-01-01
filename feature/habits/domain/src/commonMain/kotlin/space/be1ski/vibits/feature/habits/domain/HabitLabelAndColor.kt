package space.be1ski.vibits.feature.habits.domain

import space.be1ski.vibits.feature.habits.domain.model.HabitColor

// Hex color format constants
private const val HEX_RGB_LENGTH = 6
private const val HEX_ARGB_LENGTH = 8
private const val FULL_ALPHA_MASK = 0xFF000000L
private const val RGB_MASK = 0xFFFFFFL
private const val HEX_RADIX = 16

/** What the server takes for the end of a line. */
private val LINE_END = Regex("[\n\r\u000B\u000C\u0085\u2028\u2029]")

/**
 * Parses a hex color string to ARGB Long.
 * Supports formats: #RRGGBB or #AARRGGBB
 */
fun parseHexColor(hex: String): Long? {
  val clean = hex.trim().removePrefix("#")
  return when (clean.length) {
    HEX_RGB_LENGTH -> clean.toLongOrNull(HEX_RADIX)?.let { FULL_ALPHA_MASK or it }
    HEX_ARGB_LENGTH -> clean.toLongOrNull(HEX_RADIX)
    else -> null
  }
}

/**
 * Formats an ARGB Long color to hex string (#RRGGBB).
 */
fun formatHexColor(color: HabitColor): String {
  val rgb = color.argb and RGB_MASK
  return "#${rgb.toString(HEX_RADIX).uppercase().padStart(HEX_RGB_LENGTH, '0')}"
}

/** A label is one line, but a name can be pasted with line breaks. */
fun singleLineLabel(name: String): String =
  name
    .split(LINE_END)
    .map { it.trim() }
    .filter { it.isNotEmpty() }
    .joinToString(" ")
