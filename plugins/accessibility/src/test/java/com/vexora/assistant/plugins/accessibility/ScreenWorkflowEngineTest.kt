package com.vexora.assistant.plugins.accessibility
import org.junit.Assert.*
import org.junit.Test
class ScreenWorkflowEngineTest {
 @Test fun parserPreservesStepOrder() {
  val steps = ScreenWorkflowParser.parse("open WhatsApp then focus Search then type Alice then click Alice")
  assertNotNull(steps)
  assertEquals(listOf(ScreenStepKind.OPEN_APP, ScreenStepKind.FOCUS, ScreenStepKind.ENTER_TEXT, ScreenStepKind.CLICK), steps!!.map { it.kind })
 }
 @Test fun parserRejectsUnknownAndOversizedWorkflows() {
  assertNull(ScreenWorkflowParser.parse("open WhatsApp then do something dangerous"))
  assertNull(ScreenWorkflowParser.parse((1..21).joinToString(" then ") { "wait" }))
 }
 @Test fun protectedActionsRequireAuthentication() {
  assertTrue(ScreenActionSecurityPolicy.requiresAuthentication(ScreenWorkflowStep(ScreenStepKind.SMS)))
  assertTrue(ScreenActionSecurityPolicy.requiresAuthentication(listOf(ScreenWorkflowStep(ScreenStepKind.CLICK), ScreenWorkflowStep(ScreenStepKind.SUBMIT))))
  assertFalse(ScreenActionSecurityPolicy.requiresAuthentication(ScreenWorkflowStep(ScreenStepKind.SCROLL_TO)))
 }
 @Test fun sensitiveScreenTargetsAndInputsRequireAuthentication() {
  assertTrue(ScreenActionSecurityPolicy.requiresAuthentication(ScreenWorkflowStep(ScreenStepKind.CLICK, target="Send")))
  assertTrue(ScreenActionSecurityPolicy.requiresAuthentication(ScreenWorkflowStep(ScreenStepKind.OPEN_APP, target="Settings")))
  assertTrue(ScreenActionSecurityPolicy.requiresAuthentication(ScreenWorkflowStep(ScreenStepKind.ENTER_TEXT, value="enter password")))
 }

 @Test fun publicPostingAndSharingTargetsRequireAuthenticationButLikesDoNot() {
  assertTrue(ScreenActionSecurityPolicy.requiresAuthentication(ScreenWorkflowStep(ScreenStepKind.CLICK, target="Share")))
  assertTrue(ScreenActionSecurityPolicy.requiresAuthentication(ScreenWorkflowStep(ScreenStepKind.CLICK, target="Post")))
  assertFalse(ScreenActionSecurityPolicy.requiresAuthentication(ScreenWorkflowStep(ScreenStepKind.CLICK, target="Comment")))
  assertFalse(ScreenActionSecurityPolicy.requiresAuthentication(ScreenWorkflowStep(ScreenStepKind.CLICK, target="Like")))
 }

 @Test fun failureStopsFollowingSteps() {
  var calls=0
  val engine=ScreenWorkflowEngine(ScreenStepRunner { calls++; if(calls==2) Result.failure(IllegalStateException("target missing")) else Result.success(Unit) }, retryCount=0, sleeper={})
  val result=engine.execute(listOf(ScreenWorkflowStep(ScreenStepKind.BACK), ScreenWorkflowStep(ScreenStepKind.CLICK,"Profile"), ScreenWorkflowStep(ScreenStepKind.BACK)))
  assertFalse(result.completed); assertEquals(2,calls); assertEquals(ScreenStepStatus.State.FAILED,result.statuses.last().state)
 }
 @Test fun abortStopsBeforeNextStep() {
  lateinit var engine:ScreenWorkflowEngine
  var calls=0
  engine=ScreenWorkflowEngine(ScreenStepRunner { calls++; engine.cancel(); Result.success(Unit) }, sleeper={})
  val result=engine.execute(listOf(ScreenWorkflowStep(ScreenStepKind.BACK), ScreenWorkflowStep(ScreenStepKind.BACK)))
  assertTrue(result.cancelled); assertEquals(1,calls)
 }

    @Test fun cancelDuringWaitStopsWithinOnePollingSlice() {
        lateinit var engine: ScreenWorkflowEngine
        var runnerCalls = 0
        engine = ScreenWorkflowEngine(
            ScreenStepRunner { runnerCalls++; Result.success(Unit) },
            sleeper = { engine.cancel() }
        )
        val result = engine.execute(listOf(
            ScreenWorkflowStep(ScreenStepKind.WAIT, waitMillis = 5_000L),
            ScreenWorkflowStep(ScreenStepKind.BACK)
        ))
        assertTrue(result.cancelled)
        assertEquals(0, runnerCalls)
        assertEquals(ScreenStepStatus.State.CANCELLED, result.statuses.last().state)
    }
}
