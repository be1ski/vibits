package space.be1ski.vibits.feature.memos.domain.model

/**
 * Only the numeric code goes into the message: the reason phrase and the body come from the server and may echo the token.
 * @property exceededLimit the usage limit that a 429 names, null for a rate limit, which passes with time
 */
class MemosHttpException(
  val statusCode: Int,
  val exceededLimit: ExceededLimit? = null,
) : Exception("HTTP $statusCode")

enum class ExceededLimit {
  MEMO_LENGTH,
  OTHER,
}
