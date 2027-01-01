package space.be1ski.vibits.contract

private const val SEPARATORS = "#|"

/**
 * Whether a daily habit that no list has yet can have this [id]: the records separate habits by these characters.
 * An id that a list already has can break this and is taken as it is.
 */
fun isNewDailyHabitId(id: String): Boolean = id.isNotEmpty() && id.none { it in SEPARATORS || it.isWhitespace() }
