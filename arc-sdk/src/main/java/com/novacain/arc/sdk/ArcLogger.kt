package com.novacain.arc.sdk

interface ArcLogger {
    fun d(message: String)
    fun i(message: String)
    fun w(message: String, error: Throwable? = null)
    fun e(message: String, error: Throwable? = null)
}
