package com.vexora.assistant.plugins

import android.content.Context
import android.content.Intent
import com.vexora.assistant.MainActivity
import com.vexora.assistant.VexoraApplication
import com.vexora.assistant.core.network.AssistantConnectivityMode
import com.vexora.assistant.plugins.persona.PersonaPlugin
import com.vexora.assistant.plugins.reminder.ReminderPlugin
import com.vexora.assistant.plugins.recorder.RecorderPlugin
import com.vexora.assistant.plugins.torch.TorchPlugin
import com.vexora.assistant.plugins.phonecall.PhoneCallPlugin
import com.vexora.assistant.plugins.sms.SmsPlugin
import com.vexora.assistant.plugins.applauncher.AppLauncherPlugin
import com.vexora.assistant.plugins.accessibility.AccessibilityAutomationPlugin
import com.vexora.assistant.plugins.accessibility.ScreenWorkflowParser
import com.vexora.assistant.plugins.accessibility.ScreenWorkflowStep
import com.vexora.assistant.plugins.accessibility.ScreenStepKind
import com.vexora.assistant.plugins.accessibility.ScreenStepRunner
import com.vexora.assistant.plugins.accessibility.ScreenWorkflowEngine
import com.vexora.assistant.plugins.accessibility.ScreenWorkflowControl
import com.vexora.assistant.plugins.accessibility.ScreenActionSecurityPolicy
import com.vexora.assistant.plugins.accessibility.ScreenNodeQuery
import com.vexora.assistant.plugins.accessibility.VexoraAccessibilityService
import com.vexora.assistant.core.plugin.PluginRegistry
import com.vexora.assistant.core.plugin.PluginExecutionContext
import com.vexora.assistant.core.plugin.PluginResult
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class LocalCommandResult(val reply:String)
private data class PendingReminder(val title:String,val at:Long,val updateId:Long?=null)

class CommandRouter(context:Context, private val registry: PluginRegistry) {
 private val app=context.applicationContext
 val torch=TorchPlugin(app)
 val reminder=ReminderPlugin(app)
 val recorder=RecorderPlugin(app)
 private val phoneCalls = registry.find("phone.calls") as? PhoneCallPlugin ?: PhoneCallPlugin(app)
 private val smsPlugin = registry.find("phone.sms") as? SmsPlugin ?: SmsPlugin(app)
 private val appLauncher = registry.find("phone.app_launcher") as? AppLauncherPlugin ?: AppLauncherPlugin(app)
 private val accessibility = registry.find("phone.accessibility") as? AccessibilityAutomationPlugin ?: AccessibilityAutomationPlugin()
 private val persona = registry.find("assistant.persona") as? PersonaPlugin
 private val vision = registry.find("assistant.vision") as? com.vexora.assistant.plugins.vision.VisionPlugin
 private var pending:PendingReminder?=null
 private var incompleteTitle:String?=null
 private val actionRegistry = UniversalActionRegistry()
 private val zone=ZoneId.systemDefault()

