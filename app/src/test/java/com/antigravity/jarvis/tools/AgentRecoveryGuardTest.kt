package com.antigravity.jarvis.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentRecoveryGuardTest {
    @Test
    fun thirdIdenticalActionIsBlockedAfterNoProgress() {
        val guard = AgentRecoveryGuard()

        assertTrue(guard.beforeAction("tap|1", true).allowExecution)
        guard.afterAction(AgentActionStatus.NO_CHANGE)
        assertTrue(guard.beforeAction("tap|1", true).allowExecution)
        guard.afterAction(AgentActionStatus.NO_CHANGE)

        val thirdAttempt = guard.beforeAction("tap|1", true)
        assertFalse(thirdAttempt.allowExecution)
        assertFalse(thirdAttempt.abortTask)
        assertNotNull(thirdAttempt.guidance)
    }

    @Test
    fun successfulProgressAllowsSameActionInANewState() {
        val guard = AgentRecoveryGuard()

        assertTrue(guard.beforeAction("swipe|down", true).allowExecution)
        guard.afterAction(AgentActionStatus.SUCCESS)
        assertTrue(guard.beforeAction("swipe|down", true).allowExecution)
        guard.afterAction(AgentActionStatus.SUCCESS)

        assertTrue(guard.beforeAction("swipe|down", true).allowExecution)
        assertNull(guard.currentAbortReason())
    }

    @Test
    fun fourDifferentFailuresAbortTask() {
        val guard = AgentRecoveryGuard()
        var decision = AgentRecoveryDecision(allowExecution = true)

        repeat(4) { index ->
            assertTrue(guard.beforeAction("tap|$index", true).allowExecution)
            decision = guard.afterAction(AgentActionStatus.FAILED)
        }

        assertTrue(decision.abortTask)
        assertFalse(decision.allowExecution)
        assertNotNull(guard.currentAbortReason())
    }

    @Test
    fun everyNewMutationInvalidatesPreviousVerification() {
        val guard = AgentRecoveryGuard()
        guard.beforeAction("tap|1", true)
        guard.recordVerification(true, "Целевой экран открыт")
        assertTrue(guard.hasVerifiedOutcome)
        assertEquals("Целевой экран открыт", guard.verifiedOutcomeDescription)

        guard.beforeAction("tap|2", true)
        assertFalse(guard.hasVerifiedOutcome)
        assertNull(guard.verifiedOutcomeDescription)
    }

    @Test
    fun parsesAgentStatusProtocol() {
        assertEquals(
            AgentActionStatus.NO_CHANGE,
            AgentRecoveryGuard.parseStatus("[AGENT_STATUS:NO_CHANGE]\nЭкран не изменился")
        )
        assertEquals(
            AgentActionStatus.BLOCKED,
            AgentRecoveryGuard.parseStatus("[AGENT_STATUS:LOOP_BLOCKED]\nОстановлено")
        )
        assertEquals(AgentActionStatus.UNKNOWN, AgentRecoveryGuard.parseStatus("обычный ответ"))
    }

    @Test
    fun successfulTaskCompleteReturnsItsSummary() {
        val result = AgentRecoveryGuard.tagged(
            AgentActionStatus.SUCCESS,
            "COMPLETE: Будильник на семь утра установлен."
        )

        assertEquals(
            "Будильник на семь утра установлен.",
            AgentRecoveryGuard.parseCompletionSummary(result)
        )
        assertNull(
            AgentRecoveryGuard.parseCompletionSummary(
                AgentRecoveryGuard.tagged(AgentActionStatus.FAILED, "COMPLETE: преждевременно")
            )
        )
    }

    @Test
    fun lockedUiAttemptRequiresFreshVerification() {
        val guard = AgentRecoveryGuard()
        guard.recordVerification(true, "Старый результат")

        guard.recordBlockedUiAttempt()

        assertTrue(guard.hasUiMutation)
        assertFalse(guard.hasVerifiedOutcome)
        assertNull(guard.verifiedOutcomeDescription)
    }
}
