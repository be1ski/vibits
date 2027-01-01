package space.be1ski.vibits.feature.mode.domain.usecase

import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.mode.domain.model.CheckResult
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import space.be1ski.vibits.feature.mode.domain.model.ConnectResult

/** The first step into Online. It can be abandoned at any moment: nothing is stored here. */
fun interface CheckServer {
  suspend operator fun invoke(credentials: Credentials): CheckResult
}

/** The second step, on this device alone. */
fun interface ConnectServer {
  /** @param dropCopy the person agreed to lose what this device holds of another account, the unsent changes too */
  suspend operator fun invoke(
    checked: CheckedCredentials,
    dropCopy: Boolean,
  ): ConnectResult
}