 init {
  actionRegistry.register("torch_on") { _ -> actionMessage("phone.torch") { torch.setEnabled(true) } }
  actionRegistry.register("torch_off") { _ -> actionMessage("phone.torch") { torch.setEnabled(false) } }
  actionRegistry.register("recording_start") { _ -> actionMessage("phone.recorder") { recorder.start() } }
  actionRegistry.register("recording_pause") { _ -> actionMessage("phone.recorder") { recorder.pause() } }
  actionRegistry.register("recording_resume") { _ -> actionMessage("phone.recorder") { recorder.resume() } }
  actionRegistry.register("recording_stop") { _ -> actionMessage("phone.recorder") { recorder.stop() } }
  actionRegistry.register("recording_list") { _ -> actionMessage("phone.recorder") { "Saved recordings:\n" + recorder.formattedList() } }
  actionRegistry.register("dial_phone") { p -> actionOutcome("phone.calls") { phoneCalls.dial(p["number"].orEmpty()) } }
  actionRegistry.register("call_contact") { p -> actionOutcome("phone.calls") { phoneCalls.callContact(p["name"].orEmpty()) } }
  actionRegistry.register("compose_sms") { p -> actionOutcome("phone.sms") { smsPlugin.compose(p["number"].orEmpty(), p["message"].orEmpty()) } }
  actionRegistry.register("send_sms") { p -> actionOutcome("phone.sms") { smsPlugin.send(p["number"].orEmpty(), p["message"].orEmpty()) } }
  actionRegistry.register("open_app") { p -> actionOutcome("phone.app_launcher") { appLauncher.open(p["app"].orEmpty()) } }
  actionRegistry.register("list_apps") { _ -> actionOutcome("phone.app_launcher") { appLauncher.list() } }
  actionRegistry.register("open_wifi_settings") { _ -> actionOutcome("phone.app_launcher") { appLauncher.openSettings(true) } }
  actionRegistry.register("open_system_settings") { _ -> actionOutcome("phone.app_launcher") { appLauncher.openSettings(false) } }
  actionRegistry.register("screen_read") { _ -> actionOutcome("phone.accessibility") { accessibility.perform("read_screen", emptyMap()) } }
  actionRegistry.register("screen_tap") { p -> actionOutcome("phone.accessibility") { accessibility.perform("tap_text", p) } }
  actionRegistry.register("screen_type") { p -> actionOutcome("phone.accessibility") { accessibility.perform("type_text", p) } }
  actionRegistry.register("screen_back") { _ -> actionOutcome("phone.accessibility") { accessibility.perform("navigate_back", emptyMap()) } }
  actionRegistry.register("screen_scroll") { _ -> actionOutcome("phone.accessibility") { accessibility.perform("scroll_forward", emptyMap()) } }
  actionRegistry.register("set_mood") { p -> personaOutcome("set_mood", p) }
  actionRegistry.register("tell_joke") { _ -> personaOutcome("tell_joke", emptyMap()) }
  actionRegistry.register("suggest_song") { _ -> personaOutcome("suggest_song", emptyMap()) }
  actionRegistry.register("open_local_music") { _ ->
   runCatching {
    val intent = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)
     .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (app.packageManager.resolveActivity(intent, 0) == null) ActionOutcome.Failure("Phone mein local music player nahi mila.")
    else { app.startActivity(intent); ActionOutcome.Success("Local music player khol diya.") }
   }.getOrElse { ActionOutcome.Failure("Local music player open nahi ho saka.") }
  }
  actionRegistry.register("open_live_media") { _ ->
   if (!registry.isEnabled("phone.assistant_presence")) ActionOutcome.Failure("Assistant Presence plugin disabled hai.")
   else runCatching { app.startActivity(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_LIVE_MEDIA, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)); ActionOutcome.Success("Live media access request bhej di. Fingerprint ya phone PIN approval ke baad controls khulenge.") }.getOrElse { ActionOutcome.Failure("Live media screen open nahi hui.") }
  }
 }

 suspend fun executeWhatsAppMessage(request: WhatsAppMessageRequest, authenticated: Boolean): String {
  if (!registry.isEnabled("phone.app_launcher")) return "App Launcher plugin Plugins Hub mein disabled hai."
  if (!registry.isEnabled("phone.accessibility")) return "Screen Automation plugin disabled hai. Plugins Hub mein enable karein."
  val service = VexoraAccessibilityService.current
   ?: return "Accessibility service enabled nahi hai. Android Settings > Accessibility mein VEXORA enable karein."
  val steps = listOf(
   ScreenWorkflowStep(ScreenStepKind.OPEN_APP, target = "WhatsApp"),
   ScreenWorkflowStep(ScreenStepKind.WAIT, waitMillis = 700L),
   ScreenWorkflowStep(ScreenStepKind.CLICK, target = "Search"),
   ScreenWorkflowStep(ScreenStepKind.WAIT, waitMillis = 250L),
   ScreenWorkflowStep(ScreenStepKind.FOCUS, target = "Search"),
   ScreenWorkflowStep(ScreenStepKind.ENTER_TEXT, value = request.recipient),
   ScreenWorkflowStep(ScreenStepKind.WAIT, waitMillis = 600L),
   ScreenWorkflowStep(ScreenStepKind.CLICK, target = request.recipient),
   ScreenWorkflowStep(ScreenStepKind.WAIT, waitMillis = 500L),
   ScreenWorkflowStep(ScreenStepKind.FOCUS, target = "Message"),
   ScreenWorkflowStep(ScreenStepKind.ENTER_TEXT, value = request.message),
   ScreenWorkflowStep(ScreenStepKind.CLICK, target = "Send")
  )
  val engine = ScreenWorkflowEngine(ScreenStepRunner { step ->
   when (step.kind) {
    ScreenStepKind.OPEN_APP -> when (val opened = appLauncher.open(step.target)) {
     is PluginResult.Success -> Result.success(Unit)
     is PluginResult.Failure -> Result.failure(IllegalStateException(opened.message))
     is PluginResult.PermissionRequired -> Result.failure(IllegalStateException(opened.message))
    }
    ScreenStepKind.FOCUS -> if (service.focusTarget(ScreenNodeQuery(text = step.target, editable = true))) Result.success(Unit)
     else Result.failure(IllegalStateException("Editable field nahi mila: ${step.target}"))
    ScreenStepKind.ENTER_TEXT -> if (service.typeIntoFocusedField(step.value)) Result.success(Unit)
     else Result.failure(IllegalStateException("Focused field mein text enter nahi ho saka."))
    ScreenStepKind.CLICK -> if (service.tapTarget(ScreenNodeQuery(text = step.target, clickable = true))) Result.success(Unit)
     else Result.failure(IllegalStateException("WhatsApp screen par clickable target nahi mila: ${step.target}"))
    else -> Result.failure(IllegalStateException("Unsupported WhatsApp step: ${step.kind}"))
   }
  }, retryCount = 1)
  ScreenWorkflowControl.attach(engine)
  return try {
   val result = engine.execute(steps, authenticated)
   val lines = result.statuses.filter { it.state != com.vexora.assistant.plugins.accessibility.ScreenStepStatus.State.RUNNING }
    .map { "Step ${it.index}: ${it.message}" }
   (if (result.completed) "Automation complete. WhatsApp par ${request.recipient} ko message bhej diya." else if (result.cancelled) "WhatsApp automation cancel kar di gayi." else "WhatsApp automation ruk gayi. Message send hone ki tasdeeq nahi hui.") +
    if (lines.isEmpty()) "" else "\n" + lines.joinToString("\n")
  } finally { ScreenWorkflowControl.detach(engine) }
 }

 fun isScreenWorkflowCommand(raw: String): Boolean = ScreenWorkflowParser.parse(raw) != null
 fun requiresScreenAuthentication(raw: String): Boolean =
  ScreenWorkflowParser.parse(raw)?.let(ScreenActionSecurityPolicy::requiresAuthentication) == true
 fun isCancelScreenAutomationCommand(raw: String): Boolean =
  norm(raw) in setOf("stop automation", "cancel automation", "stop screen automation", "automation stop", "automation cancel", "screen operator stop")
 fun cancelScreenAutomation(): Boolean = ScreenWorkflowControl.cancelCurrent()

 fun isVisionCommand(raw: String): Boolean = isScreenWorkflowCommand(raw) || CommandIntentParser.parseSequence(raw)?.any {
  it is ParsedDeviceCommand.AnalyzeVision || it == ParsedDeviceCommand.ReadScreenText ||
  it is ParsedDeviceCommand.FindOnScreen || it == ParsedDeviceCommand.CaptureVisionSnapshot ||
  it is ParsedDeviceCommand.RememberVisionObservation || it is ParsedDeviceCommand.VisionToPicture ||
  it == ParsedDeviceCommand.VisionToVoice || it is ParsedDeviceCommand.VisionToVideo ||
  it == ParsedDeviceCommand.TapLastFoundVisionElement
 } == true

 suspend fun executeVision(raw: String, authenticated: Boolean = false): String {
  val workflow = ScreenWorkflowParser.parse(raw)
  if (workflow != null) {
   if (!registry.isEnabled("phone.accessibility")) return "Screen Automation plugin Plugins Hub mein disabled hai. Pehle enable karein."
   val service = VexoraAccessibilityService.current
    ?: return "Accessibility service enabled nahi hai. Android Settings > Accessibility mein VEXORA enable karein; Vivo par autostart aur background permission bhi allow karein."
   val engine = ScreenWorkflowEngine(ScreenStepRunner { step ->
    when (step.kind) {
     ScreenStepKind.OPEN_APP -> if (!registry.isEnabled("phone.app_launcher")) Result.failure(IllegalStateException("App Launcher plugin Plugins Hub mein disabled hai.")) else when (val opened = appLauncher.open(step.target)) {
      is PluginResult.Success -> Result.success(Unit)
      is PluginResult.Failure -> Result.failure(IllegalStateException(opened.message))
      is PluginResult.PermissionRequired -> Result.failure(IllegalStateException(opened.message))
     }
     ScreenStepKind.FOCUS -> if (service.focusTarget(ScreenNodeQuery(text = step.target, editable = true))) Result.success(Unit) else Result.failure(IllegalStateException("Editable field nahi mila: ${step.target}"))
     ScreenStepKind.ENTER_TEXT -> if (service.typeIntoFocusedField(step.value)) Result.success(Unit) else Result.failure(IllegalStateException("Focused editable field mein text enter nahi ho saka."))
     ScreenStepKind.SCROLL_TO -> if (service.scrollUntilTarget(ScreenNodeQuery(text = step.target), 5)) Result.success(Unit) else Result.failure(IllegalStateException("Scroll ke baad target nahi mila: ${step.target}"))
     ScreenStepKind.CLICK -> {
      val tapped = service.tapTarget(ScreenNodeQuery(text = step.target, clickable = true))
      if (tapped) Result.success(Unit) else {
       val visualText = findVisualScreenText(step.target)
       if (!visualText.isNullOrBlank() && service.tapTarget(ScreenNodeQuery(text = visualText, clickable = true))) Result.success(Unit)
       else Result.failure(IllegalStateException("Accessibility aur latest Live Vision frame dono mein clickable target nahi mila: ${step.target}"))
      }
     }
     ScreenStepKind.BACK -> if (service.goBack()) Result.success(Unit) else Result.failure(IllegalStateException("Back action fail ho gaya."))
     ScreenStepKind.WAIT -> try { Thread.sleep(step.waitMillis.coerceIn(0L, 5_000L)); Result.success(Unit) } catch (e: InterruptedException) { Thread.currentThread().interrupt(); Result.failure(e) }
     else -> Result.failure(IllegalStateException("Unsupported screen workflow step: ${step.kind}"))
    }
   }, retryCount = 2)
   ScreenWorkflowControl.attach(engine)
   return try {
    val result = engine.execute(workflow, authenticated) { /* UI receives terminal step summary below. */ }
    val lines = result.statuses.filter { it.state != com.vexora.assistant.plugins.accessibility.ScreenStepStatus.State.RUNNING }
     .map { "Step ${it.index}: ${it.message}" }
    (if (result.completed) "Automation complete." else if (result.cancelled) "Automation stop kar di gayi." else "Automation ruk gayi.") +
     if (lines.isEmpty()) "" else "\n" + lines.joinToString("\n")
   } finally { ScreenWorkflowControl.detach(engine) }
  }
  val steps = CommandIntentParser.parseSequence(raw) ?: return "Vision command samajh nahi aayi."
  val replies = mutableListOf<String>()
  for (parsed in steps) {
   if (parsed == ParsedDeviceCommand.TapLastFoundVisionElement) {
    if (!registry.isEnabled("phone.accessibility")) return "Accessibility plugin disabled hai."
    val target = vision?.lastFoundElementText().orEmpty()
    if (target.isBlank()) return "Pehle 'find on screen [text]' se koi visible element dhoondhein."
    replies += resultMessage(accessibility.perform("tap_text", mapOf("text" to target)))
    continue
   }
   val visionRoute = VisionCommandRoutes.from(parsed)
   if (visionRoute != null) {
    replies += executeVisionTool(visionRoute.toolName, visionRoute.arguments).reply
    continue
   }
   val safeAction = when (parsed) {
    is ParsedDeviceCommand.OpenApp -> ActionRequest("open_app", mapOf("app" to parsed.target))
    ParsedDeviceCommand.ListApps -> ActionRequest("list_apps")
    ParsedDeviceCommand.WifiSettings -> ActionRequest("open_wifi_settings")
    ParsedDeviceCommand.SystemSettings -> ActionRequest("open_system_settings")
    ParsedDeviceCommand.ScreenRead -> ActionRequest("screen_read")
    is ParsedDeviceCommand.ScreenTap -> ActionRequest("screen_tap", mapOf("text" to parsed.text))
    is ParsedDeviceCommand.ScreenType -> ActionRequest("screen_type", mapOf("text" to parsed.text))
    ParsedDeviceCommand.ScreenBack -> ActionRequest("screen_back")
    ParsedDeviceCommand.ScreenScroll -> ActionRequest("screen_scroll")
    ParsedDeviceCommand.OpenLiveMedia -> ActionRequest("open_live_media")
    is ParsedDeviceCommand.SetMood -> ActionRequest("set_mood", mapOf("mood" to parsed.mood))
    ParsedDeviceCommand.TellJoke -> ActionRequest("tell_joke")
    ParsedDeviceCommand.SuggestSong -> ActionRequest("suggest_song")
    ParsedDeviceCommand.PlayLocalMusic -> ActionRequest("open_local_music")
    else -> return "Is multi-step Vision command mein unsupported ya high-risk phone action hai. Use alag se confirm karein."
   }
   val outcome = actionRegistry.executeSequence(listOf(safeAction)).first()
   replies += when (outcome) { is ActionOutcome.Success -> outcome.message; is ActionOutcome.Failure -> outcome.message }
  }
  return replies.joinToString("\n")
 }
 fun isVisionFunctionReply(raw: String): Boolean = parseFunction(raw)?.first in setOf(
  "analyze_vision", "read_screen_text", "find_on_screen", "capture_vision_snapshot",
  "remember_vision_observation", "vision_to_picture", "vision_to_voice", "vision_to_video"
 )

 suspend fun executeVisionFunctionReply(raw: String): LocalCommandResult? {
  val call = parseFunction(raw) ?: return null
  if (call.first !in setOf("analyze_vision", "read_screen_text", "find_on_screen", "capture_vision_snapshot", "remember_vision_observation", "vision_to_picture", "vision_to_voice", "vision_to_video")) return null
  val args = mutableMapOf<String, String>()
  val keys = call.second.keys()
  while (keys.hasNext()) {
   val key = keys.next()
   args[key] = call.second.opt(key)?.toString().orEmpty()
  }
  return executeVisionTool(call.first, args)
 }

 private fun findVisualScreenText(query: String): String? {
  if (!registry.isEnabled("assistant.vision")) return null
  val result = runCatching {
   kotlinx.coroutines.runBlocking {
    registry.executeSafely("assistant.vision", "find_on_screen", mapOf("query" to query, "source" to "screen"), PluginExecutionContext(app))
   }
  }.getOrNull()
  return (result as? PluginResult.Success)
   ?.takeIf { it.data["found"] == "true" }
   ?.data?.get("text")
 }

 private suspend fun executeVisionTool(toolName: String, args: Map<String, String>): LocalCommandResult {
  if (!registry.isEnabled("assistant.vision")) return LocalCommandResult("Live Vision plugin Plugins Hub mein disabled hai. Pehle enable karein.")
  val offline = (app as? VexoraApplication)?.connectivityMonitor?.mode?.value == AssistantConnectivityMode.OFFLINE_FALLBACK
  val visionArguments = args + mapOf("mood" to (persona?.currentMoodName() ?: "JARVIS"), "offline_mode" to offline.toString())
  val result = registry.executeSafely("assistant.vision", toolName, visionArguments, PluginExecutionContext(app))
  return LocalCommandResult(resultMessage(result))
 }

 private fun resultMessage(result: PluginResult): String = when (result) {
  is PluginResult.Success -> result.message
  is PluginResult.Failure -> result.message
  is PluginResult.PermissionRequired -> result.message
 }
 private fun personaOutcome(tool: String, args: Map<String, String>): ActionOutcome {
  if (!registry.isEnabled("assistant.persona")) return ActionOutcome.Failure("Mood & Persona plugin disabled hai.")
  return persona?.executeLocal(tool, args)?.let { ActionOutcome.Success(it) } ?: ActionOutcome.Failure("Persona command samajh nahi aayi.")
 }
 private fun actionMessage(pluginId: String, action: () -> String): ActionOutcome {
  if (!registry.isEnabled(pluginId)) return ActionOutcome.Failure("Yeh plugin Plugins Hub mein disabled hai. Pehle enable karein.")
  return ActionOutcome.Success(action())
 }
 private fun actionOutcome(pluginId: String, action: () -> PluginResult): ActionOutcome {
  if (!registry.isEnabled(pluginId)) return ActionOutcome.Failure("Yeh plugin Plugins Hub mein disabled hai. Pehle enable karein.")
  return when (val result = action()) {
   is PluginResult.Success -> ActionOutcome.Success(result.message)
   is PluginResult.Failure -> ActionOutcome.Failure(result.message)
   is PluginResult.PermissionRequired -> ActionOutcome.Failure(result.message)
  }
 }
 private val display=DateTimeFormatter.ofPattern("EEEE, dd MMMM 'ko' hh:mm a",Locale.getDefault())

 fun requiredPermission(text:String):String? {
  val s=norm(text)
  if(pending!=null && s in listOf("yes","haan","han","ji haan","confirm","theek hai","set kar do","kar do","جی ہاں","ہاں") && android.os.Build.VERSION.SDK_INT>=33) return android.Manifest.permission.POST_NOTIFICATIONS
  return when {
   isTorchOn(s)||isTorchOff(s)->android.Manifest.permission.CAMERA
   isRecorderStart(s) && android.os.Build.VERSION.SDK_INT>=33 && app.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED -> android.Manifest.permission.POST_NOTIFICATIONS
   isRecorderStart(s)->android.Manifest.permission.RECORD_AUDIO
   CommandIntentParser.parseSequence(text)?.any { it is ParsedDeviceCommand.CallContact } == true -> android.Manifest.permission.READ_CONTACTS
   else->null
  }
 }


 fun requiredPermissionForFunction(raw:String):String? {
  val call=parseFunction(raw) ?: return null
  return when(call.first) {
   "set_torch" -> android.Manifest.permission.CAMERA.takeIf { app.checkSelfPermission(it)!=android.content.pm.PackageManager.PERMISSION_GRANTED }
   "dial_phone", "compose_sms", "open_app", "list_apps", "place_call" -> null
   "call_contact" -> android.Manifest.permission.READ_CONTACTS.takeIf { app.checkSelfPermission(it)!=android.content.pm.PackageManager.PERMISSION_GRANTED }
   "send_sms" -> android.Manifest.permission.SEND_SMS.takeIf { app.checkSelfPermission(it)!=android.content.pm.PackageManager.PERMISSION_GRANTED }
   "start_recording" -> when {
    android.os.Build.VERSION.SDK_INT>=33 && app.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED -> android.Manifest.permission.POST_NOTIFICATIONS
    app.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED -> android.Manifest.permission.RECORD_AUDIO
    else -> null
   }
   else -> null
  }
 }

 fun executeFunctionReply(raw:String):LocalCommandResult? {
  val call=parseFunction(raw) ?: return null
  val (name,args)=call
  val pluginId = when (name) {
   "set_torch" -> "phone.torch"
   "dial_phone", "place_call", "call_contact" -> "phone.calls"
   "compose_sms", "send_sms" -> "phone.sms"
   "open_app", "list_apps", "open_system_settings", "open_wifi_settings" -> "phone.app_launcher"
   "read_screen", "tap_text", "type_text", "navigate_back", "scroll_forward" -> "phone.accessibility"
   "start_recording", "pause_recording", "resume_recording", "stop_recording", "list_recordings", "recording_action" -> "phone.recorder"
   "create_reminder", "list_reminders", "edit_reminder", "delete_reminder" -> "phone.reminders"
   else -> null
  }
  if (pluginId != null && !registry.isEnabled(pluginId)) {
   return LocalCommandResult("Yeh plugin Plugins Hub mein disabled hai. Pehle enable karein.")
  }
  return when(name) {
   "set_torch" -> LocalCommandResult(torch.setEnabled(args.optBoolean("enabled",false)))
   "dial_phone" -> LocalCommandResult(pluginReply("phone.calls", phoneCalls.dial(args.optString("number"))))
   "place_call" -> LocalCommandResult(pluginReply("phone.calls", phoneCalls.call(args.optString("number"))))
   "call_contact" -> LocalCommandResult(pluginReply("phone.calls", phoneCalls.callContact(args.optString("name"))))
   "compose_sms" -> LocalCommandResult(pluginReply("phone.sms", smsPlugin.compose(args.optString("number"), args.optString("message"))))
   "send_sms" -> LocalCommandResult(pluginReply("phone.sms", smsPlugin.send(args.optString("number"), args.optString("message"))))
   "open_app" -> LocalCommandResult(pluginReply("phone.app_launcher", appLauncher.open(args.optString("app"))))
   "list_apps" -> LocalCommandResult(pluginReply("phone.app_launcher", appLauncher.list()))
   "open_system_settings" -> LocalCommandResult(pluginReply("phone.app_launcher", appLauncher.openSettings(false)))
   "open_wifi_settings" -> LocalCommandResult(pluginReply("phone.app_launcher", appLauncher.openSettings(true)))
   "read_screen" -> LocalCommandResult(pluginReply("phone.accessibility", accessibility.perform("read_screen", emptyMap())))
   "tap_text" -> LocalCommandResult(pluginReply("phone.accessibility", accessibility.perform("tap_text", mapOf("text" to args.optString("text")))))
   "type_text" -> LocalCommandResult(pluginReply("phone.accessibility", accessibility.perform("type_text", mapOf("text" to args.optString("text")))))
   "navigate_back" -> LocalCommandResult(pluginReply("phone.accessibility", accessibility.perform("navigate_back", emptyMap())))
   "scroll_forward" -> LocalCommandResult(pluginReply("phone.accessibility", accessibility.perform("scroll_forward", emptyMap())))
   "start_recording" -> LocalCommandResult(recorder.start())
   "pause_recording" -> LocalCommandResult(recorder.pause())
   "resume_recording" -> LocalCommandResult(recorder.resume())
   "stop_recording" -> LocalCommandResult(recorder.stop())
   "create_reminder" -> {
    val title=args.optString("title").ifBlank { "Aap ka reminder" }
    val delay=args.optLong("delay_minutes",0L)
    val at=if(delay>0) System.currentTimeMillis()+delay*60_000L else parseLocalDateTime(args.optString("scheduled_at_local"))
    if(at==null) LocalCommandResult("Reminder ka waqt saaf nahi hua. Kitne minute baad ya kis tareekh aur baje?")
    else { pending=PendingReminder(title,at); LocalCommandResult("Set karne se pehle confirm karein: "+title+", "+format(at)+". Kya ye waqt theek hai?") }
   }
   "list_reminders" -> LocalCommandResult(formatReminders())
   "edit_reminder" -> {
    val item=reminder.all().getOrNull(args.optInt("number",0)-1)
    if(item==null) LocalCommandResult("Is number ka reminder nahi mila.")
    else {
     val delay=args.optLong("delay_minutes",0L)
     val at=if(delay>0) System.currentTimeMillis()+delay*60_000L else parseLocalDateTime(args.optString("scheduled_at_local"))
     if(at==null) LocalCommandResult("Naya waqt saaf nahi hua. Kis waqt update karna hai?")
     else { pending=PendingReminder(args.optString("title").ifBlank { item.title },at,item.id); LocalCommandResult("Update se pehle confirm karein: "+item.title+", "+format(at)+". Kya update kar doon?") }
    }
   }
   "delete_reminder" -> {
    val item=reminder.all().getOrNull(args.optInt("number",0)-1)
    LocalCommandResult(if(item!=null && reminder.delete(item.id)) "Reminder delete kar diya: "+item.title+"." else "Is number ka reminder nahi mila.")
   }
   "list_recordings" -> LocalCommandResult("Saved recordings:\\n"+recorder.formattedList())
   "recording_action" -> {
    val n=args.optInt("number",0)
    when(args.optString("action")) {
     "play" -> LocalCommandResult(recorder.play(n))
     "share" -> LocalCommandResult(recorder.share(n))
     "delete" -> LocalCommandResult(recorder.delete(n))
     "rename" -> LocalCommandResult(recorder.rename(n,args.optString("new_name")))
     else -> LocalCommandResult("Recording action samajh nahi aaya.")
    }
   }
   else -> null
  }
 }

 private fun pluginReply(pluginId: String, result: PluginResult): String {
  if (!registry.isEnabled(pluginId)) return "Yeh plugin Plugins Hub mein disabled hai. Pehle enable karein."
  return deviceActionReply(result)
 }
 private fun deviceActionReply(result: PluginResult): String = when (result) {
  is PluginResult.Success -> result.message
  is PluginResult.Failure -> result.message
  is PluginResult.PermissionRequired -> result.message
 }

 private fun parseFunction(raw:String):Pair<String,org.json.JSONObject>? {
  val prefix="__VEXORA_FUNCTION__"
  if(!raw.startsWith(prefix)) return null
  return runCatching {
   val obj=org.json.JSONObject(raw.removePrefix(prefix))
   obj.getString("name") to (obj.optJSONObject("args") ?: org.json.JSONObject())
  }.getOrNull()
 }

 private fun parseLocalDateTime(value:String):Long? {
  if(value.isBlank()) return null
  return runCatching { java.time.LocalDateTime.parse(value).atZone(zone).toInstant().toEpochMilli() }
   .recoverCatching { java.time.OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()
 }

 private fun executeAtoZ(
  match: com.vexora.assistant.ai.offline_engine.OfflineCommandMatch,
  raw: String
 ): LocalCommandResult? {
  val request = when (match.definition.actionId) {
   "device.flashlight.toggle" -> ActionRequest(if (Regex("\\b(off|band|bujha)\\b").containsMatchIn(norm(raw))) "torch_off" else "torch_on")
   "app.open" -> {
    val target = Regex("^(?:open|launch|start)\\s+(?:app\\s+)?(.+)$").find(norm(raw))?.groupValues?.getOrNull(1)
    if (target.isNullOrBlank() || target in setOf("app", "application")) null
    else ActionRequest("open_app", mapOf("app" to target))
   }
   "app.camera.open" -> ActionRequest("open_app", mapOf("app" to "Camera"))
   "app.contacts.open" -> ActionRequest("open_app", mapOf("app" to "Contacts"))
   "app.email.open" -> ActionRequest("open_app", mapOf("app" to "Email"))
   "app.files.open" -> ActionRequest("open_app", mapOf("app" to "Files"))
   "app.gallery.open" -> ActionRequest("open_app", mapOf("app" to "Gallery"))
   "app.downloads.open" -> ActionRequest("open_app", mapOf("app" to "Downloads"))
   "app.messages.open" -> ActionRequest("open_app", mapOf("app" to "Messages"))
   "app.wallet.open" -> ActionRequest("open_app", mapOf("app" to "Wallet"))
   "app.youtube.open" -> ActionRequest("open_app", mapOf("app" to "YouTube"))
   "app.qr_scanner.open" -> ActionRequest("open_app", mapOf("app" to "QR Scanner"))
   "device.apps.list" -> ActionRequest("list_apps")
   "device.wifi.settings" -> ActionRequest("open_wifi_settings")
   "device.bluetooth.settings", "device.dnd.settings", "device.accessibility.settings",
   "device.location.settings", "device.hotspot.settings", "device.internet.settings",
   "device.keyboard.settings", "device.display.timeout", "device.app.location.permissions",
   "device.battery.settings", "device.power_saver.settings", "device.usb.settings",
   "device.vpn.settings", "device.settings" -> ActionRequest("open_system_settings")
   else -> null
  }
  if (request != null) {
   val result = actionRegistry.executeSequence(listOf(request)).firstOrNull() ?: return null
   return LocalCommandResult(when (result) {
    is ActionOutcome.Success -> result.message
    is ActionOutcome.Failure -> result.message
   })
  }

  return when (match.definition.actionId) {
   "device.battery.status" -> {
    val battery = app.getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager
    val percent = battery.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
    LocalCommandResult(if (percent in 0..100) "Battery $percent% hai." else "Battery status abhi available nahi.")
   }
   "device.info" -> LocalCommandResult(
    "Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}; Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})."
   )
   "device.usage.status", "network.zero_data.status" -> {
    val host = app as? VexoraApplication
    val tracker = host?.dailyDataBudgetTracker
    val used = tracker?.usageBytesToday()
    val limit = tracker?.dailyLimitBytes() ?: 0L
    val remaining = tracker?.remainingPercent()
    val network = host?.autoNetworkRouter?.currentDecision()
    val usage = if (used == null) "AI data usage tracker unavailable" else
     "AI traffic today ${formatDataBytes(used)}" +
      if (limit > 0L) "; daily budget ${formatDataBytes(limit)}, ${remaining ?: 0}% remaining" else "; daily budget not configured"
    val mode = network?.let { "Network ${it.mode}: ${it.reason}" } ?: "Network status unavailable"
    LocalCommandResult("$usage. $mode.")
   }
   "device.quick_settings" -> runCatching {
    app.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    LocalCommandResult("Android Settings khol di.")
   }.getOrElse { LocalCommandResult("Quick Settings panel open nahi ho saka.") }
   "device.home" -> runCatching {
    app.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    LocalCommandResult("Home screen khol di.")
   }.getOrElse { LocalCommandResult("Home screen open nahi ho saki.") }
   "device.timer.create" -> {
    val minutes = Regex("(\\d+)\\s*(?:minutes?|mins?|min|minute|منٹ)", RegexOption.IGNORE_CASE)
     .find(raw)?.groupValues?.getOrNull(1)?.toLongOrNull()
    if (minutes == null || minutes !in 1..10_080) LocalCommandResult("Timer duration batayein, misal: 10 minute timer.")
    else {
     val item = reminder.add("Timer", System.currentTimeMillis() + minutes * 60_000L)
     LocalCommandResult(if (item == null) "Timer set nahi ho saka." else "${minutes} minute ka local timer set ho gaya.")
    }
   }
   "device.screen.lock" -> LocalCommandResult("Phone lock karne ke liye Device Admin permission aur user setup chahiye; yeh action abhi enable nahi hai.")
   "device.screenshot" -> LocalCommandResult("Screenshot ke liye Android screen-capture consent chahiye; is offline executor mein abhi enable nahi hai.")
   "files.zip.create" -> LocalCommandResult("ZIP banane ke liye file selection aur archive executor chahiye; yeh module abhi registered nahi.")
   "vault.note.create", "vault.search", "macro.run" -> null
   "device.alarm.create", "device.reminder.create" -> null
   else -> null
  }
 }

 private fun formatDataBytes(bytes: Long): String = when {
  bytes >= 1024L * 1024L * 1024L -> String.format(Locale.ROOT, "%.1f GiB", bytes / (1024.0 * 1024.0 * 1024.0))
  bytes >= 1024L * 1024L -> String.format(Locale.ROOT, "%.1f MiB", bytes / (1024.0 * 1024.0))
  bytes >= 1024L -> String.format(Locale.ROOT, "%.1f KiB", bytes / 1024.0)
  else -> "$bytes B"
 }

 fun execute(raw:String):LocalCommandResult? {
  val s=norm(raw)
  val reminderConfirmation = pending != null && s in setOf("yes","haan","han","ji haan","confirm","theek hai","set kar do","kar do","no","nahi","nahin","cancel","rehne do","جی ہاں","ہاں","نہیں")
  val reminderCommand = reminderConfirmation || isReminderList(s) || isReminderCreate(s) ||
   Regex("^(?:reminder|reminders)\\s+(?:delete|remove|edit|change)\\s+\\d+").containsMatchIn(s)
  if (reminderCommand && !registry.isEnabled("phone.reminders")) {
   return LocalCommandResult("Reminders & Alarms plugin Plugins Hub mein disabled hai. Pehle enable karein.")
  }
  OfflineCommandBrain.plan(raw)?.let { requests ->
   val results = actionRegistry.executeSequence(requests)
   return LocalCommandResult(results.joinToString("\n") { result -> when (result) {
    is ActionOutcome.Success -> result.message
    is ActionOutcome.Failure -> result.message
   } })
  }
  com.vexora.assistant.ai.offline_engine.OfflineCommandRegistry.match(raw)?.let { match ->
   executeAtoZ(match, raw)?.let { return it }
  }
  if(isTorchOn(s) || isTorchOff(s)) {
   if (!registry.isEnabled("phone.torch")) return LocalCommandResult("Yeh plugin Plugins Hub mein disabled hai. Pehle enable karein.")
   return LocalCommandResult(torch.setEnabled(isTorchOn(s)))
  }
  if(isRecorderStart(s) || CommandIntentParser.parse(s) == ParsedDeviceCommand.RecorderPause || CommandIntentParser.parse(s) == ParsedDeviceCommand.RecorderResume || isRecorderStop(s) || isRecorderList(s) || Regex("^(?:play|open|chalao|sunao)\\s+(?:recording|audio)\\s+\\d+$").matches(s) || Regex("^(?:share|bhejo)\\s+(?:recording)\\s+\\d+$").matches(s) || Regex("^(?:delete|remove|hatao)\\s+(?:recording)\\s+\\d+$").matches(s) || Regex("^(?:rename|naam badlo)\\s+(?:recording)\\s+\\d+\\s+(?:to|ka naam|)\\s*(.+)$").matches(s)) {
   if (!registry.isEnabled("phone.recorder")) return LocalCommandResult("Voice Recorder plugin Plugins Hub mein disabled hai. Pehle enable karein.")
  }
  if(isRecorderStart(s)) return LocalCommandResult(recorder.start())
  if(CommandIntentParser.parse(s) == ParsedDeviceCommand.RecorderPause) return LocalCommandResult(recorder.pause())
  if(CommandIntentParser.parse(s) == ParsedDeviceCommand.RecorderResume) return LocalCommandResult(recorder.resume())
  if(isRecorderStop(s)) return LocalCommandResult(recorder.stop())
  if(isRecorderList(s)) return LocalCommandResult("Saved recordings:\n"+recorder.formattedList())
  Regex("^(?:play|open|chalao|sunao)\\s+(?:recording|audio)\\s+(\\d+)$").find(s)?.let { return LocalCommandResult(recorder.play(it.groupValues[1].toInt())) }
  Regex("^(?:share|bhejo)\\s+(?:recording)\\s+(\\d+)$").find(s)?.let { return LocalCommandResult(recorder.share(it.groupValues[1].toInt())) }
  Regex("^(?:delete|remove|hatao)\\s+(?:recording)\\s+(\\d+)$").find(s)?.let { return LocalCommandResult(recorder.delete(it.groupValues[1].toInt())) }
  Regex("^(?:rename|naam badlo)\\s+(?:recording)\\s+(\\d+)\\s+(?:to|ka naam|)\\s*(.+)$").find(s)?.let { return LocalCommandResult(recorder.rename(it.groupValues[1].toInt(),it.groupValues[2])) }

  if(s in listOf("yes","haan","han","ji haan","confirm","theek hai","set kar do","kar do","جی ہاں","ہاں")) {
   val p=pending ?: return null
   pending=null
   val saved=if(p.updateId==null) reminder.add(p.title,p.at) else reminder.update(p.updateId,p.title,p.at)
   return LocalCommandResult(if(saved==null) "Reminder nahi mila." else "Reminder save ho gaya: ${saved.title}, ${format(saved.triggerAt)}.")
  }
  if(s in listOf("no","nahi","nahin","cancel","rehne do","نہیں")) {
   if(pending!=null||incompleteTitle!=null){pending=null;incompleteTitle=null;return LocalCommandResult("Theek hai, reminder cancel kar diya.")}
  }

  if(isReminderList(s)) return LocalCommandResult(formatReminders())
  Regex("^(?:reminder|reminders)\\s+(?:delete|remove)\\s+(\\d+)$").find(s)?.let { m ->
   val item=reminder.all().getOrNull(m.groupValues[1].toInt()-1) ?: return LocalCommandResult("Is number ka reminder nahi mila.")
   return LocalCommandResult(if(reminder.delete(item.id)) "Reminder delete kar diya: ${item.title}." else "Reminder delete nahi ho saka.")
  }
  Regex("^(?:reminder|reminders)\\s+(?:edit|change)\\s+(\\d+)\\s+(.+)$").find(s)?.let { m ->
   val item=reminder.all().getOrNull(m.groupValues[1].toInt()-1) ?: return LocalCommandResult("Is number ka reminder nahi mila.")
   val parsed=parseTime(m.groupValues[2]) ?: return LocalCommandResult("Naya waqt saaf nahi hua. Misal: reminder edit 1 10 minute baad.")
   pending=PendingReminder(item.title,parsed,item.id)
   return LocalCommandResult("Reminder update karne se pehle confirm karein: ${item.title}, ${format(parsed)}. Kya set kar doon?")
  }

  if(isReminderCreate(s)) {
   val parsed=parseTime(s)
   if(parsed==null){incompleteTitle=extractTitle(s);return LocalCommandResult("Reminder ka waqt saaf nahi hua. Kitne minute baad ya kis tareekh aur baje yaad dilana hai?")}
   val title=extractTitle(s).ifBlank { "Aap ka reminder" }
   pending=PendingReminder(title,parsed)
   return LocalCommandResult("Set karne se pehle confirm karein: ${title}, ${format(parsed)}. Kya ye waqt theek hai?")
  }
  if(incompleteTitle!=null) {
   val parsed=parseTime(s)
   if(parsed==null)return LocalCommandResult("Waqt abhi saaf nahi hua. Misal: 10 minute baad ya kal subah 8 baje.")
   val title=incompleteTitle ?: "Aap ka reminder"; incompleteTitle=null
   pending=PendingReminder(title,parsed)
   return LocalCommandResult("Confirm karein: ${title}, ${format(parsed)}. Kya reminder set kar doon?")
  }
  return null
 }

 private fun formatReminders():String {
  val items=reminder.all()
  if(items.isEmpty())return "Aap ke koi active reminders nahi hain."
  return "Aap ke reminders:\n"+items.mapIndexed { i,r -> "${i+1}. ${r.title} — ${format(r.triggerAt)}" }.joinToString("\n")+
   "\nDelete ke liye: reminder delete 1. Edit ke liye: reminder edit 1 10 minute baad."
 }
 private fun format(at:Long)=Instant.ofEpochMilli(at).atZone(zone).format(display)
 private fun isTorchOn(s:String)=s in listOf("torch on","turn torch on","flashlight on","torch chalao","torch jalao","torch on karo","torch on kar do","ٹارچ آن","ٹارچ آن کر دو","ٹارچ چلا دو","فلیش آن")
 private fun isTorchOff(s:String)=s in listOf("torch off","torch band","torch band karo","torch band kar do","turn torch off","flashlight off","torch bujhao","ٹارچ بند","ٹارچ بند کرو","فلیش بند")
 private fun isRecorderStart(s:String)=s.contains("recording shuru")||s.contains("recording start")||s.contains("start recording")||s.contains("record karo")||s.contains("ریکارڈنگ شروع")
 private fun isRecorderStop(s:String)=s.contains("recording band")||s.contains("recording stop")||s.contains("stop recording")||s.contains("recording rok")||s.contains("ریکارڈنگ بند")
 private fun isRecorderList(s:String)=s in listOf("recordings","recording list","list recordings","meri recordings","recordings dikhao","ریکارڈنگز")
 private fun isReminderList(s:String)=s in listOf("reminders","reminder list","list reminders","mere reminders","reminders dikhao","یاد دہانیاں")
 private fun isReminderCreate(s:String)=listOf("remind me","reminder","yaad dilana","yaad dila dena","yaad karwana","yaad rakhna","wake me","wake me up","uthana","jagana","alarm","یاد دلانا","یاد دہانی","اٹھانا","جگانا").any { s.contains(it) }
 private fun norm(input:String):String {
  val digits=mapOf('۰' to '0','۱' to '1','۲' to '2','۳' to '3','۴' to '4','۵' to '5','۶' to '6','۷' to '7','۸' to '8','۹' to '9')
  return input.lowercase(Locale.ROOT).map { digits[it] ?: it }.joinToString("").replace("،"," ").replace(Regex("[!?.,]")," ").replace(Regex("\\s+")," ").trim()
 }
 private fun parseTime(s:String):Long? {
  val now=LocalDateTime.now(zone)
  Regex("(\\d+)\\s*(?:minutes?|mins?|min|minute|منٹ)").find(s)?.let { return now.plusMinutes(it.groupValues[1].toLong()).atZone(zone).toInstant().toEpochMilli() }
  Regex("(\\d+)\\s*(?:hours?|hrs?|hr|ghantay|ghanta|گھنٹے|گھنٹہ)").find(s)?.let { return now.plusHours(it.groupValues[1].toLong()).atZone(zone).toInstant().toEpochMilli() }
  val tomorrow=s.contains("tomorrow")||s.contains("kal")||s.contains("کل")
  val hourMatch=Regex("(\\d{1,2})\\s*(?:baje|بجے|am|pm)").find(s) ?: return null
  var hour=hourMatch.groupValues[1].toIntOrNull() ?: return null
  if(hour !in 1..12)return null
  if(s.contains("pm")||s.contains("shaam")||s.contains("raat")||s.contains("شام")||s.contains("رات")) { if(hour<12)hour+=12 }
  else if((s.contains("am")||s.contains("subah")||s.contains("morning")||s.contains("صبح"))&&hour==12)hour=0
  val date=if(tomorrow)now.toLocalDate().plusDays(1) else now.toLocalDate()
  var target=LocalDateTime.of(date,LocalTime.of(hour,0))
  if(!tomorrow && !target.isAfter(now)) target=target.plusDays(1)
  return target.atZone(zone).toInstant().toEpochMilli()
 }
 private fun extractTitle(s:String):String {
  return s.replace(Regex("(remind me|reminder|yaad dilana|yaad dila dena|yaad karwana|yaad rakhna|یاد دلانا|یاد دہانی)")," ")
   .replace(Regex("\\d+\\s*(minutes?|mins?|min|minute|منٹ|hours?|hrs?|hr|ghantay|ghanta|گھنٹے|گھنٹہ)")," ")
   .replace(Regex("(tomorrow|kal|کل|subah|morning|shaam|evening|raat|night|am|pm|baje|بجے|صبح|شام|رات|baad|wake me up|wake me|uthana|jagana|اٹھانا|جگانا)")," ")
   .replace(Regex("\\d{1,2}")," ").replace(Regex("\\s+")," ").trim().ifBlank { "Aap ka reminder" }
 }
}