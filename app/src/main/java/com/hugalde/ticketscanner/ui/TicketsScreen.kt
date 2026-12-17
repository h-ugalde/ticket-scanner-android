package com.hugalde.ticketscanner.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hugalde.ticketscanner.R
import com.hugalde.ticketscanner.data.Expense
import com.hugalde.ticketscanner.parser.formatPesos

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TicketsApp(viewModel: TicketsViewModel, onScan: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val draft = state.draft

    val messageText = state.message?.let { stringResource(it.toStringRes()) }
    LaunchedEffect(state.message) {
        messageText?.let {
            snackbar.showSnackbar(it)
            viewModel.dismissMessage()
        }
    }
    BackHandler(enabled = draft != null) { viewModel.discardDraft() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            when {
                                draft == null -> R.string.app_name
                                draft.id == 0L -> R.string.title_new_expense
                                else -> R.string.title_edit_expense
                            },
                        ),
                    )
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (draft == null) {
                ExtendedFloatingActionButton(onClick = onScan) { Text(stringResource(R.string.scan_ticket)) }
            }
        },
    ) { inner ->
        if (draft == null) {
            ExpenseList(
                state = state,
                onEdit = viewModel::edit,
                onAddManually = viewModel::startManualEntry,
                modifier = Modifier.padding(inner),
            )
        } else {
            ExpenseForm(
                draft = draft,
                onChange = viewModel::onDraftChange,
                onSave = viewModel::saveDraft,
                onCancel = viewModel::discardDraft,
                onDelete = viewModel::deleteDraftExpense,
                modifier = Modifier.padding(inner),
            )
        }
    }
}

@Composable
private fun ExpenseList(
    state: TicketsUiState,
    onEdit: (Expense) -> Unit,
    onAddManually: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        if (state.isScanning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        Card(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(stringResource(R.string.this_month), style = MaterialTheme.typography.labelLarge)
                Text(formatPesos(state.monthTotalCents), style = MaterialTheme.typography.headlineMedium)
                TextButton(onClick = onAddManually) { Text(stringResource(R.string.add_manually)) }
            }
        }

        if (state.expenses.isEmpty()) {
            Text(
                stringResource(R.string.empty_state),
                modifier = Modifier.padding(16.dp),
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.expenses, key = { it.id }) { ExpenseRow(it, onEdit) }
            }
        }
    }
}

@Composable
private fun ExpenseRow(expense: Expense, onEdit: (Expense) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable { onEdit(expense) }) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(expense.merchant, fontWeight = FontWeight.Bold)
                Text(expense.date.toString(), style = MaterialTheme.typography.bodySmall)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(formatPesos(expense.totalCents), fontWeight = FontWeight.Bold)
                expense.taxCents?.let { Text(stringResource(R.string.tax_amount, formatPesos(it)), style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
private fun ExpenseForm(
    draft: Draft,
    onChange: (Draft) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (draft.rawText.isNotBlank() && draft.id == 0L) {
            Text(stringResource(R.string.form_hint))
        }
        OutlinedTextField(
            value = draft.merchant,
            onValueChange = { onChange(draft.copy(merchant = it)) },
            label = { Text(stringResource(R.string.label_store)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = draft.dateText,
            onValueChange = { onChange(draft.copy(dateText = it)) },
            label = { Text(stringResource(R.string.label_date)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = draft.totalText,
            onValueChange = { onChange(draft.copy(totalText = it)) },
            label = { Text(stringResource(R.string.label_total)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = draft.taxText,
            onValueChange = { onChange(draft.copy(taxText = it)) },
            label = { Text(stringResource(R.string.label_tax)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onSave) { Text(stringResource(R.string.save)) }
            OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            if (draft.id != 0L) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete)) }
        }

        if (draft.rawText.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(stringResource(R.string.recognized_text), style = MaterialTheme.typography.labelLarge)
                    Text(draft.rawText, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

private fun UiMessage.toStringRes(): Int = when (this) {
    UiMessage.NoTextFound -> R.string.msg_no_text
    UiMessage.CouldNotRead -> R.string.msg_could_not_read
    UiMessage.ScannerUnavailable -> R.string.msg_scanner_unavailable
    UiMessage.EnterStore -> R.string.msg_enter_store
    UiMessage.InvalidTotal -> R.string.msg_invalid_total
    UiMessage.InvalidTax -> R.string.msg_invalid_tax
    UiMessage.InvalidDate -> R.string.msg_invalid_date
}
