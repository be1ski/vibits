package space.be1ski.vibits.core.utils.logging

/**
 * An exception whose message [Log.e] may write: it never holds a text of a memo, a token or an address.
 * Of every other exception the log has only the class, because the message can quote what could not be handled.
 */
interface LogSafeMessage
