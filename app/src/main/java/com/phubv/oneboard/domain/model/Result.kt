package com.phubv.oneboard.domain.model

/** Project result type (architecture.md §2 rule 3). No exception crosses a layer. */
sealed interface Result<out T, out E> {
    data class Ok<out T>(val value: T) : Result<T, Nothing>
    data class Err<out E>(val error: E) : Result<Nothing, E>
}

inline fun <T, E, R> Result<T, E>.map(transform: (T) -> R): Result<R, E> = when (this) {
    is Result.Ok -> Result.Ok(transform(value))
    is Result.Err -> this
}

fun <T, E> Result<T, E>.getOrNull(): T? = (this as? Result.Ok)?.value

fun <T, E> Result<T, E>.errorOrNull(): E? = (this as? Result.Err)?.error
