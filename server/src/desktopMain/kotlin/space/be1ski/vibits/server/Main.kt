package space.be1ski.vibits.server

import io.ktor.client.engine.HttpClientEngine
import io.ktor.server.application.Application
import io.ktor.server.engine.embeddedServer
import java.nio.file.Path
import kotlin.system.exitProcess
import kotlin.time.Clock
import io.ktor.client.engine.cio.CIO as ClientCIO
import io.ktor.server.cio.CIO as ServerCIO

fun main(args: Array<String>) {
  val settings =
    try {
      readSettings(Path.of(args.singleOrNull() ?: throw SettingsProblem("The only argument is the path of the settings")))
    } catch (problem: SettingsProblem) {
      System.err.println(problem.message)
      exitProcess(1)
    }
  serverOf(settings, System.getenv("SERVER_VERSION")).start(wait = true)
}

/** [version] is null outside the image. */
internal fun serverOf(
  settings: Settings,
  version: String?,
) = embeddedServer(ServerCIO, settings.port) {
  serve(settings, ClientCIO.create(), version ?: "dev", Clock.System, ::println)
}

/** The whole server, built by hand; [engine] carries the calls to Memos. */
internal fun Application.serve(
  settings: Settings,
  engine: HttpClientEngine,
  version: String,
  clock: Clock,
  log: (String) -> Unit,
) {
  val memos = MemosClient(engine, settings.memosUrl, settings.memosToken)
  val oldTexts = OldTexts(settings.oldTexts, clock)
  val commands =
    Commands(memos, oldTexts, settings.elapsed.prefix, clock) { command, now -> stepsOf(command, settings.elapsed, now) }
  val reads = Reads(memos, settings.elapsed, version, clock, log)
  door(settings.clients, clock, log, commands::carryOut, reads::answer)
}
