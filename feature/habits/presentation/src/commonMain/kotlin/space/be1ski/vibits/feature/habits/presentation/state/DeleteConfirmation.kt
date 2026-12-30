package space.be1ski.vibits.feature.habits.presentation.state

/** Why the editor asks to confirm deleting the day. */
enum class DeleteConfirmation {
  /** Save would leave nothing but the header. */
  NOTHING_LEFT,

  DELETE_REQUESTED,
}
