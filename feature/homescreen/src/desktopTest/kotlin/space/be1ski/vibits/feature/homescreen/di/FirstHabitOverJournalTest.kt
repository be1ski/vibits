package space.be1ski.vibits.feature.homescreen.di

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import space.be1ski.vibits.feature.journal.data.DocumentName
import space.be1ski.vibits.feature.journal.data.Documents
import space.be1ski.vibits.feature.journal.data.LocalJournal
import space.be1ski.vibits.feature.journal.data.MemoryDocuments
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.onboarding.data.HabitPresetsDataSourceImpl
import space.be1ski.vibits.feature.onboarding.data.OnboardingRepositoryImpl
import space.be1ski.vibits.feature.onboarding.domain.test.FakeOnboardingStore
import space.be1ski.vibits.feature.onboarding.domain.usecase.CreateFirstHabitUseCase
import space.be1ski.vibits.feature.onboarding.domain.usecase.ShouldShowOnboardingUseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@OptIn(ExperimentalCoroutinesApi::class)
class FirstHabitOverJournalTest {
  @Test
  fun `when the screen is replaced while the first habit is written then the next one does not begin the onboarding`() =
    runTest {
      val diskAnswers = CompletableDeferred<Unit>()
      val memory = MemoryDocuments()
      val documents =
        object : Documents by memory {
          override suspend fun write(
            name: DocumentName,
            text: String,
          ) {
            diskAnswers.await()
            memory.write(name, text)
          }
        }
      val offline = LocalJournal(documents, OFFLINE_OWNER, asksConflicts = true).also { it.synchronize() }
      val journals = FakeJournals(of = { offline })
      val repository = OnboardingRepositoryImpl(FakeOnboardingStore(), HabitPresetsDataSourceImpl(), journals)

      val screen = launch { CreateFirstHabitUseCase(journals, newId = { "id 1" }, FakeClock())("Gym", DefaultHabitColor) }
      runCurrent()
      screen.cancel()
      val isShown = async { ShouldShowOnboardingUseCase(repository)() }
      runCurrent()
      diskAnswers.complete(Unit)

      assertFalse(isShown.await())
      assertEquals(
        listOf("Gym"),
        offline.view.value.journal.lists
          .flatMap { list -> list.habits.map { it.label } },
      )
    }
}
