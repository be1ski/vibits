package space.be1ski.vibits.feature.memos.domain.repository

import space.be1ski.vibits.feature.auth.domain.model.ServerUser

fun interface ConnectionTester {
  /** Success with `null`: the server accepts the pair and does not tell the user. */
  suspend operator fun invoke(
    baseUrl: String,
    token: String,
  ): Result<ServerUser?>
}
