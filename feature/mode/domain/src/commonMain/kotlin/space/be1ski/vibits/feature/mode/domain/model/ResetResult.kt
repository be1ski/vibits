package space.be1ski.vibits.feature.mode.domain.model

enum class ResetResult {
  COMPLETE,

  /** The mode is gone, but something of the rest is still there. Another reset takes it. */
  INCOMPLETE,

  /** Nothing was changed. */
  MODE_KEPT,
}
