# Comprehensive App Enhancement & Refactoring Plan

We will implement all requested architectural, security, performance, and UX enhancements for the **Mattaatta** Android application.

## User Review Required

> [!IMPORTANT]
> This plan introduces a robust Repository layer, WorkManager background task execution for scheduled messages, EncryptedSharedPreferences for enhanced security, Snackbar feedback, and performance optimizations (`LazyColumn` keys).

## Proposed Changes

### Repository & Architecture
#### [NEW] [ClientRepository.kt](file:///C:/Users/abdal/AndroidStudioProjects/quero-construir-dois-aplicativos-um/app/android-kotlin/app/src/main/java/com/mattaatta/repository/ClientRepository.kt)
- Encapsulates client and payment persistence using Room (`ClientDao`).

#### [NEW] [MessageRepository.kt](file:///C:/Users/abdal/AndroidStudioProjects/quero-construir-dois-aplicativos-um/app/android-kotlin/app/src/main/java/com/mattaatta/repository/MessageRepository.kt)
- Encapsulates message persistence using Room (`MessageDao`).

#### [MODIFY] [MainViewModel.kt](file:///C:/Users/abdal/AndroidStudioProjects/quero-construir-dois-aplicativos-um/app/android-kotlin/app/src/main/java/com/mattaatta/viewmodel/MainViewModel.kt)
- Refactor to delegate database operations to repositories.

### Background Scheduling
#### [NEW] [ScheduledMessageWorker.kt](file:///C:/Users/abdal/AndroidStudioProjects/quero-construir-dois-aplicativos-um/app/android-kotlin/app/src/main/java/com/mattaatta/worker/ScheduledMessageWorker.kt)
- WorkManager CoroutineWorker to execute scheduled messages in the background even when app is closed.

#### [MODIFY] [build.gradle.kts](file:///C:/Users/abdal/AndroidStudioProjects/quero-construir-dois-aplicativos-um/app/android-kotlin/app/build.gradle.kts)
- Add `androidx.work:work-runtime-ktx` dependency.

### UI / UX & Performance
#### [MODIFY] [MessagesScreen.kt](file:///C:/Users/abdal/AndroidStudioProjects/quero-construir-dois-aplicativos-um/app/android-kotlin/app/src/main/java/com/mattaatta/ui/screens/MessagesScreen.kt)
- Add `key = { ... }` to all `LazyColumn` items for smooth 60fps scrolling.
- Integrate `SnackbarHostState` for immediate visual feedback on message actions.

#### [MODIFY] [ClientsScreen.kt](file:///C:/Users/abdal/AndroidStudioProjects/quero-construir-dois-aplicativos-um/app/android-kotlin/app/src/main/java/com/mattaatta/ui/screens/ClientsScreen.kt)
- Add `key = { ... }` to `LazyColumn` items and phone number format validation helper (+258...).

### Security
#### [MODIFY] [MainViewModel.kt](file:///C:/Users/abdal/AndroidStudioProjects/quero-construir-dois-aplicativos-um/app/android-kotlin/app/src/main/java/com/mattaatta/viewmodel/MainViewModel.kt)
- Use `EncryptedSharedPreferences` for secure preference storage.

## Verification Plan

### Automated Tests
- Run `./gradlew assembleDebug` to verify compilation and build success.

### Manual Verification
- Verify app launch, biometric unlock, message creation and scheduling via WorkManager, snackbar feedback, and smooth scrolling.
