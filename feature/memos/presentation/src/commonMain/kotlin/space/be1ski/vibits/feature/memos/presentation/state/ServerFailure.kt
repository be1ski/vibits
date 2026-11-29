package space.be1ski.vibits.feature.memos.presentation.state

import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException

data class ServerFailure(
  val httpStatus: Int?,
)

internal fun Throwable?.toServerFailure(): ServerFailure = ServerFailure((this as? MemosHttpException)?.statusCode)
