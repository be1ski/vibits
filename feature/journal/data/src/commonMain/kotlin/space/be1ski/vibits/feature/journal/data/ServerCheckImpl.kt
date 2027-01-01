package space.be1ski.vibits.feature.journal.data

import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.journal.domain.Checked
import space.be1ski.vibits.feature.journal.domain.ServerCheck

internal val Meta.isStorageOk: Boolean get() = storage == "ok"

class ServerCheckImpl(
  private val api: VibitsApi,
) : ServerCheck {
  override suspend fun check(
    address: String,
    key: String,
  ): Checked =
    when (val answer = api.meta(Credentials(address, key))) {
      is Answer.Done ->
        when {
          !answer.value.isStorageOk -> Checked.StorageDown(answer.value.storage)
          answer.value.account == null -> Checked.NoServer
          else -> Checked.Ready(answer.value)
        }
      is Answer.Held -> Checked.NoServer
      Answer.Key -> Checked.UnknownKey
      is Answer.Later -> if (answer.isHttpRefused) Checked.HttpsRequired else Checked.NoServer
    }
}
