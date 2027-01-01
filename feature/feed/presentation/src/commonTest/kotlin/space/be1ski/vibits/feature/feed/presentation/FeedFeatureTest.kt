package space.be1ski.vibits.feature.feed.presentation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.core.elm.Feature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.feed.di.FeedDependencies
import space.be1ski.vibits.feature.feed.di.createFeedFeature
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.effect.FeedEffect
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.feed.presentation.state.saveDrafts
import space.be1ski.vibits.feature.journal.domain.JournalRepository
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.Journals
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock

@OptIn(ExperimentalCoroutinesApi::class)
class FeedFeatureTest {
  private val milk = thought("Buy milk", "2027-01-05T08:00:00Z", id = "milk")
  private val view = unreadView.copy(journal = journal(thoughts = listOf(milk)), owner = "account", state = SyncState.Idle, loaded = true)
  private val online = FakeJournalRepository(view)
  private val offline = OwnedJournal(view.copy(journal = emptyJournal, owner = OFFLINE_OWNER))
  private val journals = FakeJournals({ if (it == AppMode.OFFLINE) offline else online })

  /** Refuses the changes of another owner, as every journal does. */
  private class OwnedJournal(
    view: JournalView,
    private val fake: FakeJournalRepository = FakeJournalRepository(view),
  ) : JournalRepository by fake {
    val sent get() = fake.sent

    override suspend fun send(
      command: Command,
      owner: String?,
    ): Boolean = owner == view.value.owner && fake.send(command, owner)
  }

  private fun TestScope.start(
    savedDrafts: String? = null,
    journals: Journals = this@FeedFeatureTest.journals,
  ): Feature<FeedAction, FeedState, FeedEffect, Nothing> {
    var lastId = 0
    val feature = createFeedFeature(FeedDependencies(journals, { "id ${++lastId}" }, Clock.System), savedDrafts)
    feature.launchIn(backgroundScope)
    testScheduler.runCurrent()
    return feature
  }

  private fun TestScope.send(
    feature: Feature<FeedAction, FeedState, FeedEffect, Nothing>,
    vararg actions: FeedAction,
  ) {
    actions.forEach(feature::send)
    testScheduler.runCurrent()
  }

  @Test
  fun `when the app starts then the journal is shown and every change of it`() =
    runTest {
      val feature = start()
      assertEquals(view, feature.state.value.view)

      online.view.value = view.copy(journal = emptyJournal)
      testScheduler.runCurrent()

      assertEquals(emptyJournal, feature.state.value.journal)
      assertEquals(2, feature.state.value.journalRevision)
    }

  @Test
  fun `when a thought is edited after a read has removed it then the edit goes out on the text it was opened on`() =
    runTest {
      val feature = start()
      send(feature, FeedAction.EditDialog.ShowEditDialog(milk, "account"), FeedAction.EditDialog.UpdateEditContent("Oat milk"))
      online.view.value = view.copy(journal = emptyJournal)
      testScheduler.runCurrent()
      send(feature, FeedAction.EditDialog.ConfirmEditDialog)

      val command = PutThought("id 1", thought = "milk", text = "Oat milk", writtenAt = milk.writtenAt, base = "Buy milk")
      assertEquals(command to "account", online.sent.single())
      assertFalse(feature.state.value.showEditDialog)
    }

  @Test
  fun `when the mode changes before a new thought is written then no journal takes it and the text stays`() =
    runTest {
      val feature = start()
      online.gate = CompletableDeferred()
      send(feature, FeedAction.Crud.DeleteThought(milk, "account"))
      send(
        feature,
        FeedAction.CreateDialog.ShowCreateDialog,
        FeedAction.CreateDialog.UpdateCreateContent("Buy bread"),
        FeedAction.CreateDialog.ConfirmCreateDialog,
      )
      journals.enter(AppMode.OFFLINE)
      online.gate.complete(Unit)
      testScheduler.runCurrent()

      assertEquals(1, online.sent.size)
      assertEquals(emptyList(), offline.sent)
      val state = feature.state.value
      assertTrue(state.showCreateDialog && state.createDialogFailed && !state.createDialogSaving)
      assertEquals("Buy bread", state.createDialogContent)
    }

  @Test
  fun `when the process dies while a thought is edited then the editor comes back with the journal of its owner`() =
    runTest {
      val feature = start()
      send(feature, FeedAction.EditDialog.ShowEditDialog(milk, "account"), FeedAction.EditDialog.UpdateEditContent("Oat milk"))
      val saved = feature.state.value.saveDrafts()
      online.view.value = unreadView

      val next = start(saved)
      assertFalse(next.state.value.showEditDialog)
      online.view.value = view
      testScheduler.runCurrent()

      assertEquals("Oat milk", next.state.value.editDialogContent)
    }

  @Test
  fun `when all are discarded then both list conflicts go and what is held meanwhile stays`() =
    runTest {
      val conflicts = listOf("first", "second").map { heldListDeletion.copy(id = it).entry(LIST_CHANGED) }
      val late = heldEdit.entry(TOO_LONG)
      online.view.value = view.copy(unsent = conflicts)
      // The first one that goes starts a pass, and the pass brings a refusal
      val changing =
        object : JournalRepository by online {
          override suspend fun discard(commandId: String) {
            online.discard(commandId)
            online.view.update { now ->
              now.copy(unsent = now.unsent.filterNot { it.command.id == commandId } - late + late, state = SyncState.Running)
            }
          }
        }
      val feature = start(journals = FakeJournals({ changing }))

      send(feature, FeedAction.Held.Open, FeedAction.Held.DiscardAll)

      assertEquals(listOf("discard first", "discard second"), online.calls)
      assertEquals(listOf(late), feature.state.value.held)
      assertTrue(feature.state.value.showHeldDialog)
    }

  @Test
  fun `when the process dies while a held text is edited then saving still takes the place of the entry`() =
    runTest {
      val holding = view.copy(unsent = listOf(heldEdit.entry(TOO_LONG)))
      online.view.value = holding
      val feature = start()
      send(feature, FeedAction.Sync.StatusClicked, FeedAction.Held.Edit("edit"), FeedAction.EditDialog.UpdateEditContent("Milk"))
      val saved = feature.state.value.saveDrafts()

      val next = start(saved)
      send(next, FeedAction.EditDialog.ConfirmEditDialog)

      assertEquals(listOf("replace edit"), online.calls)
      assertEquals(heldEdit.copy(id = "id 1", text = "Milk") to "account", online.sent.single())
      assertFalse(next.state.value.showEditDialog)
    }
}
