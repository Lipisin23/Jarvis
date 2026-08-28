package com.antigravity.jarvis.tools

enum class AgentActionStatus {
    SUCCESS,
    NO_CHANGE,
    FAILED,
    BLOCKED,
    UNKNOWN
}

data class AgentRecoveryDecision(
    val allowExecution: Boolean,
    val guidance: String? = null,
    val abortTask: Boolean = false
)

/**
 * Small deterministic guard around LLM-selected UI actions.
 * It allows one bounded retry, forces reflection after repeated lack of progress,
 * and stops the task before an agent can loop forever or repeat a side effect.
 */
class AgentRecoveryGuard(
    private val maxIdenticalExecutions: Int = 2,
    private val maxNoProgressActions: Int = 4
) {
    private var previousActionKey: String? = null
    private var identicalActionCount = 0
    private var consecutiveNoProgress = 0
    private var abortReason: String? = null

    var hasUiMutation: Boolean = false
        private set

    var hasVerifiedOutcome: Boolean = false
        private set

    var verifiedOutcomeDescription: String? = null
        private set

    fun reset() {
        previousActionKey = null
        identicalActionCount = 0
        consecutiveNoProgress = 0
        abortReason = null
        hasUiMutation = false
        hasVerifiedOutcome = false
        verifiedOutcomeDescription = null
    }

    fun beforeAction(actionKey: String, isUiMutation: Boolean): AgentRecoveryDecision {
        if (!isUiMutation) return AgentRecoveryDecision(allowExecution = true)
        hasUiMutation = true
        hasVerifiedOutcome = false
        verifiedOutcomeDescription = null

        if (actionKey == previousActionKey) {
            identicalActionCount++
        } else {
            previousActionKey = actionKey
            identicalActionCount = 1
        }

        if (identicalActionCount > maxIdenticalExecutions) {
            consecutiveNoProgress++
            val guidance = "Одинаковое действие уже выполнялось дважды. Не повторяйте его: " +
                    "снова осмотрите экран, подождите загрузку, вернитесь назад или выберите другой элемент."
            if (consecutiveNoProgress >= maxNoProgressActions) {
                abortReason = "Задача остановлена: интерфейс не меняется, а агент повторяет одно действие."
                return AgentRecoveryDecision(false, abortReason, abortTask = true)
            }
            return AgentRecoveryDecision(false, guidance)
        }

        return AgentRecoveryDecision(allowExecution = true)
    }

    fun afterAction(status: AgentActionStatus): AgentRecoveryDecision {
        when (status) {
            AgentActionStatus.SUCCESS -> {
                // A changed screen means this is not the same state/action pair anymore.
                // Allow repeated scrolls or navigation across genuinely different states.
                consecutiveNoProgress = 0
                previousActionKey = null
                identicalActionCount = 0
            }
            AgentActionStatus.NO_CHANGE, AgentActionStatus.FAILED, AgentActionStatus.BLOCKED -> {
                consecutiveNoProgress++
            }
            AgentActionStatus.UNKNOWN -> Unit
        }

        if (consecutiveNoProgress >= maxNoProgressActions) {
            abortReason = "Задача остановлена после $consecutiveNoProgress действий без подтверждённого прогресса."
            return AgentRecoveryDecision(false, abortReason, abortTask = true)
        }

        if (consecutiveNoProgress >= 2) {
            return AgentRecoveryDecision(
                allowExecution = true,
                guidance = "Прогресс не подтверждён. Выполните inspect_screen и смените стратегию; " +
                        "не повторяйте прежнее действие вслепую."
            )
        }
        return AgentRecoveryDecision(allowExecution = true)
    }

    fun recordVerification(success: Boolean, description: String? = null) {
        hasVerifiedOutcome = success
        verifiedOutcomeDescription = description?.takeIf { success }
        if (success) consecutiveNoProgress = 0
    }

    fun recordBlockedUiAttempt(): AgentRecoveryDecision {
        hasUiMutation = true
        hasVerifiedOutcome = false
        verifiedOutcomeDescription = null
        return afterAction(AgentActionStatus.BLOCKED)
    }

    fun currentAbortReason(): String? = abortReason

    companion object {
        private val STATUS_REGEX = Regex("\\[AGENT_STATUS:([A-Z_]+)]")

        fun parseStatus(result: String): AgentActionStatus {
            return when (STATUS_REGEX.find(result)?.groupValues?.getOrNull(1)) {
                "SUCCESS" -> AgentActionStatus.SUCCESS
                "NO_CHANGE" -> AgentActionStatus.NO_CHANGE
                "FAILED" -> AgentActionStatus.FAILED
                "BLOCKED", "LOOP_BLOCKED" -> AgentActionStatus.BLOCKED
                else -> AgentActionStatus.UNKNOWN
            }
        }

        fun tagged(status: AgentActionStatus, text: String): String =
            "[AGENT_STATUS:${status.name}]\n$text"

        fun parseCompletionSummary(result: String): String? {
            if (parseStatus(result) != AgentActionStatus.SUCCESS) return null
            return result.lineSequence()
                .map(String::trim)
                .firstOrNull { it.startsWith("COMPLETE:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.trim()
                ?.takeIf(String::isNotBlank)
        }
    }
}
