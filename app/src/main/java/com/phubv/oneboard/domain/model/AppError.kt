package com.phubv.oneboard.domain.model

/** Error model of architecture.md §2.3. Each maps to one string key and one action in `ui/common`. */
sealed interface AppError {
    // engine
    data object EngineUnavailable : AppError
    data object InvalidPosition : AppError
    data class IllegalMove(val index: Int) : AppError
    data class EngineFailure(val code: String) : AppError
    data object SearchCancelled : AppError
    data object StrongEvalUnavailable : AppError
    data object NotEnoughStorage : AppError

    // puzzles
    data object PuzzleImportFailed : AppError
    data object NoPuzzleAvailable : AppError

    // carried over from OneScreen
    data object Offline : AppError
    data object Timeout : AppError
    data object RateLimited : AppError
    data object ApiKeyMissing : AppError
    data object ApiKeyRejected : AppError
    data object StreamUnavailable : AppError
    data object PermissionDenied : AppError
    data object PermissionPermanentlyDenied : AppError
    data object ScanFailed : AppError
    data object FileUnreadable : AppError
    data class Service(val code: Int?) : AppError
    data object Unknown : AppError
}
