package space.be1ski.vibits.feature.homescreen.presentation

import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.habits.presentation.reducer.habitsReducer
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.settings.domain.repository.PreferencesRepository
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import kotlin.time.Clock

internal val testHabitsReducer = habitsReducer(newId = { "id" }, clock = Clock.System)

internal fun testStoredSettings(
  preferences: PreferencesRepository = FakePreferencesRepository(),
  credentials: CredentialsRepository = FakeCredentialsRepository(Credentials(baseUrl = "https://vibits.example", token = "token-1")),
) = StoredSettings(LoadPreferencesUseCase(preferences), LoadCredentialsUseCase(credentials))

/** For features that only show the state they are given. */
internal fun testJournals(): Journals {
  val journal = FakeJournalRepository()
  return FakeJournals(of = { journal })
}
