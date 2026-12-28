// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import androidx.core.content.edit
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import anki.scheduler.CardAnswer.Rating
import app.cash.turbine.test
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.destinations.BrowserDestination
import com.ichi2.anki.common.destinations.CardInfoDestination
import com.ichi2.anki.common.destinations.DeckOptionsDestination
import com.ichi2.anki.common.destinations.NoteEditorDestination
import com.ichi2.anki.common.destinations.StatisticsDestination
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.common.utils.ext.cardStateCustomizer
import com.ichi2.anki.preferences.reviewer.ViewerAction
import com.ichi2.anki.utils.ext.flag
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class ReviewerViewModelTest : RobolectricTest() {
    private val viewModelStore = ViewModelStore()

    override fun getCollectionStorageMode() = CollectionStorageMode.IN_MEMORY_WITH_MEDIA

    @Before
    fun disableAutoplay() {
        // stored in collection; no need for a reset
        updateDeckConfig(col.decks.selected()) { autoplay = false }
    }

    @After
    fun clearViewModels() {
        viewModelStore.clear()
    }

    @Test
    fun `HTML answer marks nosuggest fields and requests a Done key`() =
        runTest {
            val field = htmlAnswerField("nosuggest:type")

            assertEquals("true", field.attr("data-ankidroid-nosuggest"))
            assertEquals("done", field.attr("enterkeyhint"))
        }

    @Test
    fun `ordinary HTML answers keep their keyboard defaults`() =
        runTest {
            val field = htmlAnswerField("type")

            assertFalse(field.hasAttr("data-ankidroid-nosuggest"))
            assertFalse(field.hasAttr("enterkeyhint"))
        }

    private suspend fun TestScope.htmlAnswerField(filter: String): Element {
        targetContext.sharedPrefs().edit { putBoolean("useInputTag", true) }
        val card = addBasicWithTypingNote("front", "back").firstCard()
        val noteType = card.noteType(col)
        noteType.templates[0].qfmt = "{{Front}}{{$filter:Back}}"
        col.notetypes.save(noteType)
        val viewModel = ReviewerViewModel(SavedStateHandle()).also { viewModelStore.put("reviewer", it) }
        lateinit var html: String
        viewModel.eval
            .filter { it.startsWith("_showQuestion(") }
            .test {
                viewModel.onPageFinished(false)
                advanceUntilIdle()
                // The first argument is a JSON string containing the question HTML.
                html = assertIs<String>(JSONTokener(awaitItem().removePrefix("_showQuestion(")).nextValue())
                cancelAndIgnoreRemainingEvents()
            }
        return assertNotNull(Jsoup.parseBodyFragment(html).selectFirst("input#typeans"))
    }

    @Test
    fun `burying a card shows the next question once`() = runTest { assertShowsNextQuestionOnce(ViewerAction.BURY_CARD) }

    @Test
    fun `burying a note shows the next question once`() = runTest { assertShowsNextQuestionOnce(ViewerAction.BURY_NOTE) }

    @Test
    fun `suspending a card shows the next question once`() = runTest { assertShowsNextQuestionOnce(ViewerAction.SUSPEND_CARD) }

    @Test
    fun `suspending a note shows the next question once`() = runTest { assertShowsNextQuestionOnce(ViewerAction.SUSPEND_NOTE) }

    @Test
    fun `deleting a note shows the next question once`() = runTest { assertShowsNextQuestionOnce(ViewerAction.DELETE) }

    private suspend fun TestScope.assertShowsNextQuestionOnce(action: ViewerAction) {
        addBasicNote("one", "1")
        addBasicNote("two", "2")
        val viewModel = ReviewerViewModel(SavedStateHandle()).also { viewModelStore.put("reviewer", it) }

        viewModel.eval
            .filter { it.startsWith("_showQuestion(") }
            .test {
                viewModel.onPageFinished(false)
                advanceUntilIdle()
                awaitItem()

                viewModel.executeAction(action)
                advanceUntilIdle()
                assertTrue(awaitItem().contains("two"))
                expectNoEvents()
            }
    }

    @Test
    fun `answering waits for the custom scheduler of the first card`() =
        runTest {
            val card = addBasicNote().firstCard()
            col.config.cardStateCustomizer = "await new Promise(resolve => setTimeout(resolve, 5000));"
            val viewModel = ReviewerViewModel(SavedStateHandle()).also { viewModelStore.put("reviewer", it) }

            viewModel.onShowAnswer()
            viewModel.answerCard(Rating.GOOD)
            viewModel.onPageFinished(false)
            advanceUntilIdle()
            assertFalse(viewModel.showingAnswer.value)
            assertEquals(0, col.getCard(card.id).reps)

            viewModel.onStateMutationCallback()
            advanceUntilIdle()
            assertEquals(1, col.getCard(card.id).reps)
        }

    @Test
    fun `restored answer can be graded after process death`() =
        runTest {
            val card = addBasicNote().firstCard()
            val savedStateHandle = SavedStateHandle(mapOf("showingAnswer" to true))
            val viewModel = ReviewerViewModel(savedStateHandle).also { viewModelStore.put("reviewer", it) }

            viewModel.onPageFinished(true)
            advanceUntilIdle()
            assertTrue(viewModel.showingAnswer.value)

            viewModel.answerCard(Rating.GOOD)
            advanceUntilIdle()
            assertEquals(1, col.getCard(card.id).reps)
        }

    @Test
    fun `restored answer waits for the custom scheduler after process death`() =
        runTest {
            val card = addBasicNote().firstCard()
            col.config.cardStateCustomizer = "await new Promise(resolve => setTimeout(resolve, 5000));"
            val savedStateHandle = SavedStateHandle(mapOf("showingAnswer" to true))
            val viewModel = ReviewerViewModel(savedStateHandle).also { viewModelStore.put("reviewer", it) }

            viewModel.statesMutationEvalFlow.test {
                viewModel.onPageFinished(true)
                advanceUntilIdle()
                assertTrue(viewModel.showingAnswer.value)
                assertTrue(awaitItem().contains(col.config.cardStateCustomizer))

                viewModel.answerCard(Rating.GOOD)
                advanceUntilIdle()
                assertEquals(0, col.getCard(card.id).reps)
                cancelAndIgnoreRemainingEvents()

                viewModel.onStateMutationCallback()
                advanceUntilIdle()
                assertEquals(1, col.getCard(card.id).reps)
            }
        }

    @Test
    fun `restoring answer with retained view model does not rerun custom scheduler`() =
        runTest {
            val card = addBasicNote().firstCard()
            col.config.cardStateCustomizer = "await new Promise(resolve => setTimeout(resolve, 5000));"
            val viewModel = ReviewerViewModel(SavedStateHandle()).also { viewModelStore.put("reviewer", it) }

            viewModel.statesMutationEvalFlow.test {
                viewModel.onPageFinished(false)
                advanceUntilIdle()
                awaitItem()
                viewModel.onStateMutationCallback()
                viewModel.onShowAnswer()
                advanceUntilIdle()
                assertTrue(viewModel.showingAnswer.value)

                viewModel.onPageFinished(true)
                advanceUntilIdle()
                expectNoEvents()
                assertTrue(viewModel.showingAnswer.value)
                cancelAndIgnoreRemainingEvents()

                viewModel.answerCard(Rating.GOOD)
                advanceUntilIdle()
                assertEquals(1, col.getCard(card.id).reps)
            }
        }

    @Test
    fun `preview mode edit action navigates to note editor for current card`() =
        runTest {
            val card = addBasicNote().firstCard()
            val viewModel =
                ReviewerViewModel(SavedStateHandle(mapOf(ReviewerFragment.ARG_PREVIEW_MODE to true)))
                    .also { viewModelStore.put("reviewer", it) }

            viewModel.navigateFlow.test {
                viewModel.onPageFinished(false)
                advanceUntilIdle()
                viewModel.executeAction(ViewerAction.EDIT)
                advanceUntilIdle()
                val destination = assertIs<NoteEditorDestination.EditNoteFromPreviewer>(awaitItem())
                assertEquals(card.id, destination.cardId)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `preview mode edit action on empty collection does not block actions mutex`() =
        runTest {
            val viewModel =
                ReviewerViewModel(SavedStateHandle(mapOf(ReviewerFragment.ARG_PREVIEW_MODE to true)))
                    .also { viewModelStore.put("reviewer", it) }

            viewModel.finishResultFlow.test {
                viewModel.onPageFinished(false)
                advanceUntilIdle()
                viewModel.executeAction(ViewerAction.EDIT)
                viewModel.executeAction(ViewerAction.EXIT)
                advanceUntilIdle()
                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `preview mode allows safe jump actions`() =
        runTest {
            val card = addBasicNote().firstCard()
            val deckId = col.decks.selected()
            val viewModel =
                ReviewerViewModel(SavedStateHandle(mapOf(ReviewerFragment.ARG_PREVIEW_MODE to true)))
                    .also { viewModelStore.put("reviewer", it) }

            viewModel.navigateFlow.test {
                viewModel.onPageFinished(false)
                advanceUntilIdle()

                viewModel.executeAction(ViewerAction.BROWSE)
                advanceUntilIdle()
                val browse = assertIs<BrowserDestination.ScrollToCard>(awaitItem())
                assertEquals(deckId, browse.deckId)
                assertEquals(card.id, browse.cardId)

                viewModel.executeAction(ViewerAction.STATISTICS)
                advanceUntilIdle()
                assertIs<StatisticsDestination>(awaitItem())

                viewModel.executeAction(ViewerAction.CARD_INFO)
                advanceUntilIdle()
                val cardInfo = assertIs<CardInfoDestination>(awaitItem())
                assertEquals(card.id, cardInfo.cardId)
                assertEquals(CardInfoDestination.EntryPoint.CURRENT_CARD_STUDY, cardInfo.entryPoint)

                viewModel.executeAction(ViewerAction.DECK_OPTIONS)
                advanceUntilIdle()
                val deckOptions = assertIs<DeckOptionsDestination>(awaitItem())
                assertEquals(deckId, deckOptions.deckId)

                viewModel.executeAction(ViewerAction.ADD_NOTE)
                advanceUntilIdle()
                assertIs<NoteEditorDestination.AddNoteFromReviewer>(awaitItem())

                expectNoEvents()
            }
        }

    @Test
    fun `preview mode card-dependent jump actions on empty collection do not block actions mutex`() =
        runTest {
            val viewModel =
                ReviewerViewModel(SavedStateHandle(mapOf(ReviewerFragment.ARG_PREVIEW_MODE to true)))
                    .also { viewModelStore.put("reviewer", it) }

            viewModel.finishResultFlow.test {
                viewModel.onPageFinished(false)
                advanceUntilIdle()
                viewModel.executeAction(ViewerAction.CARD_INFO)
                viewModel.executeAction(ViewerAction.DECK_OPTIONS)
                viewModel.executeAction(ViewerAction.BROWSE)
                viewModel.executeAction(ViewerAction.EXIT)
                advanceUntilIdle()
                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `preview mode blocks dangerous write actions without mutating collection`() =
        runTest {
            val card = addBasicNote("one", "1").firstCard()
            addBasicNote("two", "2")
            val initialNoteCount = col.noteCount()
            val initialQueue = col.getCard(card.id).queue
            val initialFlag = col.getCard(card.id).flag
            val viewModel =
                ReviewerViewModel(SavedStateHandle(mapOf(ReviewerFragment.ARG_PREVIEW_MODE to true)))
                    .also { viewModelStore.put("reviewer", it) }

            viewModel.onPageFinished(false)
            advanceUntilIdle()
            listOf(
                ViewerAction.DELETE,
                ViewerAction.UNDO,
                ViewerAction.REDO,
                ViewerAction.BURY_CARD,
                ViewerAction.BURY_NOTE,
                ViewerAction.SUSPEND_CARD,
                ViewerAction.SUSPEND_NOTE,
                ViewerAction.MARK,
                ViewerAction.FLAG_RED,
                ViewerAction.TAG,
                ViewerAction.RESCHEDULE_NOTE,
                ViewerAction.RESET_PROGRESS,
                ViewerAction.TOGGLE_WHITEBOARD,
                ViewerAction.RECORD_VOICE,
                ViewerAction.TOGGLE_AUTO_ADVANCE,
            ).forEach { viewModel.executeAction(it) }
            advanceUntilIdle()

            assertEquals(initialNoteCount, col.noteCount())
            assertEquals(initialQueue, col.getCard(card.id).queue)
            assertEquals(initialFlag, col.getCard(card.id).flag)
            assertFalse(col.getNote(card.nid).hasTag(col, "marked"))
        }

    @Test
    fun `template preview edit action finishes back to editor`() =
        runTest {
            val note = addBasicNote("front", "back")
            val args =
                com.ichi2.anki.previewer.TemplatePreviewerArguments(
                    notetypeFile = com.ichi2.anki.NotetypeFile(targetContext, note.notetype),
                    fields = note.fields,
                    tags = note.tags,
                    id = note.id,
                    ord = 0,
                    fillEmpty = false,
                )
            val viewModel =
                ReviewerViewModel(SavedStateHandle(mapOf(ReviewerFragment.ARG_TEMPLATE_PREVIEW to args)))
                    .also { viewModelStore.put("reviewer", it) }
            viewModel.finishResultFlow.test {
                viewModel.onPageFinished(false)
                advanceUntilIdle()
                viewModel.executeAction(ViewerAction.EDIT)
                advanceUntilIdle()
                assertEquals(ReviewerFragment.RESULT_DEFAULT, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `template preview card info opens persisted card for saved note`() =
        runTest {
            val note = addBasicNote("front", "back")
            val persistedCardId = note.firstCard().id
            val args =
                com.ichi2.anki.previewer.TemplatePreviewerArguments(
                    notetypeFile = com.ichi2.anki.NotetypeFile(targetContext, note.notetype),
                    fields = note.fields,
                    tags = note.tags,
                    id = note.id,
                    ord = 0,
                    fillEmpty = false,
                )
            val viewModel =
                ReviewerViewModel(SavedStateHandle(mapOf(ReviewerFragment.ARG_TEMPLATE_PREVIEW to args)))
                    .also { viewModelStore.put("reviewer", it) }
            viewModel.navigateFlow.test {
                viewModel.onPageFinished(false)
                advanceUntilIdle()
                viewModel.executeAction(ViewerAction.CARD_INFO)
                advanceUntilIdle()
                val destination = assertIs<CardInfoDestination>(awaitItem())
                assertEquals(persistedCardId, destination.cardId)
                assertEquals(CardInfoDestination.EntryPoint.CURRENT_CARD_STUDY, destination.entryPoint)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `template preview card info emits no card feedback for unsaved note`() =
        runTest {
            val note = addBasicNote("front", "back")
            val args =
                com.ichi2.anki.previewer.TemplatePreviewerArguments(
                    notetypeFile = com.ichi2.anki.NotetypeFile(targetContext, note.notetype),
                    fields = note.fields,
                    tags = note.tags,
                    id = 0L,
                    ord = 0,
                    fillEmpty = false,
                )
            val viewModel =
                ReviewerViewModel(SavedStateHandle(mapOf(ReviewerFragment.ARG_TEMPLATE_PREVIEW to args)))
                    .also { viewModelStore.put("reviewer", it) }
            viewModel.actionFeedbackFlow.test {
                viewModel.onPageFinished(false)
                advanceUntilIdle()
                viewModel.executeAction(ViewerAction.CARD_INFO)
                advanceUntilIdle()
                assertEquals(com.ichi2.anki.CollectionManager.TR.cardStatsNoCardClean(), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }
}
