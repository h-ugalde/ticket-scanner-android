package com.hugalde.ticketscanner.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDate

@Entity(tableName = "expenses")
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val merchant: String,
    /** Days since 1970-01-01. Stored as a number so Room needs no type converters. */
    val epochDay: Long,
    val totalCents: Long,
    val taxCents: Long? = null,
    /** The text the OCR read, kept so the ticket can be re-checked or re-parsed later. */
    val rawText: String = "",
    val createdAt: Long = 0,
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(epochDay)
}
