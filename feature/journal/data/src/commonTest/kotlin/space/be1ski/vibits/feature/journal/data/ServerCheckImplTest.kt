package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.journal.domain.Checked
import kotlin.test.Test
import kotlin.test.assertEquals

class ServerCheckImplTest {
  @Test
  fun `when a server is checked then one meta is asked and its class is the answer`() =
    runTest {
      val ready = Meta(api = 1, server = "1.0.0", storage = "ok", account = "9f2c", memos = "26.11.3")
      val answers =
        listOf(
          Answer.Done(ready) to Checked.Ready(ready),
          Answer.Done(ready.copy(storage = "disk", account = null, memos = null)) to Checked.StorageDown("disk"),
          Answer.Done(ready.copy(account = null)) to Checked.NoServer,
          Answer.Key to Checked.UnknownKey,
          Answer.Later(isHttpRefused = true) to Checked.HttpsRequired,
          Answer.Later(isHttpRefused = false) to Checked.NoServer,
          Answer.Held(JsonObject(emptyMap())) to Checked.NoServer,
        )
      answers.forEach { (answer, checked) ->
        val api = FakeVibitsApi().apply { onMeta = { answer } }

        assertEquals(checked, ServerCheckImpl(api).check("https://vibits.example.com", "key-1"))
        assertEquals(listOf("meta" to Credentials("https://vibits.example.com", "key-1")), api.asked)
      }
    }
}
