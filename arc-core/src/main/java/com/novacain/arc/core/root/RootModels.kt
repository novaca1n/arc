package com.novacain.arc.core.root

enum class RootCause {
    NO_SU,
    DENIED,
    NO_ANSWER,
    TIMEOUT,
    FLAG_UNSUPPORTED,
    COMMAND_FAILED,
}

sealed interface RootResult {
    data class Ok(val rc: Int, val out: String) : RootResult
    data class Fail(val cause: RootCause, val detail: String) : RootResult
}

fun RootResult.succeeded(): Boolean = this is RootResult.Ok && rc == 0
