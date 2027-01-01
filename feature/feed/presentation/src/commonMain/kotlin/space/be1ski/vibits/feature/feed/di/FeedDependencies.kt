package space.be1ski.vibits.feature.feed.di

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.NewId
import kotlin.time.Clock

@Inject
class FeedDependencies(
  val journals: Journals,
  val newId: NewId,
  val clock: Clock,
)
