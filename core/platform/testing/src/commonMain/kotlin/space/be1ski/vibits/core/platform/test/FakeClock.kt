package space.be1ski.vibits.core.platform.test

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/** The wall clock of the device, which a test moves on or back. */
class FakeClock : Clock {
  private var time = Instant.parse("2026-12-31T10:00:00Z")

  override fun now(): Instant = time

  fun move(by: Duration) {
    time += by
  }
}
