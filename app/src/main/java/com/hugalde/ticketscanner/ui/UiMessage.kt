package com.hugalde.ticketscanner.ui

/**
 * One-off messages shown to the user. The ViewModel emits these plain values and the screen maps them
 * to translated text, so the ViewModel needs no Android Context and its tests stay on the JVM.
 */
enum class UiMessage {
    NoTextFound,
    CouldNotRead,
    ScannerUnavailable,
    EnterStore,
    InvalidTotal,
    InvalidTax,
    InvalidDate,
}
