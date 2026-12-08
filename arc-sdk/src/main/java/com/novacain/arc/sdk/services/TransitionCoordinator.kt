package com.novacain.arc.sdk.services

import java.util.concurrent.atomic.AtomicReference

/**
 * Immutable bounding rectangle in screen coordinates used by Launcher return transitions.
 */
data class TransitionRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

/**
 * Active claim on Launcher's closing/home return transition target.
 */
data class ReturnTargetClaim(
    val ownerId: String,
    val targetRect: TransitionRect,
    val suppressIconView: Boolean = true,
)

/**
 * Coordinates Launcher closing/home return target overrides across plugins
 * (e.g. `sidekey` and `arc-motion`) so they yield cleanly instead of fighting over `args[2]` or target rects.
 */
interface TransitionCoordinator {
    fun claimReturnTarget(
        ownerId: String,
        targetRect: TransitionRect,
        suppressIconView: Boolean = true,
    ): AutoCloseable

    fun activeReturnTarget(): ReturnTargetClaim?

    fun isReturnTargetClaimed(): Boolean = activeReturnTarget() != null

    fun isClaimedBy(ownerId: String): Boolean = activeReturnTarget()?.ownerId == ownerId

    fun release(ownerId: String)
}

/**
 * Thread-safe process-local [TransitionCoordinator] implementation.
 */
class DefaultTransitionCoordinator : TransitionCoordinator {
    private class ClaimToken(val claim: ReturnTargetClaim)

    private val active = AtomicReference<ClaimToken?>(null)

    override fun claimReturnTarget(
        ownerId: String,
        targetRect: TransitionRect,
        suppressIconView: Boolean,
    ): AutoCloseable {
        require(ownerId.isNotBlank()) { "ownerId must not be blank" }
        val token = ClaimToken(ReturnTargetClaim(ownerId, targetRect, suppressIconView))
        active.set(token)
        return AutoCloseable {
            active.compareAndSet(token, null)
        }
    }

    override fun activeReturnTarget(): ReturnTargetClaim? = active.get()?.claim

    override fun release(ownerId: String) {
        while (true) {
            val current = active.get() ?: return
            if (current.claim.ownerId != ownerId) return
            if (active.compareAndSet(current, null)) return
        }
    }
}
