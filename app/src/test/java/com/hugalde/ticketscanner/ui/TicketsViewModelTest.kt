package com.hugalde.ticketscanner.ui

import com.hugalde.ticketscanner.data.Expense
import com.hugalde.ticketscanner.data.ExpenseRepository
import com.hugalde.ticketscanner.ocr.OcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

private val TODAY = LocalDate.of(2026, 12, 17)

private const val TICKET = """
OXXO TLALNEPANTLA CENTRO
FECHA: 12/12/2026 14:32
COCA COLA 600ML      18.00
SABRITAS ORIGINAL    19.50
IVA 16%               5.17
TOTAL                37.50
"""

private class FakeRepository : ExpenseRepository {
    val items = MutableStateFlow<List<Expense>>(emptyList())
    private var nextId = 1L

    override val expenses = items

    override suspend fun save(expense: Expense) {
        items.value = if (expense.id == 0L) {
            items.value + expense.copy(id = nextId++)
        } else {
            items.value.map { if (it.id == expense.id) expense else it }
        }
    }

    override suspend fun delete(expense: Expense) {
        items.value = items.value.filterNot { it.id == expense.id }
    }
}

private class FakeOcr(var text: String = TICKET, var failure: Exception? = null) : OcrEngine {
    override suspend fun recognize(imageUri: String): String {
        failure?.let { throw it }
        return text
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class TicketsViewModelTest {

    private lateinit var repository: FakeRepository
    private lateinit var ocr: FakeOcr
    private lateinit var viewModel: TicketsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        repository = FakeRepository()
        ocr = FakeOcr()
        viewModel = TicketsViewModel(repository, ocr) { TODAY }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `scanning a ticket opens a prefilled draft`() {
        viewModel.onImageScanned("file:///ticket.jpg")

        val state = viewModel.state.value
        assertEquals(false, state.isScanning)
        val draft = state.draft
        assertNotNull(draft)
        assertEquals("Oxxo Tlalnepantla Centro", draft!!.merchant)
        assertEquals("2026-12-12", draft.dateText)
        assertEquals("37.50", draft.totalText)
        assertEquals("5.17", draft.taxText)
    }

    @Test
    fun `saving the draft stores the expense and closes the form`() {
        viewModel.onImageScanned("file:///ticket.jpg")

        viewModel.saveDraft()

        val state = viewModel.state.value
        assertNull(state.draft)
        assertEquals(1, state.expenses.size)
        val saved = state.expenses.single()
        assertEquals("Oxxo Tlalnepantla Centro", saved.merchant)
        assertEquals(3750L, saved.totalCents)
        assertEquals(517L, saved.taxCents)
        assertEquals(LocalDate.of(2026, 12, 12), saved.date)
        assertEquals(3750L, state.monthTotalCents)
    }

    @Test
    fun `month total only counts the current month`() {
        viewModel.startManualEntry()
        viewModel.onDraftChange(viewModel.state.value.draft!!.copy(merchant = "Old", dateText = "2026-11-30", totalText = "100"))
        viewModel.saveDraft()
        viewModel.startManualEntry()
        viewModel.onDraftChange(viewModel.state.value.draft!!.copy(merchant = "New", totalText = "25.50"))
        viewModel.saveDraft()

        assertEquals(2, viewModel.state.value.expenses.size)
        assertEquals(2550L, viewModel.state.value.monthTotalCents)
    }

    @Test
    fun `invalid form data is reported and nothing is saved`() {
        viewModel.startManualEntry()

        viewModel.saveDraft() // no store name
        assertEquals(UiMessage.EnterStore, viewModel.state.value.message)

        viewModel.onDraftChange(viewModel.state.value.draft!!.copy(merchant = "Tienda", totalText = "abc"))
        viewModel.saveDraft()
        assertEquals(UiMessage.InvalidTotal, viewModel.state.value.message)

        viewModel.onDraftChange(viewModel.state.value.draft!!.copy(totalText = "10", dateText = "17/12/2026"))
        viewModel.saveDraft()
        assertEquals(UiMessage.InvalidDate, viewModel.state.value.message)

        assertTrue(viewModel.state.value.expenses.isEmpty())
        assertNotNull(viewModel.state.value.draft)
    }

    @Test
    fun `editing updates the existing expense instead of adding another`() {
        viewModel.onImageScanned("file:///ticket.jpg")
        viewModel.saveDraft()
        val saved = viewModel.state.value.expenses.single()

        viewModel.edit(saved)
        viewModel.onDraftChange(viewModel.state.value.draft!!.copy(totalText = "40.00"))
        viewModel.saveDraft()

        val expenses = viewModel.state.value.expenses
        assertEquals(1, expenses.size)
        assertEquals(4000L, expenses.single().totalCents)
        assertEquals(saved.createdAt, expenses.single().createdAt)
    }

    @Test
    fun `deleting from the edit form removes the expense`() {
        viewModel.onImageScanned("file:///ticket.jpg")
        viewModel.saveDraft()

        viewModel.edit(viewModel.state.value.expenses.single())
        viewModel.deleteDraftExpense()

        assertTrue(viewModel.state.value.expenses.isEmpty())
        assertNull(viewModel.state.value.draft)
    }

    @Test
    fun `an image with no text reports a message and opens no draft`() {
        ocr.text = "   "

        viewModel.onImageScanned("file:///blank.jpg")

        val state = viewModel.state.value
        assertNull(state.draft)
        assertEquals(false, state.isScanning)
        assertEquals(UiMessage.NoTextFound, state.message)
    }

    @Test
    fun `an OCR failure reports a message and stops the spinner`() {
        ocr.failure = RuntimeException("boom")

        viewModel.onImageScanned("file:///bad.jpg")

        val state = viewModel.state.value
        assertEquals(UiMessage.CouldNotRead, state.message)
        assertEquals(false, state.isScanning)
        assertNull(state.draft)
    }

    @Test
    fun `a malformed IVA is reported, an empty one is allowed`() {
        viewModel.startManualEntry()
        viewModel.onDraftChange(viewModel.state.value.draft!!.copy(merchant = "Tienda", totalText = "10", taxText = "1,6x"))

        viewModel.saveDraft()
        assertEquals(UiMessage.InvalidTax, viewModel.state.value.message)
        assertTrue(viewModel.state.value.expenses.isEmpty())

        viewModel.onDraftChange(viewModel.state.value.draft!!.copy(taxText = ""))
        viewModel.saveDraft()
        assertNull(viewModel.state.value.expenses.single().taxCents)
    }

    @Test
    fun `cancel discards the draft`() {
        viewModel.startManualEntry()
        viewModel.discardDraft()
        assertNull(viewModel.state.value.draft)
    }
}
