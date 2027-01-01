package space.be1ski.vibits.server.elapsed

import space.be1ski.vibits.server.play
import kotlin.test.Test

class ElapsedTest {
  @Test
  fun `when the examples of elapsed habits are played then every answer and every record is as written`() {
    listOf("put-elapsed-habit", "put-event", "delete-event", "elapsed", "blocked", "before-start").forEach(::play)
  }
}
