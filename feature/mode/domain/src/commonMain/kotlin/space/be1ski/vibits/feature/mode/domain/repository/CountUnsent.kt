package space.be1ski.vibits.feature.mode.domain.repository

/** Counts the unsent changes of Online, in every mode. Throws when they cannot be read. */
fun interface CountUnsent {
  suspend operator fun invoke(): Int
}
