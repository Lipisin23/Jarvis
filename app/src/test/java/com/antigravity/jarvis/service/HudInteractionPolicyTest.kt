package com.antigravity.jarvis.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HudInteractionPolicyTest {
    @Test
    fun `close suppresses state driven show until next interaction`() {
        val policy = HudVisibilityPolicy()

        assertTrue(policy.canShow())
        policy.dismissByUser()
        assertFalse(policy.canShow())

        policy.beginInteraction()
        assertTrue(policy.canShow())
    }

    @Test
    fun `body press mirrors voice button and always keeps hud visible`() {
        JarvisState.entries.forEach { state ->
            val behavior = HudPressPolicy.behaviorFor(state)
            assertEquals(VoiceButtonPolicy.actionFor(state), behavior.action)
            assertTrue("HUD disappeared after body press in $state", behavior.keepHudVisible)
        }
    }
}
