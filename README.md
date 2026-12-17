# Ticket Scanner

[![CI](https://github.com/h-ugalde/ticket-scanner-android/actions/workflows/ci.yml/badge.svg)](https://github.com/h-ugalde/ticket-scanner-android/actions/workflows/ci.yml)
![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

An Android app that turns a photo of a store ticket into a tracked expense, **entirely on the phone**. Scan a ticket and the app reads the store, date, total and IVA. You correct anything it misread, and it saves the expense to a local database and keeps a running total for the month.

The interface is available in **English and Spanish** and follows the phone's language.

<!-- Demo: add a GIF at docs/demo.gif and uncomment the next line.
![Demo of scanning a ticket](docs/demo.gif)
-->

## Contents

- [Why on-device](#why-on-device)
- [Features](#features)
- [How it works](#how-it-works)
- [The receipt parser](#the-receipt-parser)
- [Architecture](#architecture)
- [Tech stack](#tech-stack)
- [Getting started](#getting-started)
- [Testing](#testing)
- [Project structure](#project-structure)
- [Privacy](#privacy)
- [Limitations](#limitations)
- [Roadmap](#roadmap)
- [Troubleshooting](#troubleshooting)
- [License](#license)

## Why on-device

A pile of receipts shows where you shop, when, and what you buy. Most expense apps upload that to a server to read it. This app does the reading with an on-device machine learning model, so:

- It works with no connection.
- It has **no `INTERNET` permission**. The app cannot send your tickets anywhere.
- There is no account, no backend and no running cost.

## Features

- Scan a ticket with Google's document scanner (edge detection, crop and enhance), or import a photo from the gallery.
- On-device text recognition for Latin script, including Spanish accents and ñ.
- Automatic extraction of **store, date, total and IVA** from Mexican retail tickets.
- A confirmation form for every scan: OCR is never perfect, so nothing is saved until you check it.
- Add, edit and delete expenses by hand, with no scan needed.
- A running **total for the current month**.
- English and Spanish interface.
- Input validation with clear messages (empty store, invalid total, malformed IVA or date).

## How it works

```mermaid
flowchart LR
    A[Document scanner<br/>crop + enhance] --> B[ML Kit text recognition<br/>on-device OCR]
    B --> C[ReceiptParser<br/>pure Kotlin heuristics]
    C --> D[Edit form<br/>you confirm]
    D --> E[(Room database)]
    E --> F[Expense list + monthly total]
```

1. **Scan.** The ML Kit Document Scanner returns a cleaned-up image of the ticket.
2. **Read.** The ML Kit Latin text recognizer turns the image into text. Its model is bundled in the APK.
3. **Parse.** `ReceiptParser` finds the store, date, total and IVA in that text.
4. **Confirm.** The result opens in an editable form. You fix anything wrong, then press Save.
5. **Store.** The expense is saved in a Room (SQLite) database. Money is stored as whole cents in a `Long`, so there are no floating point rounding errors.

## The receipt parser

`ReceiptParser` is the core of the app. OCR text from a ticket is noisy: columns collapse, amounts land on the wrong line, and digits get misread. So the parser uses tolerant rules instead of a strict grammar, and returns `null` for anything it cannot find with confidence. The form then asks you to fill the gap.

Given this OCR text:

```
OXXO TLALNEPANTLA CENTRO
R.F.C. ABC010101XYZ
FECHA: 12/12/2026 14:32
COCA COLA 600ML      18.00
SABRITAS ORIGINAL    19.50
SUBTOTAL             32.33
IVA 16%               5.17
TOTAL                37.50
EFECTIVO             50.00
CAMBIO               12.50
```

it produces:

| Field | Value |
| --- | --- |
| Store | Oxxo Tlalnepantla Centro |
| Date | 2026-12-12 |
| Total | $37.50 |
| IVA | $5.17 |

### Rules

| Field | How it is found |
| --- | --- |
| **Total** | The largest amount on a line containing `TOTAL`, skipping `SUBTOTAL` and lines about IVA, tax, discounts or change. If OCR puts the amount on the next line, that line is used. With no `TOTAL` line at all, it falls back to the largest amount that is not cash handed over, change or tax. |
| **IVA** | The amount on a line with `IVA`, `IMPUESTO` or `TAX`, only if it is smaller than the total. Percentages such as `16%` or `16.00%` are removed first so they are never read as money. |
| **Date** | `12/12/2026`, `12-12-26`, `2026-12-12`, `12-DIC-2026` and `15 de diciembre de 2026`. Day comes first, as in Mexico. The first date in the text wins. Impossible dates, future dates and misread years are rejected. |
| **Store** | The first of the top 8 lines that looks like a name: at least 3 letters, mostly letters, no amount or date, and not an RFC, address, folio or "ticket" line. ALL CAPS is converted to Title Case. |

Amounts require two decimals (`37.50`), so quantities like `3 PZAS` and rates like `16%` can never be mistaken for money.

The parser is plain Kotlin with no Android dependencies, which is why it can be tested thoroughly on the JVM in milliseconds.

## Architecture

The app follows MVVM with unidirectional data flow.

```mermaid
flowchart TB
    subgraph UI
        S[TicketsApp<br/>Compose screens]
    end
    subgraph ViewModel
        VM[TicketsViewModel<br/>StateFlow of TicketsUiState]
    end
    subgraph Domain
        P[ReceiptParser]
    end
    subgraph Data
        R[ExpenseRepository]
        DB[(Room)]
        O[OcrEngine]
        ML[ML Kit]
    end
    S -- events --> VM
    VM -- state --> S
    VM --> P
    VM --> R --> DB
    VM --> O --> ML
```

Key decisions:

- **Interfaces at the edges.** The ViewModel depends on `ExpenseRepository` and `OcrEngine`, not on Room or ML Kit. In tests they are replaced with fakes, so the ViewModel is tested on the JVM with no device or emulator.
- **State is one immutable object.** `TicketsUiState` combines the Room expense flow with local UI state (the open form, the scanning spinner, a message) using `combine`, so the UI is always a function of a single state.
- **Messages are values, not strings.** The ViewModel emits a `UiMessage` enum and the screen maps it to a translated string. That keeps the ViewModel free of `Context` and makes localization testable.
- **Money as cents.** Totals are `Long` cents everywhere. Text only appears at the edges: parsing user input and formatting for display.
- **Text fields stay text.** The form keeps what the user typed as strings and validates on save, so half-typed numbers never fight the keyboard.
- **Saved data is minimal.** Each expense stores the fields you confirmed plus the recognized text, so a ticket can be re-checked later. The image itself is not stored by the app.

## Tech stack

| Area | Choice |
| --- | --- |
| Language | Kotlin 2.0 |
| UI | Jetpack Compose, Material 3 |
| Architecture | MVVM, `ViewModel`, `StateFlow`, coroutines |
| Database | Room (SQLite) with KSP |
| On-device ML | ML Kit Text Recognition (bundled model), ML Kit Document Scanner |
| Build | Gradle (Kotlin DSL), Android Gradle Plugin 8.7 |
| Tests | JUnit 4, `kotlinx-coroutines-test` |
| CI | GitHub Actions |
| Min / target SDK | 26 (Android 8.0) / 35 |

## Getting started

### Requirements

- Android Studio Ladybug (2024.2) or newer
- JDK 17 (the one bundled with Android Studio works)
- A phone or emulator with **Google Play services**. The document scanner needs it. Use an emulator image marked "Google Play".

### Run

```bash
git clone https://github.com/h-ugalde/ticket-scanner-android.git
cd ticket-scanner-android
```

1. Open the folder in Android Studio and wait for Gradle to sync.
2. Choose a device and press **Run** on the `app` configuration.
3. Tap **Scan ticket**, photograph a ticket, check the form, and save.

### Command line

```bash
./gradlew assembleDebug          # build a debug APK
./gradlew installDebug           # install it on a connected device
./gradlew testDebugUnitTest      # run the unit tests
```

On Windows use `gradlew.bat` instead of `./gradlew`.

## Testing

The unit tests run on the JVM and need no device:

| Suite | What it covers |
| --- | --- |
| `ReceiptParserTest` | Realistic ticket text, amounts on the next line, `SUBTOTAL` and item counts not mistaken for the total, the no-`TOTAL` fallback, every date format, implausible dates, store detection, IVA sanity checks, and empty input |
| `MoneyTest` | Parsing typed amounts, rejecting malformed ones, and formatting cents for input and display |
| `TicketsViewModelTest` | Scan to prefilled form, save, edit in place, delete, monthly total across months, every validation message, empty OCR result, and OCR failure. It uses a fake OCR engine and an in-memory repository |

Run them with `./gradlew testDebugUnitTest`. CI runs the same tests and builds the debug APK on every push.

## Project structure

```
app/src/main/java/com/hugalde/ticketscanner/
├── parser/     ReceiptParser and money helpers (pure Kotlin)
├── data/       Room entity, DAO, database, repository
├── ocr/        OcrEngine interface and the ML Kit implementation
├── ui/         TicketsViewModel, UiMessage and the Compose screens
└── MainActivity.kt    connects the scanner, database and ViewModel
app/src/main/res/
├── values/     English strings
└── values-es/  Spanish strings
app/src/test/   parser, money and ViewModel tests
```

## Privacy

- The manifest declares **no `INTERNET` permission**.
- Text recognition runs on the device with a model that ships inside the app.
- Expenses are stored in the app's private Room database. Android's cloud backup is turned off for the app (`allowBackup="false"`).
- The document scanner screen is provided by Google Play services. The scanner returns the ticket image as a temporary file, and the app saves only the recognized text and the fields you confirm.

## Limitations

- The parser is tuned for typical Mexican retail tickets. Unusual layouts, faded thermal paper and heavy creases can still produce wrong fields, which is why every scan goes through the edit form.
- Dates are entered as `YYYY-MM-DD` in the form (there is no date picker yet).
- Amounts use a dot as the decimal separator, as printed on Mexican tickets.
- Currency is assumed to be Mexican pesos (MXN).
- The scanner needs Google Play services, so devices without it cannot scan. Manual entry still works.

## Roadmap

- Categories and a monthly chart
- Date picker in the form
- CSV export
- Test the parser against a larger set of real tickets and measure its accuracy
- Search and filter the expense list
- Optional on-device language model for harder tickets, on devices that support it

## Troubleshooting

| Problem | What to try |
| --- | --- |
| "The scanner isn't available on this device" | Use a device or emulator image with Google Play services and update Play services. |
| Gradle sync fails with a JDK error | In Android Studio, set Gradle JDK to 17 under Settings → Build Tools → Gradle. |
| Wrong total or store | Edit it in the form before saving. For better results, scan on a flat surface in good light and fill the frame with the ticket. |
| Spanish text looks wrong in the app | The interface follows the phone's language. Change it under system Settings → Languages. |

## License

Released under the [MIT License](LICENSE).
