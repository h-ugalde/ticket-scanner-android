package com.hugalde.ticketscanner.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hugalde.ticketscanner.data.Expense
import com.hugalde.ticketscanner.data.ExpenseRepository
import com.hugalde.ticketscanner.ocr.OcrEngine
import com.hugalde.ticketscanner.parser.ParsedReceipt
import com.hugalde.ticketscanner.parser.ReceiptParser
import com.hugalde.ticketscanner.parser.centsToInput
import com.hugalde.ticketscanner.parser.parseAmountToCents
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/** The expense form. Fields are text so the user can type freely; they are validated on save. */
data class Draft(
    val id: Long = 0,
    val createdAt: Long = 0,
    val merchant: String = "",
    val dateText: String = "",
    val totalText: String = "",
    val taxText: String = "",
    val rawText: String = "",
) {
    companion object {
        fun blank(today: LocalDate) = Draft(dateText = today.toString())

        fun fromParsed(parsed: ParsedReceipt, rawText: String, today: LocalDate) = Draft(
            merchant = parsed.merchant.orEmpty(),
            dateText = (parsed.date ?: today).toString(),
            totalText = parsed.totalCents?.let(::centsToInput).orEmpty(),
            taxText = parsed.taxCents?.let(::centsToInput).orEmpty(),
            rawText = rawText,
        )

        fun fromExpense(expense: Expense) = Draft(
            id = expense.id,
            createdAt = expense.createdAt,
            merchant = expense.merchant,
            dateText = expense.date.toString(),
            totalText = centsToInput(expense.totalCents),
            taxText = expense.taxCents?.let(::centsToInput).orEmpty(),
            rawText = expense.rawText,
        )
    }
}

data class TicketsUiState(
    val expenses: List<Expense> = emptyList(),
    val draft: Draft? = null,
    val isScanning: Boolean = false,
    val message: UiMessage? = null,
    val monthTotalCents: Long = 0,
)

class TicketsViewModel(
    private val repository: ExpenseRepository,
    private val ocr: OcrEngine,
    private val today: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {

    private data class Local(val draft: Draft? = null, val isScanning: Boolean = false, val message: UiMessage? = null)

    private val local = MutableStateFlow(Local())

    val state: StateFlow<TicketsUiState> = combine(repository.expenses, local) { expenses, localState ->
        TicketsUiState(
            expenses = expenses,
            draft = localState.draft,
            isScanning = localState.isScanning,
            message = localState.message,
            monthTotalCents = monthTotal(expenses),
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, TicketsUiState())

    private fun monthTotal(expenses: List<Expense>): Long {
        val month = YearMonth.from(today())
        return expenses.filter { YearMonth.from(it.date) == month }.sumOf { it.totalCents }
    }

    /** Called with the image the document scanner (or gallery import) produced. */
    fun onImageScanned(imageUri: String) {
        local.update { it.copy(isScanning = true, message = null) }
        viewModelScope.launch {
            try {
                val text = ocr.recognize(imageUri)
                if (text.isBlank()) {
                    local.update { it.copy(isScanning = false, message = UiMessage.NoTextFound) }
                    return@launch
                }
                val draft = Draft.fromParsed(ReceiptParser.parse(text, today()), text, today())
                local.update { it.copy(isScanning = false, draft = draft) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(isScanning = false, message = UiMessage.CouldNotRead) }
            }
        }
    }

    fun reportError(message: UiMessage) = local.update { it.copy(message = message) }

    fun startManualEntry() = local.update { it.copy(draft = Draft.blank(today())) }

    fun edit(expense: Expense) = local.update { it.copy(draft = Draft.fromExpense(expense)) }

    fun onDraftChange(draft: Draft) = local.update { it.copy(draft = draft) }

    fun discardDraft() = local.update { it.copy(draft = null) }

    fun dismissMessage() = local.update { it.copy(message = null) }

    fun saveDraft() {
        val draft = local.value.draft ?: return
        val merchant = draft.merchant.trim()
        val total = parseAmountToCents(draft.totalText)
        val tax = parseAmountToCents(draft.taxText)
        val date = runCatching { LocalDate.parse(draft.dateText.trim()) }.getOrNull()

        if (merchant.isEmpty()) return reportError(UiMessage.EnterStore)
        if (total == null || total <= 0) return reportError(UiMessage.InvalidTotal)
        if (draft.taxText.isNotBlank() && tax == null) return reportError(UiMessage.InvalidTax)
        if (date == null) return reportError(UiMessage.InvalidDate)

        viewModelScope.launch {
            repository.save(
                Expense(
                    id = draft.id,
                    merchant = merchant,
                    epochDay = date.toEpochDay(),
                    totalCents = total,
                    taxCents = tax,
                    rawText = draft.rawText,
                    createdAt = if (draft.createdAt == 0L) System.currentTimeMillis() else draft.createdAt,
                ),
            )
            local.update { it.copy(draft = null) }
        }
    }

    fun deleteDraftExpense() {
        val draft = local.value.draft ?: return
        if (draft.id == 0L) return discardDraft()
        val expense = state.value.expenses.firstOrNull { it.id == draft.id } ?: return discardDraft()
        viewModelScope.launch {
            repository.delete(expense)
            local.update { it.copy(draft = null) }
        }
    }

    companion object {
        fun factory(repository: ExpenseRepository, ocr: OcrEngine): ViewModelProvider.Factory = viewModelFactory {
            initializer { TicketsViewModel(repository, ocr) }
        }
    }
}
