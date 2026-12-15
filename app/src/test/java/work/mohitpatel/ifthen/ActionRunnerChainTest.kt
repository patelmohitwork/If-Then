package work.mohitpatel.ifthen

import work.mohitpatel.ifthen.data.model.ActionApiType
import work.mohitpatel.ifthen.data.model.ActionStep
import work.mohitpatel.ifthen.data.model.LogicalOp
import work.mohitpatel.ifthen.engine.ActionChainExecutor
import work.mohitpatel.ifthen.engine.ActionResult
import work.mohitpatel.ifthen.engine.ActionRunner
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionRunnerChainTest {

    @Test
    fun runsAndAlwaysAndOrOnlyAsFallbackWhenPreviousFails() = runTest {
        val steps = listOf(
            ActionStep(actionType = ActionApiType.HTTP_WEBHOOK, joinOpWithPrevious = LogicalOp.AND),
            ActionStep(actionType = ActionApiType.SEND_SMS, joinOpWithPrevious = LogicalOp.OR),
            ActionStep(actionType = ActionApiType.LOCK_SCREEN, joinOpWithPrevious = LogicalOp.AND)
        )

        // Case 1: Webhook succeeds -> OR fallback SMS is skipped -> AND Lock Screen runs
        val executed1 = mutableListOf<ActionApiType>()
        ActionChainExecutor.executeChain(steps) { step ->
            executed1.add(step.actionType)
            ActionResult(step.actionType, success = true, detail = "ok")
        }
        assertEquals(listOf(ActionApiType.HTTP_WEBHOOK, ActionApiType.LOCK_SCREEN), executed1)

        // Case 2: Webhook fails -> OR fallback SMS runs -> AND Lock Screen runs
        val executed2 = mutableListOf<ActionApiType>()
        ActionChainExecutor.executeChain(steps) { step ->
            executed2.add(step.actionType)
            val ok = step.actionType != ActionApiType.HTTP_WEBHOOK
            ActionResult(step.actionType, success = ok, detail = if (ok) "ok" else "fail")
        }
        assertEquals(
            listOf(ActionApiType.HTTP_WEBHOOK, ActionApiType.SEND_SMS, ActionApiType.LOCK_SCREEN),
            executed2
        )
    }

    @Test
    fun outgoingSmsEchoGuardMatchesNormalizedSenderAndBody() {
        ActionRunner.recordOutgoingSms("+1 (555) 123-4567", "Lost Device Alert! https://maps.google.com/?q=1,2")
        assertTrue(ActionRunner.isRecentOutgoingEcho("5551234567", "Lost Device Alert! https://maps.google.com/?q=1,2"))
        assertFalse(ActionRunner.isRecentOutgoingEcho("+15551234567", "HELP LOST PHONE"))
    }

    @Test
    fun forLoopAndPerStepRepeatRunExactIterationCounts() = runTest {
        val steps = listOf(
            ActionStep(
                actionType = ActionApiType.FOR_LOOP,
                params = mapOf("times" to "3", "delay_sec" to "0", "scope" to "UNTIL_END_FOR")
            ),
            ActionStep(actionType = ActionApiType.VIBRATE_PATTERN),
            ActionStep(actionType = ActionApiType.POST_NOTIFICATION),
            ActionStep(actionType = ActionApiType.END_FOR),
            ActionStep(actionType = ActionApiType.LOCK_SCREEN, repeatCount = 2)
        )

        val log = mutableListOf<String>()
        var currentIter = 0
        ActionChainExecutor.executeChain(
            steps = steps,
            onLoopIteration = { idx, _ -> currentIter = idx }
        ) { step ->
            log.add("${step.actionType.name}#$currentIter")
            ActionResult(step.actionType, success = true, detail = "ok")
        }

        assertEquals(
            listOf(
                "VIBRATE_PATTERN#1", "POST_NOTIFICATION#1",
                "VIBRATE_PATTERN#2", "POST_NOTIFICATION#2",
                "VIBRATE_PATTERN#3", "POST_NOTIFICATION#3",
                "LOCK_SCREEN#1", "LOCK_SCREEN#2"
            ),
            log
        )
    }

    @Test
    fun forLoopNextActionScopeRepeatsOnlyImmediateNextStep() = runTest {
        val steps = listOf(
            ActionStep(
                actionType = ActionApiType.FOR_LOOP,
                params = mapOf("times" to "3", "delay_sec" to "0", "scope" to "NEXT_ACTION")
            ),
            ActionStep(actionType = ActionApiType.VIBRATE_PATTERN),
            ActionStep(actionType = ActionApiType.POST_NOTIFICATION)
        )

        val log = mutableListOf<ActionApiType>()
        ActionChainExecutor.executeChain(steps) { step ->
            log.add(step.actionType)
            ActionResult(step.actionType, success = true, detail = "ok")
        }

        assertEquals(
            listOf(
                ActionApiType.VIBRATE_PATTERN,
                ActionApiType.VIBRATE_PATTERN,
                ActionApiType.VIBRATE_PATTERN,
                ActionApiType.POST_NOTIFICATION
            ),
            log
        )
    }
}
