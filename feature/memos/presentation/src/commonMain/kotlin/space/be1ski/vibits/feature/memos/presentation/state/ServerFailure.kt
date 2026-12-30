package space.be1ski.vibits.feature.memos.presentation.state

import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException

data class ServerFailure(
  val httpStatus: Int?,
  val retry: Retry,
) {
  // What Retry runs: SYNC sends the PENDING operations, also after a failed keep-server sync, which applies the
  // choice before its first request and leaves only the rest to send; only FORCE_LOCAL_SYNC repeats the conflict
  // choice that failed; LOAD reloads the list or, without credentials (also after a sync that had none), opens
  // the credentials form.
  enum class Retry { LOAD, SYNC, FORCE_LOCAL_SYNC }
}

internal fun Throwable?.toServerFailure(retry: ServerFailure.Retry): ServerFailure =
  ServerFailure((this as? MemosHttpException)?.statusCode, retry)
