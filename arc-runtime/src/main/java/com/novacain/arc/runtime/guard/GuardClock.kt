package com.novacain.arc.runtime.guard

interface GuardClock {
    fun currentTimeMillis(): Long
    fun elapsedRealtimeMillis(): Long
}

object SystemGuardClock : GuardClock {
    override fun currentTimeMillis(): Long = System.currentTimeMillis()
    override fun elapsedRealtimeMillis(): Long = android.os.SystemClock.elapsedRealtime()
}
