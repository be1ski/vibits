package space.be1ski.vibits.feature.memos.domain.model

// Only the numeric code goes into the message: the reason phrase and the body come from the server and may echo the token.
class MemosHttpException(
  val statusCode: Int,
) : Exception("HTTP $statusCode")
