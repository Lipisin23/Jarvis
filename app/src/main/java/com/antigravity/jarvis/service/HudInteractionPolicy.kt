package com.antigravity.jarvis.service

/** Keeps user dismissal separate from ordinary HUD state updates. */
internal class HudVisibilityPolicy {
    private var dismissedForCurrentInteraction = false

    @Synchronized
    fun beginInteraction() {
        dismissedForCurrentInteraction = false
    }

    @Synchronized
    fun dismissByUser() {
        dismissedForCurrentInteraction = true
    }

    @Synchronized
    fun canShow(): Boolean = !dismissedForCurrentInteraction
}

internal data class HudPressBehavior(
    val action: VoiceButtonAction,
    val keepHudVisible: Boolean
)

/** A HUD body press mirrors the in-app voice button without dismissing the HUD window. */
internal object HudPressPolicy {
    fun behaviorFor(state: JarvisState): HudPressBehavior = HudPressBehavior(
        action = VoiceButtonPolicy.actionFor(state),
        keepHudVisible = true
    )
}
