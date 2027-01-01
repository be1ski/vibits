package space.be1ski.vibits.server

import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.test.Test

/** Plays the examples of the contract over the Memos of `exchange/run.sh`. */
@RunWith(Parameterized::class)
class RealMemosTest(
  private val name: String,
) {
  @Test
  fun `when an example is played over the real Memos then it answers and leaves what its files say`() {
    val memos = RealMemos()
    val file = recordsOf(name)
    runBlocking {
      memos.clear()
      file.before.forEach { memos.put(it) }
    }
    val timed =
      file.after
        .orEmpty()
        .filter { it.createTime == null }
        .map { it.id }
    serve(memos.engine, memos.url, memos.token, clockAt(file.now.toString())) {
      play(name, file) { memos.records().map { if (it.id in timed) it.copy(createTime = null) else it } }
    }
  }

  companion object {
    @JvmStatic
    @Parameterized.Parameters(name = "{0}")
    fun names() = playedExamples()
  }
}
