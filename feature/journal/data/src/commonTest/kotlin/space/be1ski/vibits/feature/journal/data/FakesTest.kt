package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import space.be1ski.vibits.contract.DailyHabits
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FakesTest {
  @Test
  fun `when a change fails then the text stays and a new instance reads it`() =
    runTest {
      val documents = FakeDocuments()
      documents.write(DocumentName.QUEUE, "one")
      documents.beforeChange = { number, name -> check(number < 2) { "$number $name" } }

      assertEquals("2 QUEUE", assertFailsWith<IllegalStateException> { documents.write(DocumentName.QUEUE, "two") }.message)
      assertEquals("3 QUEUE", assertFailsWith<IllegalStateException> { documents.delete(DocumentName.QUEUE) }.message)
      assertEquals("one", FakeDocuments(documents.texts).read(DocumentName.QUEUE))
    }

  @Test
  fun `when a server has a script then each request gets its own answer and is noted in order`() =
    runTest {
      val connection = Credentials("https://vibits.example", "key")
      val meta = Meta(api = 1, server = "1.0.0", storage = "ok", account = "account-1", memos = "26.11.3")
      val habits = DailyHabits(lists = emptyList(), days = emptyList())
      val server = FakeVibitsApi()
      server.onMeta = { Answer.Done(meta) }
      server.onSend = { Answer.Held(JsonObject(emptyMap())) }
      server.onDailyHabits = { Answer.Done(habits) }
      server.onThoughts = { Answer.Key }

      assertEquals(Answer.Done(meta), server.meta(connection))
      assertEquals(Answer.Held(JsonObject(emptyMap())), server.send(connection, DeleteThought("command-1", "thought-1", base = "")))
      assertEquals(Answer.Done(habits), server.dailyHabits(connection))
      assertEquals(Answer.Key, server.thoughts(connection))
      assertEquals(listOf("meta", "command-1", "dailyHabits", "thoughts").map { it to connection }, server.asked)
      assertEquals(Answer.Later(isHttpRefused = false), FakeVibitsApi().meta(connection))
    }
}
