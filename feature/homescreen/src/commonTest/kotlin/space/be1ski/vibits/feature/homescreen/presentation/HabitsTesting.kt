package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.coroutines.flow.MutableStateFlow
import space.be1ski.vibits.feature.habits.presentation.reducer.habitsReducer
import kotlin.time.Clock

internal val testHabitsReducer = habitsReducer(newId = { "id" }, clock = Clock.System)

internal val testOwners = JournalOwners(ownerIn = { it.name.lowercase() }, isAccountAsked = MutableStateFlow(true))
