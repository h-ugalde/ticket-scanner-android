package com.hugalde.ticketscanner.data

import kotlinx.coroutines.flow.Flow

interface ExpenseRepository {
    val expenses: Flow<List<Expense>>

    /** Inserts when `id == 0`, updates otherwise. */
    suspend fun save(expense: Expense)

    suspend fun delete(expense: Expense)
}

class RoomExpenseRepository(private val dao: ExpenseDao) : ExpenseRepository {
    override val expenses: Flow<List<Expense>> = dao.observeAll()

    override suspend fun save(expense: Expense) {
        if (expense.id == 0L) dao.insert(expense) else dao.update(expense)
    }

    override suspend fun delete(expense: Expense) = dao.delete(expense)
}
