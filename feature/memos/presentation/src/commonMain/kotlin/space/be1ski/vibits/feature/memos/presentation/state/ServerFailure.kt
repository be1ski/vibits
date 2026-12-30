package space.be1ski.vibits.feature.memos.presentation.state

import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException

data class ServerFailure(
  val httpStatus: Int?,
  val retry: Retry,
) {
  // What Retry runs: SYNC sends the PENDING operations, also after a failed sync that had a conflict choice to store:
  // the choice is applied before the first request; LOAD reloads the list or, without credentials (also after a sync
  // that had none), opens the credentials form.
  enum class Retry { LOAD, SYNC }
}

internal fun Throwable?.toServerFailure(retry: ServerFailure.Retry): ServerFailure =
  ServerFailure((this as? MemosHttpException)?.statusCode, retry)
