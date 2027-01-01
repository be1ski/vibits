package space.be1ski.vibits.feature.onboarding.domain.usecase

import dev.zacsweers.metro.Inject
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.contract.listOn
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.NewId
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER

@Inject
class CreateFirstCheckInUseCase(
  private val journals: Journals,
  private val newId: NewId,
) {
  suspend operator fun invoke(date: LocalDate): Result<Unit> =
    runSuspendCatching {
      val offline = journals.current.value
      val list =
        offline.view.value.journal.lists
          .listOn(date, TimeZoneContext.System.currentTimeZone())
      val habit = checkNotNull(list?.habits?.firstOrNull()) { "There is no habit to mark" }
      check(offline.send(SetMarks(newId(), date, listOf(Mark(habit.id, done = true))), OFFLINE_OWNER)) { "The mark is not kept" }
    }
}
