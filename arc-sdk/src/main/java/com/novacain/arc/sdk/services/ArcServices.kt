package com.novacain.arc.sdk.services

/**
 * Shared runtime services exposed to plugins via [com.novacain.arc.sdk.ArcContext].
 */
interface ArcServices {
    val drawHookBus: DrawHookBus
    val blurService: BlurService
    val liquidState: LiquidState
    val symbolResolver: SymbolResolver
    val transitionCoordinator: TransitionCoordinator
}

data class DefaultArcServices @JvmOverloads constructor(
    override val drawHookBus: DrawHookBus = DefaultDrawHookBus(),
    override val blurService: BlurService = NoOpBlurService,
    override val liquidState: LiquidState = ProcessLiquidState.shared(),
    override val symbolResolver: SymbolResolver = DefaultSymbolResolver(),
    override val transitionCoordinator: TransitionCoordinator = DefaultTransitionCoordinator(),
) : ArcServices
