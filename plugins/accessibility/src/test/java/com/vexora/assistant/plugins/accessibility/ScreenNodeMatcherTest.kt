package com.vexora.assistant.plugins.accessibility
import org.junit.Assert.*
import org.junit.Test
class ScreenNodeMatcherTest {
 @Test fun exactTextBeatsPartialText() {
  val nodes = listOf(ScreenNodeDescriptor(text="Search contacts", clickable=true), ScreenNodeDescriptor(text="Search", clickable=true))
  assertEquals(1, ScreenNodeMatcher.bestMatch(nodes, ScreenNodeQuery(text="Search")))
 }
 @Test fun viewIdResolvesWithoutVisibleText() {
  val nodes = listOf(ScreenNodeDescriptor(viewId="com.app:id/submit", role="android.widget.Button", clickable=true))
  assertEquals(0, ScreenNodeMatcher.bestMatch(nodes, ScreenNodeQuery(viewId="submit", clickable=true)))
 }
 @Test fun invisibleOrWrongStateNodesAreRejected() {
  val nodes = listOf(ScreenNodeDescriptor(text="Send", clickable=true, visible=false), ScreenNodeDescriptor(text="Send", clickable=false))
  assertNull(ScreenNodeMatcher.bestMatch(nodes, ScreenNodeQuery(text="Send", clickable=true)))
 }
}
