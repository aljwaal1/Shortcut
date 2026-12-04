package com.explapp.shortcut.ui

import android.Manifest
import android.app.AlarmManager
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlin.math.abs
import java.util.Calendar
import java.util.Locale
import com.explapp.shortcut.automation.routines.AutomationRoutine
import com.explapp.shortcut.automation.routines.RoutineAction
import com.explapp.shortcut.automation.routines.RoutineActionType
import com.explapp.shortcut.automation.routines.RoutineCatalog
import com.explapp.shortcut.automation.routines.RoutineCondition
import com.explapp.shortcut.automation.routines.RoutineConditionType
import com.explapp.shortcut.automation.routines.RoutineDispatcher
import com.explapp.shortcut.automation.routines.RoutinePermissionPolicy
import com.explapp.shortcut.automation.routines.RoutineRepeat
import com.explapp.shortcut.automation.routines.RoutineScheduler
import com.explapp.shortcut.automation.routines.RoutineProgressStore
import com.explapp.shortcut.automation.routines.RoutineWork
import com.explapp.shortcut.automation.routines.RoutineStore
import com.explapp.shortcut.automation.routines.RoutineReview
import com.explapp.shortcut.automation.routines.RoutineNarrator
import com.explapp.shortcut.automation.routines.RoutineTemplateCatalog
import com.explapp.shortcut.automation.routines.RoutineTrigger
import com.explapp.shortcut.automation.routines.RoutineTriggerType
import com.explapp.shortcut.automation.routines.TelegramBotSender
import com.explapp.shortcut.automation.routines.TelegramTdlibSession
import com.explapp.shortcut.automation.routines.TelegramPersonalDeliveryPolicy
import com.explapp.shortcut.data.InstalledAppRepository
import com.explapp.shortcut.execution.TaskExecutionReporter
import com.explapp.shortcut.tools.NfcSetupActivity
import com.explapp.shortcut.tools.ScreenCaptureActivity
import com.explapp.shortcut.tools.PersistentScreenCaptureService
import com.explapp.shortcut.tools.ToolCatalog
import com.explapp.shortcut.tools.ToolId

class MyAutomationsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val startMode = intent.getStringExtra(EXTRA_START_MODE).orEmpty()
        val routineId = intent.getStringExtra(EXTRA_ROUTINE_ID)
        val templateIndex = intent.getIntExtra(EXTRA_TEMPLATE_INDEX, -1)
        setContent {
            ShortcutTheme {
                MyAutomationsScreen(
                    onBack = ::finish,
                    initialMode = startMode,
                    initialRoutineId = routineId,
                    initialTemplateIndex = templateIndex,
                )
            }
        }
    }

    companion object {
        const val EXTRA_START_MODE = "start_mode"
        const val MODE_CREATE = "create"
        const val MODE_TEMPLATES = "templates"
        const val MODE_SCREENSHOT = "screenshot"
        const val EXTRA_ROUTINE_ID = "routine_id"
        const val EXTRA_TEMPLATE_INDEX = "template_index"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MyAutomationsScreen(
    onBack: () -> Unit,
    initialMode: String = "",
    initialRoutineId: String? = null,
    initialTemplateIndex: Int = -1,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val ar = LocalConfiguration.current.locales[0].language == "ar"
    val store = remember { RoutineStore(context.applicationContext) }
    val scheduler = remember { RoutineScheduler(context.applicationContext) }
    val itemsState = remember { mutableStateListOf<AutomationRoutine>().apply { addAll(store.load()) } }
    var editing by remember(initialRoutineId) {
        mutableStateOf(initialRoutineId?.let { id -> itemsState.firstOrNull { it.id == id } })
    }
    var creating by remember(initialMode) { mutableStateOf(initialMode == MyAutomationsActivity.MODE_CREATE) }
    var showTemplates by remember(initialMode) { mutableStateOf(initialMode == MyAutomationsActivity.MODE_TEMPLATES) }
    var selectedTemplate by remember(initialTemplateIndex, ar) {
        mutableStateOf(
            if (initialTemplateIndex < 0) null
            else RoutineTemplateCatalog.templates().getOrNull(initialTemplateIndex)?.let { template ->
                template.duplicate().copy(name = RoutineTemplateCatalog.title(template, ar))
            },
        )
    }
    var showSimpleScreenshot by remember(initialMode) { mutableStateOf(initialMode == MyAutomationsActivity.MODE_SCREENSHOT) }
    var showDailyScreenshotTelegram by remember { mutableStateOf(false) }
    var showDailyScreenshotTelegramChat by remember { mutableStateOf(false) }
    var showDailyScreenshotPersonal by remember { mutableStateOf(false) }
    var lastDeleted by remember { mutableStateOf<AutomationRoutine?>(null) }
    var pendingDelete by remember { mutableStateOf<AutomationRoutine?>(null) }
    val manualRuns = remember { mutableStateListOf<String>() }
    val progressStore = remember(context) { RoutineProgressStore(context.applicationContext) }
    var progressRefresh by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) progressRefresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val hasDetail = showSimpleScreenshot || selectedTemplate != null || creating || editing != null ||
        showDailyScreenshotTelegram || showDailyScreenshotPersonal || showDailyScreenshotTelegramChat || showTemplates
    BackHandler(enabled = hasDetail) {
        when {
            showSimpleScreenshot -> showSimpleScreenshot = false
            selectedTemplate != null -> { selectedTemplate = null; showTemplates = true }
            creating || editing != null -> { creating = false; editing = null }
            showDailyScreenshotTelegram -> showDailyScreenshotTelegram = false
            showDailyScreenshotPersonal -> showDailyScreenshotPersonal = false
            showDailyScreenshotTelegramChat -> showDailyScreenshotTelegramChat = false
            showTemplates -> showTemplates = false
        }
    }

    fun persist(items: List<AutomationRoutine>): Boolean {
        // Persist first. Never cancel the previous schedule if the write fails.
        return runCatching { store.save(items) }
            .onSuccess {
                itemsState.clear()
                itemsState.addAll(items)
            }
            .onFailure {
                Toast.makeText(
                    context,
                    if (ar) "تعذر حفظ الأتمتة. بقيت البيانات السابقة دون تغيير."
                    else "Could not save automation. Previous data was preserved.",
                    Toast.LENGTH_LONG,
                ).show()
            }.isSuccess
    }

    fun upsert(item: AutomationRoutine) {
        val next = itemsState.toMutableList()
        val index = next.indexOfFirst { it.id == item.id }
        if (index >= 0) next[index] = item else next += item
        if (!persist(next)) return
        Toast.makeText(
            context,
            if (ar) "تم حفظ الأتمتة في القائمة. جارٍ التحقق من الجدولة."
            else "Automation saved in the list. Checking schedule.",
            Toast.LENGTH_LONG,
        ).show()

        // Change AlarmManager entries only after durable storage succeeds.
        scheduler.cancel(item.id)
        if (item.isEnabled && !scheduler.schedule(item)) {
            val paused = item.copy(isEnabled = false)
            val pausedItems = itemsState.map { if (it.id == item.id) paused else it }
            persist(pausedItems)
            Toast.makeText(
                context,
                if (ar) "تعذر جدولة الأتمتة. تم إيقافها لتجنب إظهارها كأنها تعمل."
                else "Scheduling failed. Automation was paused rather than shown as active.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    pendingDelete?.let { routine ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(if (ar) "حذف الأتمتة؟" else "Delete automation?") },
            text = { Text(if (ar) "سيُحذف «${routine.name}» وتُلغى جدولته." else "This removes “${routine.name}” and cancels its schedule.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (persist(itemsState.filterNot { it.id == routine.id })) {
                            scheduler.cancel(routine.id)
                            lastDeleted = routine
                        }
                        pendingDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_routine"),
                ) { Text(if (ar) "حذف" else "Delete") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDelete = null },
                    modifier = Modifier.testTag("dismiss_delete_routine"),
                ) { Text(if (ar) "إلغاء" else "Cancel") }
            },
        )
    }

    when {
        showSimpleScreenshot -> SimpleAppScreenshotWizard(
            onCancel = { showSimpleScreenshot = false },
            onSave = { routine ->
                upsert(routine)
                showSimpleScreenshot = false
            },
        )

        selectedTemplate != null -> RoutineTemplateQuickStart(
            template = requireNotNull(selectedTemplate),
            onCancel = { selectedTemplate = null; showTemplates = true },
            onSave = { routine -> upsert(routine); selectedTemplate = null },
            onAdvanced = { routine -> editing = routine; selectedTemplate = null },
        )

        creating || editing != null -> RoutineBuilderScreen(
            initial = editing,
            onCancel = { creating = false; editing = null },
            onSave = { routine -> upsert(routine); creating = false; editing = null },
        )

        showDailyScreenshotTelegram -> DailyScreenshotTelegramWizard(
            useBot = true,
            onCancel = { showDailyScreenshotTelegram = false },
            onSave = { routine ->
                upsert(routine)
                showDailyScreenshotTelegram = false
            },
        )

        showDailyScreenshotPersonal -> DailyScreenshotTelegramWizard(
            useBot = false,
            usePersonal = true,
            onCancel = { showDailyScreenshotPersonal = false },
            onSave = { routine ->
                upsert(routine)
                showDailyScreenshotPersonal = false
            },
        )

        showDailyScreenshotTelegramChat -> DailyScreenshotTelegramWizard(
            useBot = false,
            onCancel = { showDailyScreenshotTelegramChat = false },
            onSave = { routine ->
                upsert(routine)
                showDailyScreenshotTelegramChat = false
            },
        )

        showTemplates -> RoutineTemplatesScreen(
            onBack = { showTemplates = false },
            onUse = { template ->
                selectedTemplate = template.duplicate().copy(name = RoutineTemplateCatalog.title(template, ar))
                showTemplates = false
            },
        )

        else -> LazyColumn(
            modifier = Modifier.fillMaxSize().navigationBarsPadding().testTag("automation_list"),
            contentPadding = PaddingValues(start = 18.dp, top = 18.dp, end = 18.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (ar) "الأتمتة الخاصة بي" else "My Automations", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                        Text(if (ar) "نشطة ${itemsState.count { it.isEnabled }} • متوقفة ${itemsState.count { !it.isEnabled }}" else "${itemsState.count { it.isEnabled }} active • ${itemsState.count { !it.isEnabled }} paused")
                    }
                    TextButton(onClick = onBack) { Text(if (ar) "رجوع" else "Back") }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { creating = true }, modifier = Modifier.weight(1f)) { Text(if (ar) "اختصار جديد" else "New shortcut") }
                    TextButton(onClick = { showTemplates = true }, modifier = Modifier.weight(1f)) { Text(if (ar) "القوالب" else "Templates") }
                }
            }
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (ar) "فتح تطبيق + حفظ لقطة شاشة بالتاريخ"
                            else "Open app + save dated screenshot",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            if (ar) "يبدأ كاختصار يدوي. اختر التطبيق، ثم يمكنك تعديله لاحقًا ليعمل يوميًا في وقت محدد. تُحفظ اللقطة مع التاريخ والوقت على الصورة، ويُسجل النجاح أو الفشل في سجل التنفيذ."
                            else "Starts as a manual shortcut. Choose the app, then you can edit it later to run daily at a specific time. The screenshot is saved with date/time stamped on the image, and success or failure is recorded in execution history.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = { showSimpleScreenshot = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (ar) "إنشاء هذه الأتمتة" else "Create this automation")
                        }
                    }
                }
            }
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (ar) "1. لقطة شاشة وإرسال تلقائي بواسطة بوت تيليجرام"
                            else "1. Screenshot and auto-send with Telegram bot",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            if (ar) "أدخل المستلم ورمز البوت. يجب أن يكون المستلم قد بدأ محادثة مع البوت، ولا يكفي اسم المستخدم وحده دائمًا."
                            else "Enter a recipient and bot token. The recipient must have started the bot chat; a username alone may not resolve.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = { showDailyScreenshotTelegram = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (ar) "إعداد مهمة البوت" else "Set up bot task")
                        }
                    }
                }
            }
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (ar) "تيليجرام الشخصي — تسجيل الدخول" else "Personal Telegram — account login",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            if (ar) "اتصل بحسابك الشخصي عبر TDLib، ثم أضف معرف المستلم @username وحدد وقت التصوير. يتطلب التشغيل جلسة تسجيل دخول نشطة وموافقة صريحة."
                            else "Authorize your TDLib user account, then choose a @username recipient and screenshot schedule. A live user session and explicit consent are required.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = { showDailyScreenshotPersonal = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (ar) "جدولة الإرسال من حسابي إلى @username" else "Schedule account-to-username sending")
                        }
                        Button(
                            onClick = { context.startActivity(Intent(context, TelegramPersonalSetupActivity::class.java)) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (ar) "إعداد الحساب الشخصي (TDLib)" else "Set up personal account (TDLib)")
                        }
                    }
                }
            }
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (ar) "2. لقطة شاشة ومشاركتها في محادثة تيليجرام عادية"
                            else "2. Screenshot and share to a normal Telegram chat",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            if (ar) "بدون بوت. بعد التقاط الصورة يحاول التطبيق فتح تيليجرام بالصورة مباشرة. إذا منع أندرويد الفتح من الخلفية، يظهر إشعار «فتح تيليجرام» كبديل."
                            else "No bot. After capture, Shortcut tries to open Telegram with the image immediately. If Android blocks background opening, an Open Telegram notification appears as a fallback.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = { showDailyScreenshotTelegramChat = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (ar) "إعداد المحادثة العادية" else "Set up normal chat task")
                        }
                    }
                }
            }
            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (ar) "تقرير Debug اليومي لكل الأتمتات" else "Daily debug log for all automations",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            if (ar) "يشمل كل تشغيل اليوم: يدوي أو مجدول، كل الخطوات، النجاح والفشل، سبب الفشل، المدة، نسخة التطبيق ومعلومات الجهاز. انسخه كاملًا وأرسله لي عند وجود مشكلة."
                            else "Includes every run today: manual or scheduled, every step, success/failure, failure reason, duration, app version, and device info. Copy the full log and send it when something goes wrong.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = {
                                val report = TaskExecutionReporter(context.applicationContext).dailyReport(ar = ar)
                                val clipboard = context.getSystemService(ClipboardManager::class.java)
                                clipboard.setPrimaryClip(ClipData.newPlainText("Shortcut daily debug log", report))
                                Toast.makeText(
                                    context,
                                    if (ar) "تم نسخ تقرير Debug لليوم" else "Today's debug log copied",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (ar) "نسخ تقرير اليوم كاملًا" else "Copy full daily log")
                        }
                    }
                }
            }

            item {
                TextButton(
                    onClick = { context.startActivity(Intent(context, ScheduledTasksManagerActivity::class.java)) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (ar) "المهام المجدولة" else "Scheduled tasks") }
            }
            lastDeleted?.let { deleted ->
                item {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (ar) "تم الحذف" else "Deleted", modifier = Modifier.weight(1f))
                            TextButton(onClick = { upsert(deleted); lastDeleted = null }) { Text(if (ar) "تراجع" else "Undo") }
                        }
                    }
                }
            }
            if (itemsState.isEmpty()) {
                item { Text(if (ar) "لا توجد اختصارات بعد. أنشئ واحدًا أو ابدأ من قالب." else "No shortcuts yet. Create one or start from a template.") }
            }
            items(itemsState, key = { it.id }) { routine ->
                val scheduledWork by remember(context, routine.id) {
                    WorkManager.getInstance(context.applicationContext)
                        .getWorkInfosForUniqueWorkFlow(RoutineWork.uniqueName(routine.id))
                }.collectAsState(initial = emptyList())
                val isRunning = routine.id in manualRuns || scheduledWork.any { it.state == WorkInfo.State.RUNNING }
                val progress = remember(routine.id, isRunning, scheduledWork, progressRefresh) {
                    progressStore.snapshot(routine.id)
                }
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(routine.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    triggerTitle(routine.trigger.type, ar) + " " + routine.trigger.value +
                                        if (routine.trigger.type == RoutineTriggerType.TIME) " • " + repeatSummary(routine.trigger, ar) else "",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    if (ar) "${routine.conditions.size} شروط • ${routine.actions.size} خطوات"
                                    else "${routine.conditions.size} conditions • ${routine.actions.size} steps",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Switch(
                                checked = routine.isEnabled,
                                onCheckedChange = { enabled -> upsert(routine.copy(isEnabled = enabled)) },
                                modifier = Modifier.semantics {
                                    contentDescription = if (ar) "تفعيل أو إيقاف ${routine.name}"
                                    else "Enable or pause ${routine.name}"
                                },
                            )
                        }
                        val availability = if (routine.isEnabled) {
                            if (ar) "نشطة" else "Active"
                        } else {
                            if (ar) "متوقفة" else "Paused"
                        }
                        val lastRun = routineRunLabel(isRunning, progress?.status, ar)
                        Text(
                            listOfNotNull(availability, lastRun).joinToString(" • "),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(enabled = !isRunning, onClick = {
                                // Toasts stay on top of other apps for seconds and can
                                // contaminate screenshots. For capture routines all
                                // progress is reported in execution history/notifications.
                                val capturesScreen = routine.actions.any {
                                    it.type == RoutineActionType.OPEN_APP_SCREENSHOT ||
                                        it.type == RoutineActionType.TAKE_SCREENSHOT
                                }
                                val checkpoint = RoutineProgressStore(context).snapshot(routine.id)
                                if (checkpoint?.status == "UNCERTAIN") {
                                    android.app.AlertDialog.Builder(context)
                                        .setTitle(if (ar) "هذه المهمة معلقة من محاولة سابقة" else "Previous attempt has an uncertain result")
                                        .setMessage(
                                            if (ar) "لا يمكن التأكد من اكتمال الإرسال السابق. محاولة جديدة قد تكرر إرسال الصورة. هل تريد بدء تشغيل جديد بعد مراجعة المستلم؟"
                                            else "The previous send may have completed. Starting again could send a duplicate screenshot. Start a new attempt after verifying the recipient?"
                                        )
                                        .setNegativeButton(if (ar) "إلغاء" else "Cancel", null)
                                        .setPositiveButton(if (ar) "بدء محاولة جديدة" else "Start new attempt") { _, _ ->
                                            // Only explicit user confirmation clears the uncertain
                                            // checkpoint. Never replay an external send automatically.
                                            if (RoutineProgressStore(context).finish(routine.id, com.explapp.shortcut.automation.routines.RoutineRunStatus.FAILED)) {
                                                if (!capturesScreen) {
                                                    Toast.makeText(context, if (ar) "بدأت محاولة جديدة: ${routine.name}" else "Starting new attempt: ${routine.name}", Toast.LENGTH_LONG).show()
                                                }
                                                manualRuns.add(routine.id)
                                                RoutineDispatcher(context).executeAsync(routine, userInitiated = true) { result ->
                                                    (context as? android.app.Activity)?.runOnUiThread {
                                                        manualRuns.remove(routine.id)
                                                        progressRefresh++
                                                        if (!capturesScreen) Toast.makeText(
                                                            context,
                                                            (if (ar) "حالة التشغيل الأولية: " else "Initial execution: ") + result.status.name +
                                                                (if (result.status == com.explapp.shortcut.automation.routines.RoutineRunStatus.PREPARED) {
                                                                    if (ar) " — بانتظار نتيجة التصوير أو الموافقة" else " — waiting for capture or approval"
                                                                } else ""),
                                                            Toast.LENGTH_LONG,
                                                        ).show()
                                                    }
                                                }
                                            } else {
                                                Toast.makeText(context, if (ar) "تعذر إعادة ضبط حالة المهمة" else "Could not reset task state", Toast.LENGTH_LONG).show()
                                            }
                                        }.show()
                                } else {
                                    if (!capturesScreen) {
                                        Toast.makeText(context, if (ar) "بدأ طلب التشغيل: ${routine.name}" else "Run requested: ${routine.name}", Toast.LENGTH_SHORT).show()
                                    }
                                    manualRuns.add(routine.id)
                                    RoutineDispatcher(context).executeAsync(routine, userInitiated = true) { result ->
                                        (context as? android.app.Activity)?.runOnUiThread {
                                            manualRuns.remove(routine.id)
                                            progressRefresh++
                                            if (!capturesScreen) Toast.makeText(
                                                context,
                                                (if (ar) "حالة التشغيل الأولية: " else "Initial execution: ") + result.status.name +
                                                    (if (result.status == com.explapp.shortcut.automation.routines.RoutineRunStatus.PREPARED) {
                                                        if (ar) " — بانتظار إكمال التصوير أو الصلاحية" else " — awaiting capture or permission"
                                                    } else ""),
                                                Toast.LENGTH_LONG,
                                            ).show()
                                        }
                                    }
                                }
                            }) { Text(if (ar) "تشغيل" else "Run") }
                            TextButton(onClick = {
                                RoutineWork.cancel(context, routine.id)
                                progressRefresh++
                                Toast.makeText(context, if (ar) "أُلغي العمل المجدول؛ قد يكتمل الإجراء الجاري" else "Queued work cancelled; current action may finish", Toast.LENGTH_LONG).show()
                            }) { Text(if (ar) "إلغاء" else "Cancel") }
                            TextButton(onClick = { editing = routine }) { Text(if (ar) "تعديل" else "Edit") }
                            TextButton(onClick = { upsert(routine.duplicate()) }) { Text(if (ar) "نسخ" else "Copy") }
                            TextButton(
                                onClick = { pendingDelete = routine },
                                modifier = Modifier.testTag("delete_routine:${routine.id}"),
                            ) { Text(if (ar) "حذف" else "Delete") }
                        }
                        progress?.lastCompletedActionIndex?.takeIf { it >= 0 }?.let { step ->
                            Text(
                                if (ar) "آخر خطوة مكتملة: ${step + 1}" else "Last completed step: ${step + 1}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (routine.trigger.type == RoutineTriggerType.NFC) {
                            TextButton(onClick = {
                                context.startActivity(Intent(context, NfcSetupActivity::class.java).putExtra(NfcSetupActivity.EXTRA_ROUTINE_ID, routine.id))
                            }) { Text(if (ar) "كتابة وسم NFC" else "Write NFC tag") }
                        }
                    }
                }
            }
        }
    }
}

internal fun routineRunLabel(running: Boolean, lastStatus: String?, ar: Boolean): String? =
    when {
        running -> if (ar) "قيد التنفيذ" else "Running"
        lastStatus == "SUCCESS" -> if (ar) "نجح آخر تشغيل" else "Last run succeeded"
        lastStatus == "FAILED" -> if (ar) "فشل آخر تشغيل" else "Last run failed"
        lastStatus == "UNCERTAIN" -> if (ar) "آخر تشغيل يحتاج مراجعة" else "Last run needs review"
        else -> null
    }

@Composable
private fun DailyScreenshotTelegramWizard(
    useBot: Boolean,
    usePersonal: Boolean = false,
    onCancel: () -> Unit,
    onSave: (AutomationRoutine) -> Unit,
) {
    val context = LocalContext.current
    val ar = LocalConfiguration.current.locales[0].language == "ar"
    val installedApps = remember(context) { InstalledAppRepository(context).loadLaunchableApps() }

    var shortcutName by remember { mutableStateOf("") }
    var time by remember { mutableStateOf("") }
    var manualPersonal by remember { mutableStateOf(false) }
    var repeat by remember { mutableStateOf(RoutineRepeat.DAILY) }
    var repeatValue by remember { mutableStateOf("") }
    var appPackage by remember { mutableStateOf("") }
    var delayMs by remember { mutableStateOf("3000") }
    var botToken by remember { mutableStateOf("") }
    var chatId by remember { mutableStateOf("") }
    var personalUsername by remember { mutableStateOf("") }
    var personalConsent by remember { mutableStateOf(false) }
    var personalRecipientVerified by remember { mutableStateOf(false) }
    var destinationStatus by remember { mutableStateOf<String?>(null) }
    var caption by remember { mutableStateOf("") }
    var keepCaptureSession by remember { mutableStateOf(true) }
    var showAppPicker by remember { mutableStateOf(false) }
    var pendingRoutine by remember { mutableStateOf<AutomationRoutine?>(null) }
    var permissionMessage by remember { mutableStateOf<String?>(null) }

    val alarmManager = remember(context) { context.getSystemService(AlarmManager::class.java) }

    fun normalizedTelegramDestination(raw: String): String {
        val value = raw.trim()
        if (value.isBlank()) return ""
        if (value.startsWith("@")) return value
        if (value.matches(Regex("-?\\d+"))) return value
        return "@" + value
    }

    fun telegramDestinationHint(raw: String): String {
        val value = raw.trim()
        if (value.isBlank()) {
            return if (ar) "أدخل اسم المستخدم فقط. يمكنك كتابته مع @ أو بدونها." else "Enter the username only. You can type it with or without @."
        }
        return when {
            value.matches(Regex("-?\\d+")) ->
                if (ar) "هذه قيمة رقمية. الأفضل إدخال اسم المستخدم بدلًا منها." else "This is a numeric value. Prefer entering the username instead."
            else ->
                if (ar) "سيبحث التطبيق عن " + normalizedTelegramDestination(value) + " تلقائيًا."
                else "Shortcut will resolve " + normalizedTelegramDestination(value) + " automatically."
        }
    }

    fun finishSave() {
        val routine = pendingRoutine ?: return
        onSave(routine)
        pendingRoutine = null
    }

    val exactAlarmLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        finishSave()
    }

    fun requestExactAlarmOrSave() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            permissionMessage = if (ar) "فعّل السماح بالمنبهات الدقيقة حتى يبدأ الاختصار أقرب ما يمكن إلى الوقت الذي اخترته." else "Allow exact alarms so the shortcut can start as close as possible to the selected time."
            exactAlarmLauncher.launch(
                Intent(
                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:${context.packageName}"),
                ),
            )
        } else {
            finishSave()
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            requestExactAlarmOrSave()
        } else {
            permissionMessage = if (ar) "يلزم السماح بالإشعارات لأن أندرويد يحتاج أن يعرض لك إشعارًا لتأكيد تصوير الشاشة عند حلول الوقت." else "Notification permission is required because Android must show you a notification to approve screen capture at the scheduled time."
            pendingRoutine = null
        }
    }

    val selectedApp = installedApps.firstOrNull { it.packageName == appPackage }
    val repeatValid = when (repeat) {
        RoutineRepeat.ONCE -> runCatching { java.time.LocalDate.parse(repeatValue) }.isSuccess
        RoutineRepeat.DAILY -> true
        RoutineRepeat.WEEKLY -> repeatValue.toIntOrNull() in 1..7
        RoutineRepeat.MONTHLY -> repeatValue.toIntOrNull() in 1..31
        RoutineRepeat.YEARLY -> runCatching { java.time.MonthDay.parse("--" + repeatValue) }.isSuccess
    }
    val canSave = (!manualPersonal && time.isNotBlank() && repeatValid || usePersonal && manualPersonal) && appPackage.isNotBlank() &&
        (!useBot || (botToken.isNotBlank() && chatId.isNotBlank())) &&
        (!usePersonal || (personalConsent && TelegramPersonalDeliveryPolicy.normalizeUsername(personalUsername) != null))

    LazyColumn(
        Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, top = 18.dp, end = 18.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                if (useBot) {
                    if (ar) "فتح تطبيق يوميًا وإرسال لقطة الشاشة بواسطة بوت تيليجرام"
                    else "Open an app daily and send the screenshot with a Telegram bot"
                } else if (usePersonal) {
                    if (ar) "فتح التطبيق وإرسال الصورة تلقائيًا من حساب تيليجرام الشخصي"
                    else "Open app and auto-send photo from personal Telegram account"
                } else {
                    if (ar) "فتح تطبيق يوميًا ومشاركة لقطة الشاشة في محادثة تيليجرام عادية"
                    else "Open an app daily and share the screenshot to a normal Telegram chat"
                },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
            )
            ClearHint(
                if (useBot) {
                    if (ar) "المسار: الوقت المحدد ← فتح التطبيق ← التقاط الصورة ← العثور على المستخدم من اسمه ← الإرسال بواسطة البوت."
                    else "Flow: scheduled time → open app → capture screenshot → resolve the username → send with the bot."
                } else if (usePersonal) {
                    if (ar) "الوقت المحدد ← فتح التطبيق ← التقاط الصورة ← التحقق من حساب المستلم ← الإرسال من حسابك عبر TDLib. الإرسال لا يُعد ناجحًا دون تأكيد تيليجرام."
                    else "Schedule → open app → capture → verify private recipient → send via your TDLib account. Success requires Telegram confirmation."
                } else {
                    if (ar) "المسار: الوقت المحدد ← فتح التطبيق ← التقاط الصورة ← فتح تيليجرام بالصورة مباشرة إن سمح النظام، وإلا يظهر إشعار «فتح تيليجرام» ← اختيار المحادثة وتأكيد الإرسال."
                    else "Flow: scheduled time → open app → capture screenshot → open Telegram with the image when Android allows it; otherwise show an Open Telegram notification → choose the chat and confirm sending."
                },
                ar,
            )
        }

        item {
            OutlinedTextField(
                value = shortcutName,
                onValueChange = { shortcutName = it },
                label = { Text(if (ar) "اسم الجدولة" else "Schedule name") },
                placeholder = {
                    Text(
                        if (useBot) {
                            if (ar) "مثال: تقرير الصباح إلى البوت" else "Example: Morning report to bot"
                        } else {
                            if (ar) "مثال: لقطة الصباح إلى تيليجرام" else "Example: Morning screenshot to Telegram"
                        },
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (usePersonal) {
            item {
                Text(if (ar) "طريقة التشغيل" else "Run mode", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = manualPersonal,
                        onClick = { manualPersonal = true },
                        label = { Text(if (ar) "تشغيل يدوي" else "Run manually") },
                    )
                    FilterChip(
                        selected = !manualPersonal,
                        onClick = { manualPersonal = false },
                        label = { Text(if (ar) "تشغيل مجدول" else "Scheduled") },
                    )
                }
                if (manualPersonal) ClearHint(
                    if (ar) "لا تحتاج إلى وقت أو تكرار. احفظ المهمة ثم اضغط تشغيل متى تريد. سيتم توثيق المحاولة في سجل Debug."
                    else "No time or repeat needed. Save and tap Run whenever you like. Execution will be recorded in Debug.",
                    ar,
                )
            }
        }
        if (!manualPersonal) {
        item {
            Text(if (ar) "1. الوقت" else "1. Time", fontWeight = FontWeight.Bold)
            val now = Calendar.getInstance()
            val parts = time.split(":")
            val hour = parts.getOrNull(0)?.toIntOrNull() ?: now.get(Calendar.HOUR_OF_DAY)
            val minute = parts.getOrNull(1)?.toIntOrNull() ?: now.get(Calendar.MINUTE)
            Button(
                onClick = {
                    TimePickerDialog(
                        context,
                        { _, h, m -> time = String.format(Locale.US, "%02d:%02d", h, m) },
                        hour,
                        minute,
                        true,
                    ).show()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (time.isBlank()) {
                        if (ar) "اختر الوقت" else "Choose time"
                    } else {
                        (if (ar) "كل يوم الساعة " else "Every day at ") + time
                    },
                )
            }
        }

        item {
            Text(if (ar) "2. التكرار" else "2. Repeat", fontWeight = FontWeight.Bold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(RoutineRepeat.entries) { option ->
                    FilterChip(
                        selected = repeat == option,
                        onClick = {
                            repeat = option
                            val now = Calendar.getInstance()
                            repeatValue = when (option) {
                                RoutineRepeat.ONCE -> String.format(
                                    Locale.US,
                                    "%04d-%02d-%02d",
                                    now.get(Calendar.YEAR),
                                    now.get(Calendar.MONTH) + 1,
                                    now.get(Calendar.DAY_OF_MONTH),
                                )
                                RoutineRepeat.DAILY -> ""
                                RoutineRepeat.WEEKLY -> {
                                    val day = now.get(Calendar.DAY_OF_WEEK)
                                    if (day == Calendar.SUNDAY) "7" else (day - 1).toString()
                                }
                                RoutineRepeat.MONTHLY -> now.get(Calendar.DAY_OF_MONTH).toString()
                                RoutineRepeat.YEARLY -> String.format(
                                    Locale.US,
                                    "%02d-%02d",
                                    now.get(Calendar.MONTH) + 1,
                                    now.get(Calendar.DAY_OF_MONTH),
                                )
                            }
                        },
                        label = { Text(repeatLabel(option, ar)) },
                    )
                }
            }

            when (repeat) {
                RoutineRepeat.ONCE -> {
                    val now = Calendar.getInstance()
                    val parts = repeatValue.split("-")
                    val year = parts.getOrNull(0)?.toIntOrNull() ?: now.get(Calendar.YEAR)
                    val month = parts.getOrNull(1)?.toIntOrNull() ?: (now.get(Calendar.MONTH) + 1)
                    val day = parts.getOrNull(2)?.toIntOrNull() ?: now.get(Calendar.DAY_OF_MONTH)
                    Button(
                        onClick = {
                            DatePickerDialog(
                                context,
                                { _, pickedYear, pickedMonth, pickedDay ->
                                    repeatValue = String.format(Locale.US, "%04d-%02d-%02d", pickedYear, pickedMonth + 1, pickedDay)
                                },
                                year,
                                month - 1,
                                day,
                            ).show()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (repeatValue.isBlank()) {
                                if (ar) "اختر تاريخ التنفيذ" else "Choose run date"
                            } else {
                                (if (ar) "التاريخ: " else "Date: ") + repeatValue
                            },
                        )
                    }
                    ClearHint(
                        if (ar) "سيعمل الاختصار مرة واحدة فقط في هذا التاريخ والوقت."
                        else "The shortcut will run once on this date and time.",
                        ar,
                    )
                }
                RoutineRepeat.DAILY -> ClearHint(
                    if (ar) "سيعمل في الوقت المحدد كل يوم." else "Runs every day at the selected time.",
                    ar,
                )
                RoutineRepeat.WEEKLY -> {
                    Text(if (ar) "يوم الأسبوع" else "Weekday", fontWeight = FontWeight.Bold)
                    val days = if (ar) {
                        listOf("1" to "الاثنين", "2" to "الثلاثاء", "3" to "الأربعاء", "4" to "الخميس", "5" to "الجمعة", "6" to "السبت", "7" to "الأحد")
                    } else {
                        listOf("1" to "Monday", "2" to "Tuesday", "3" to "Wednesday", "4" to "Thursday", "5" to "Friday", "6" to "Saturday", "7" to "Sunday")
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(days) { (stored, label) ->
                            FilterChip(
                                selected = repeatValue == stored,
                                onClick = { repeatValue = stored },
                                label = { Text(label) },
                            )
                        }
                    }
                }
                RoutineRepeat.MONTHLY -> {
                    Text(if (ar) "يوم الشهر" else "Day of month", fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items((1..31).toList()) { day ->
                            FilterChip(
                                selected = repeatValue == day.toString(),
                                onClick = { repeatValue = day.toString() },
                                label = { Text(day.toString()) },
                            )
                        }
                    }
                }
                RoutineRepeat.YEARLY -> {
                    val now = Calendar.getInstance()
                    val parts = repeatValue.split("-")
                    val month = parts.getOrNull(0)?.toIntOrNull() ?: (now.get(Calendar.MONTH) + 1)
                    val day = parts.getOrNull(1)?.toIntOrNull() ?: now.get(Calendar.DAY_OF_MONTH)
                    Button(
                        onClick = {
                            DatePickerDialog(
                                context,
                                { _, _, pickedMonth, pickedDay ->
                                    repeatValue = String.format(Locale.US, "%02d-%02d", pickedMonth + 1, pickedDay)
                                },
                                now.get(Calendar.YEAR),
                                month - 1,
                                day,
                            ).show()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (repeatValue.isBlank()) {
                                if (ar) "اختر التاريخ السنوي" else "Choose yearly date"
                            } else {
                                (if (ar) "التاريخ: " else "Date: ") + repeatValue
                            },
                        )
                    }
                }
            }
        }

        }
        item {
            Text(if (ar) "3. التطبيق" else "3. App", fontWeight = FontWeight.Bold)
            Button(
                onClick = { showAppPicker = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(selectedApp?.label ?: if (ar) "اختر التطبيق المطلوب فتحه" else "Choose the app to open")
            }
            Text(if (ar) "مدة الانتظار قبل التقاط الصورة" else "Wait before taking the screenshot", fontWeight = FontWeight.Bold)
            DelayChips(ar, delayMs) { delayMs = it }
            ClearHint(
                if (ar) "اختر 3 إلى 5 ثوانٍ عادةً حتى يكتمل تحميل شاشة التطبيق قبل التصوير."
                else "Usually 3–5 seconds is enough for the app screen to load before capture.",
                ar,
            )
        }

        item {
            Text(if (ar) "4. لقطة الشاشة" else "4. Screenshot", fontWeight = FontWeight.Bold)
            Text(if (ar) "وضع تصوير الشاشة" else "Screen-capture mode", fontWeight = FontWeight.Bold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        selected = !keepCaptureSession,
                        onClick = { keepCaptureSession = false },
                        label = { Text(if (ar) "موافقة في كل مرة" else "Approve each time") },
                    )
                }
                item {
                    FilterChip(
                        selected = keepCaptureSession,
                        onClick = { keepCaptureSession = true },
                        label = { Text(if (ar) "جلسة تصوير مستمرة" else "Keep capture session active") },
                    )
                }
            }
            if (keepCaptureSession) {
                ClearHint(
                    if (ar) "توافق مرة واحدة الآن، ثم تبقى جلسة تصوير الشاشة نشطة في خدمة أمامية. يمكن للاختصار استخدام الجلسة لاحقًا دون طلب موافقة جديدة ما دامت الجلسة لم تتوقف ولم يُعاد تشغيل الهاتف."
                    else "Approve once now, then Shortcut keeps one foreground screen-capture session active. Scheduled captures can reuse it without asking again while the session remains active.",
                    ar,
                )
                Button(
                    onClick = {
                        context.startActivity(
                            Intent(context, ScreenCaptureActivity::class.java)
                                .putExtra(ScreenCaptureActivity.EXTRA_PERSISTENT_START_ONLY, true),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (PersistentScreenCaptureService.isSessionActive(context)) {
                            if (ar) "جلسة التصوير نشطة" else "Capture session is active"
                        } else {
                            if (ar) "تفعيل جلسة التصوير الآن" else "Activate capture session now"
                        },
                    )
                }
            } else {
                ClearHint(
                    if (ar) "عند كل موعد سيظهر إشعار لتأكيد إذن تصوير الشاشة قبل أن يكمل الاختصار."
                    else "At each scheduled run, a notification asks you to approve screen capture before the shortcut continues.",
                    ar,
                )
            }
        }

        if (useBot) {
            item {
                Text(if (ar) "5. تيليجرام" else "5. Telegram", fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = botToken,
                    onValueChange = { botToken = it },
                    label = { Text(if (ar) "رمز البوت" else "Bot token") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = chatId,
                    onValueChange = {
                        chatId = it
                        destinationStatus = null
                    },
                    label = { Text(if (ar) "اسم مستخدم تيليجرام" else "Telegram username") },
                    placeholder = { Text(if (ar) "مثال: @username" else "Example: @username") },
                    supportingText = {
                        Column {
                            Text(telegramDestinationHint(chatId))
                            destinationStatus?.let { status ->
                                Text(status, fontWeight = FontWeight.Bold)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it },
                    label = { Text(if (ar) "نص الرسالة مع الصورة" else "Message with the image") },
                    placeholder = { Text(if (ar) "مثال: لقطة الشاشة اليومية" else "Example: Daily screenshot") },
                    modifier = Modifier.fillMaxWidth(),
                )
    
                Button(
                    onClick = {
                        Thread {
                            val sender = TelegramBotSender(context)
                            val normalized = normalizedTelegramDestination(chatId)
                            val destination = sender.validateDestination(botToken.trim(), normalized)
                            val result = if (destination.isSuccess) {
                                sender.sendText(
                                    botToken.trim(),
                                    normalized,
                                    if (ar) "رسالة اختبار من تطبيق Shortcut" else "Test message from Shortcut",
                                )
                            } else {
                                destination
                            }
                            (context as? android.app.Activity)?.runOnUiThread {
                                val message = if (result.isSuccess) {
                                    if (ar) "صالح ✓ تم التحقق ووصلت رسالة الاختبار." else "Valid ✓ Verified and test message sent."
                                } else {
                                    val reason = result.exceptionOrNull()?.message.orEmpty()
                                    if (ar) "غير صالح ✗ " + reason else "Invalid ✗ " + reason
                                }
                                destinationStatus = message
                                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                            }
                        }.start()
                    },
                    enabled = botToken.isNotBlank() && chatId.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (ar) "تحقق من اسم المستخدم وأرسل اختبارًا" else "Verify username and send test")
                }
    
                if (keepCaptureSession) {
                    Button(
                        onClick = {
                            val captureIntent = Intent(context, PersistentScreenCaptureService::class.java)
                                .setAction(PersistentScreenCaptureService.ACTION_CAPTURE)
                                .putExtra(PersistentScreenCaptureService.EXTRA_LAUNCH_PACKAGE, appPackage)
                                .putExtra(PersistentScreenCaptureService.EXTRA_CAPTURE_DELAY_MS, delayMs.toLongOrNull() ?: 3_000L)
                                .putExtra(PersistentScreenCaptureService.EXTRA_TELEGRAM_BOT_TOKEN, botToken)
                                .putExtra(PersistentScreenCaptureService.EXTRA_TELEGRAM_CHAT_ID, normalizedTelegramDestination(chatId))
                                .putExtra(PersistentScreenCaptureService.EXTRA_TELEGRAM_CAPTION, caption)
                            ContextCompat.startForegroundService(context, captureIntent)
                            Toast.makeText(
                                context,
                                if (ar) "بدأ اختبار: فتح التطبيق ثم التقاط الشاشة وإرسالها." else "Test started: opening the app, capturing, and sending.",
                                Toast.LENGTH_LONG,
                            ).show()
                        },
                        enabled = appPackage.isNotBlank() &&
                            botToken.isNotBlank() &&
                            chatId.isNotBlank() &&
                            PersistentScreenCaptureService.isSessionActive(context),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (ar) "اختبار لقطة الشاشة والإرسال الآن" else "Test screenshot and send now")
                    }
                    if (!PersistentScreenCaptureService.isSessionActive(context)) {
                        ClearHint(
                            if (ar) "فعّل جلسة تصوير الشاشة أولًا، ثم سيعمل زر الاختبار الكامل."
                            else "Activate the persistent capture session first, then the full test button becomes available.",
                            ar,
                        )
                    }
                }
            }
    
    
        } else if (usePersonal) {
            item {
                Text(if (ar) "5. الإرسال من حسابك الشخصي" else "5. Send from your personal account", fontWeight = FontWeight.Bold)
                Text(
                    if (ar) "حالة تسجيل الدخول: ${TelegramTdlibSession.status()}"
                    else "Telegram login: ${TelegramTdlibSession.status()}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(
                    onClick = { context.startActivity(Intent(context, TelegramPersonalSetupActivity::class.java)) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (ar) "تسجيل الدخول / إدارة TDLib" else "Login / manage TDLib") }
                OutlinedTextField(
                    value = personalUsername,
                    onValueChange = { personalUsername = it; personalRecipientVerified = false },
                    label = { Text(if (ar) "معرف الشخص المستلم" else "Recipient username") },
                    placeholder = { Text("@username") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        val normalized = TelegramPersonalDeliveryPolicy.normalizeUsername(personalUsername)
                        if (normalized == null) {
                            destinationStatus = if (ar) "المعرّف غير صالح" else "Invalid username"
                        } else {
                            Thread {
                                val found = TelegramTdlibSession.resolvePrivateRecipient(normalized) != null
                                (context as? android.app.Activity)?.runOnUiThread {
                                    personalRecipientVerified = found
                                    destinationStatus = if (found) {
                                        if (ar) "تم التحقق من الحساب الشخصي ✓" else "Private recipient verified ✓"
                                    } else {
                                        if (ar) "تعذر التحقق. تأكد من الاتصال والمعرف." else "Could not verify recipient; check login and username."
                                    }
                                }
                            }.start()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (ar) "تحقق من @username" else "Verify @username") }
                destinationStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (!TelegramTdlibSession.isAuthorized()) {
                    Text(
                        if (ar) "يمكن حفظ المهمة الآن، لكن الإرسال لن يعمل حتى تسجّل الدخول إلى حساب تيليجرام."
                        else "You can save now, but sending requires signing in to your Telegram account.",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it },
                    label = { Text(if (ar) "رسالة مع الصورة (اختياري)" else "Photo caption (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = personalConsent, onCheckedChange = { personalConsent = it })
                    Text(
                        if (ar) "أوافق صراحة على الإرسال التلقائي من حسابي إلى الشخص المحدد عند الموعد."
                        else "I explicitly authorize automatic sending from my account to this recipient at scheduled times.",
                    )
                }
                ClearHint(
                    if (ar) "يتطلب التشغيل حساب TDLib متصلًا وجلسة تصوير شاشة مستمرة. بعد إعادة تشغيل الهاتف قد تحتاج إلى إعادة الاتصال وتفعيل التصوير."
                    else "A connected TDLib user session and active persistent capture session are required. After reboot, reconnect and reactivate capture if necessary.",
                    ar,
                )
            }
        } else {
            item {
                Text(if (ar) "3. تيليجرام" else "3. Telegram", fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it },
                    label = { Text(if (ar) "نص اختياري مع الصورة" else "Optional text with the image") },
                    placeholder = { Text(if (ar) "مثال: لقطة الشاشة اليومية" else "Example: Daily screenshot") },
                    modifier = Modifier.fillMaxWidth(),
                )
                ClearHint(
                    if (ar) "هذه المهمة لا تستخدم بوت. لا يمكن لأندرويد إجبار تيليجرام على الإرسال إلى شخص محدد من حسابك الشخصي بدون تدخل منك. بعد التقاط الصورة اضغط إشعار فتح تيليجرام، اختر المحادثة، ثم اضغط إرسال."
                    else "This task does not use a bot. Android cannot force Telegram to send from your personal account to a specific person without your confirmation. After capture, tap the Telegram notification, choose the chat, then tap Send.",
                    ar,
                )
            }
        }

        item {
            ClearHint(
                if (keepCaptureSession) {
                    if (ar) "إذا كانت الجلسة المستمرة نشطة فلن تحتاج لموافقة جديدة عند كل موعد. إذا توقفت الجلسة أو أُعيد تشغيل الهاتف، سيظهر إشعار لإعادة تفعيلها."
                    else "While the persistent session is active, scheduled runs do not need fresh capture approval. If the session stops or the phone restarts, Shortcut will ask you to reactivate it."
                } else {
                    if (ar) "عند حلول الوقت سيظهر إشعار؛ اضغط عليه ووافق على إذن تصوير الشاشة، ثم يكمل التطبيق الفتح والتصوير والإرسال."
                    else "At the scheduled time you will get a notification; tap it and approve screen capture, then Shortcut continues with opening, capture, and sending."
                },
                ar,
            )
        }

        permissionMessage?.let { message ->
            item {
                Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }

        item {
            if (!canSave) {
                val missing = buildList {
                    if (!manualPersonal && time.isBlank()) add(if (ar) "الوقت" else "time")
                    if (appPackage.isBlank()) add(if (ar) "التطبيق" else "app")
                    if (!manualPersonal && !repeatValid) add(if (ar) "التكرار أو التاريخ" else "repeat/date")
                    if (usePersonal) {
                        if (TelegramPersonalDeliveryPolicy.normalizeUsername(personalUsername) == null) add("@username")
                        if (!personalConsent) add(if (ar) "الموافقة على الإرسال" else "sending consent")
                    }
                    if (useBot && (botToken.isBlank() || chatId.isBlank())) add(if (ar) "بيانات البوت" else "bot details")
                }
                Text(
                    (if (ar) "لتمكين زر الحفظ أكمل: " else "To enable Save, complete: ") + missing.joinToString("، "),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Text(
                    if (ar) "البيانات جاهزة. اضغط حفظ الأتمتة لإضافتها إلى القائمة."
                    else "Ready. Tap Save automation to add it to your list.",
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                    Text(if (ar) "إلغاء" else "Cancel")
                }
                Button(
                    onClick = {
                        val routine = AutomationRoutine(
                            name = shortcutName.ifBlank {
                                if (usePersonal && manualPersonal) {
                                    if (ar) "تيليجرام الشخصي — تشغيل يدوي" else "Personal Telegram — manual"
                                } else if (useBot) {
                                    if (ar) "لقطة مجدولة إلى تيليجرام بواسطة البوت" else "Scheduled screenshot to Telegram bot"
                                } else {
                                    if (usePersonal) {
                                    if (ar) "لقطة مجدولة من حسابي الشخصي إلى تيليجرام" else "Scheduled screenshot from my personal Telegram"
                                } else {
                                    if (ar) "لقطة مجدولة إلى محادثة تيليجرام عادية" else "Scheduled screenshot to normal Telegram chat"
                                }
                                }
                            },
                            trigger = RoutineTrigger(
                                type = if (manualPersonal) RoutineTriggerType.MANUAL else RoutineTriggerType.TIME,
                                value = if (manualPersonal) "" else time,
                                repeat = repeat,
                                repeatValue = repeatValue,
                            ),
                            actions = if (usePersonal) {
                                listOf(
                                    RoutineAction(
                                        type = RoutineActionType.OPEN_APP_SCREENSHOT,
                                        value = appPackage,
                                        secondaryValue = delayMs,
                                        parameters = mapOf(
                                            "persistentCapture" to keepCaptureSession.toString(),
                                            "telegramPersonalUsername" to TelegramPersonalDeliveryPolicy.normalizeUsername(personalUsername).orEmpty(),
                                            "telegramCaption" to caption,
                                            "shareAnyApp" to "false",
                                            "stampDateTime" to "true",
                                        ),
                                    ),
                                )
                            } else if (useBot) {
                                listOf(
                                    RoutineAction(
                                        type = RoutineActionType.OPEN_APP_SCREENSHOT,
                                        value = appPackage,
                                        secondaryValue = delayMs,
                                        parameters = mapOf(
                                            "persistentCapture" to keepCaptureSession.toString(),
                                            "telegramBotToken" to botToken.trim(),
                                            "telegramChatId" to normalizedTelegramDestination(chatId),
                                            "telegramCaption" to caption,
                                            "stampDateTime" to "true",
                                        ),
                                    ),
                                )
                            } else {
                                listOf(
                                    RoutineAction(
                                        type = RoutineActionType.OPEN_APP_SCREENSHOT,
                                        value = appPackage,
                                        secondaryValue = delayMs,
                                        parameters = mapOf(
                                            "persistentCapture" to keepCaptureSession.toString(),
                                            "normalTelegramShare" to "true",
                                            "telegramCaption" to caption,
                                        ),
                                    ),
                                )
                            },
                        )
                        // The user's explicit Save must commit first: permissions and
                        // live Telegram verification are execution prerequisites, not
                        // reasons to silently lose the automation.
                        permissionMessage = null
                        onSave(routine)
                    },
                    enabled = canSave,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (ar) "حفظ الأتمتة" else "Save automation")
                }
            }
        }
    }

    if (showAppPicker) {
        var appPickerSearch by remember { mutableStateOf("") }
        val filteredApps = installedApps.filter { app ->
            appPickerSearch.isBlank() || app.label.contains(appPickerSearch, ignoreCase = true) ||
                app.packageName.contains(appPickerSearch, ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { showAppPicker = false },
            title = { Text(if (ar) "اختر التطبيق" else "Choose app") },
            text = {
                Column {
                    OutlinedTextField(
                        value = appPickerSearch,
                        onValueChange = { appPickerSearch = it },
                        label = { Text(if (ar) "بحث عن تطبيق" else "Search apps") },
                        placeholder = { Text(if (ar) "اكتب اسم التطبيق" else "Type an app name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (filteredApps.isEmpty()) Text(if (ar) "لا توجد نتائج" else "No matching apps")
                    LazyColumn {
                        items(filteredApps, key = { it.packageName }) { app ->
                        TextButton(
                            onClick = {
                                appPackage = app.packageName
                                showAppPicker = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(app.label)
                        }
                    }
                }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppPicker = false }) {
                    Text(if (ar) "إلغاء" else "Cancel")
                }
            },
        )
    }
}

@Composable
private fun SimpleAppScreenshotWizard(
    onCancel: () -> Unit,
    onSave: (AutomationRoutine) -> Unit,
) {
    val context = LocalContext.current
    val ar = LocalConfiguration.current.locales[0].language == "ar"
    val lifecycleOwner = LocalLifecycleOwner.current
    val installedApps = remember(context) { InstalledAppRepository(context).loadLaunchableApps() }
    val alarmManager = remember(context) { context.getSystemService(AlarmManager::class.java) }
    var captureSessionRefresh by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) captureSessionRefresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var name by remember { mutableStateOf(if (ar) "لقطة تطبيق بالتاريخ" else "Dated app screenshot") }
    var appPackage by remember { mutableStateOf("") }
    var scheduled by remember { mutableStateOf(false) }
    var time by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf(RoutineRepeat.DAILY) }
    var repeatValue by remember { mutableStateOf("") }
    var delayMs by remember { mutableStateOf("2000") }
    var shareAfterSave by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var pendingRoutine by remember { mutableStateOf<AutomationRoutine?>(null) }
    var permissionMessage by remember { mutableStateOf<String?>(null) }

    fun finishSave() {
        pendingRoutine?.let(onSave)
        pendingRoutine = null
    }

    val exactAlarmLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        finishSave()
    }

    fun requestExactAlarmOrSave() {
        if (
            scheduled &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !alarmManager.canScheduleExactAlarms()
        ) {
            permissionMessage = if (ar) {
                "فعّل السماح بالمنبهات الدقيقة حتى تعمل الأتمتة في الوقت الذي اخترته."
            } else {
                "Allow exact alarms so the automation can run at the selected time."
            }
            exactAlarmLauncher.launch(
                Intent(
                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:${context.packageName}"),
                ),
            )
        } else {
            finishSave()
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted && shareAfterSave) {
            pendingRoutine = null
            permissionMessage = if (ar) {
                "يلزم السماح بالإشعارات لخيار المشاركة، لأن التطبيق يعرض إشعارًا موثوقًا بعد حفظ الصورة لفتح قائمة المشاركة."
            } else {
                "Notification permission is required for sharing because Shortcut uses a reliable notification after saving the screenshot to open the share sheet."
            }
        } else {
            requestExactAlarmOrSave()
        }
    }

    fun saveRoutine(routine: AutomationRoutine) {
        pendingRoutine = routine
        permissionMessage = null
        val needsNotifications = (scheduled || shareAfterSave) && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsNotifications) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            requestExactAlarmOrSave()
        }
    }

    val selectedApp = installedApps.firstOrNull { it.packageName == appPackage }
    val repeatValid = when (repeat) {
        RoutineRepeat.ONCE -> runCatching { java.time.LocalDate.parse(repeatValue) }.isSuccess
        RoutineRepeat.DAILY -> true
        RoutineRepeat.WEEKLY -> repeatValue.toIntOrNull() in 1..7
        RoutineRepeat.MONTHLY,
        RoutineRepeat.YEARLY,
        -> false
    }
    val captureSessionReady = remember(captureSessionRefresh) {
        PersistentScreenCaptureService.isSessionActive(context)
    }
    val canSave = appPackage.isNotBlank() &&
        (!scheduled || (time.isNotBlank() && repeatValid && captureSessionReady))

    LazyColumn(
        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, top = 18.dp, end = 18.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                if (ar) "فتح تطبيق + لقطة شاشة" else "Open app + screenshot",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                if (ar) "شاشة مبسطة: اختر التطبيق وطريقة التشغيل فقط. التاريخ والوقت يُكتبان على الصورة تلقائيًا."
                else "Simple setup: choose the app and how it runs. Date and time are stamped on the image automatically.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        item {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(if (ar) "اسم الأتمتة" else "Automation name") },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item {
            Text(if (ar) "التطبيق" else "App", fontWeight = FontWeight.Bold)
            Button(
                onClick = { showAppPicker = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(selectedApp?.label ?: if (ar) "اختر التطبيق" else "Choose app")
            }
        }

        item {
            Text(if (ar) "طريقة التشغيل" else "Run mode", fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !scheduled,
                    onClick = { scheduled = false },
                    label = { Text(if (ar) "يدوي" else "Manual") },
                )
                FilterChip(
                    selected = scheduled,
                    onClick = { scheduled = true },
                    label = { Text(if (ar) "بموعد" else "Scheduled") },
                )
            }
            Text(
                if (!scheduled) {
                    if (ar) "تشغّل الأتمتة بنفسك وقتما تريد."
                    else "Run it yourself whenever you want."
                } else {
                    if (ar) "تعمل تلقائيًا حسب الوقت والتكرار أدناه."
                    else "Runs automatically using the time and repeat settings below."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (scheduled) {
            item {
                Text(if (ar) "الوقت" else "Time", fontWeight = FontWeight.Bold)
                val now = Calendar.getInstance()
                val parts = time.split(":")
                val hour = parts.getOrNull(0)?.toIntOrNull() ?: now.get(Calendar.HOUR_OF_DAY)
                val minute = parts.getOrNull(1)?.toIntOrNull() ?: now.get(Calendar.MINUTE)
                Button(
                    onClick = {
                        TimePickerDialog(
                            context,
                            { _, h, m -> time = String.format(Locale.US, "%02d:%02d", h, m) },
                            hour,
                            minute,
                            true,
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (time.isBlank()) {
                        if (ar) "اختر الوقت" else "Choose time"
                    } else {
                        (if (ar) "الوقت: " else "Time: ") + time
                    })
                }
            }

            item {
                Text(if (ar) "التكرار" else "Repeat", fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(RoutineRepeat.ONCE, RoutineRepeat.DAILY, RoutineRepeat.WEEKLY).forEach { option ->
                        FilterChip(
                            selected = repeat == option,
                            onClick = {
                                repeat = option
                                if (option == RoutineRepeat.DAILY) repeatValue = ""
                            },
                            label = { Text(repeatLabel(option, ar)) },
                        )
                    }
                }

                when (repeat) {
                    RoutineRepeat.ONCE -> {
                        val now = Calendar.getInstance()
                        val parts = repeatValue.split("-")
                        val year = parts.getOrNull(0)?.toIntOrNull() ?: now.get(Calendar.YEAR)
                        val month = parts.getOrNull(1)?.toIntOrNull() ?: now.get(Calendar.MONTH) + 1
                        val day = parts.getOrNull(2)?.toIntOrNull() ?: now.get(Calendar.DAY_OF_MONTH)
                        Button(
                            onClick = {
                                DatePickerDialog(
                                    context,
                                    { _, y, m, d ->
                                        repeatValue = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)
                                    },
                                    year,
                                    month - 1,
                                    day,
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (repeatValue.isBlank()) {
                                    if (ar) "اختر التاريخ" else "Choose date"
                                } else {
                                    (if (ar) "التاريخ: " else "Date: ") + repeatValue
                                },
                            )
                        }
                    }
                    RoutineRepeat.WEEKLY -> {
                        val days = if (ar) {
                            listOf("1" to "الاثنين", "2" to "الثلاثاء", "3" to "الأربعاء", "4" to "الخميس", "5" to "الجمعة", "6" to "السبت", "7" to "الأحد")
                        } else {
                            listOf("1" to "Mon", "2" to "Tue", "3" to "Wed", "4" to "Thu", "5" to "Fri", "6" to "Sat", "7" to "Sun")
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(days) { (stored, label) ->
                                FilterChip(
                                    selected = repeatValue == stored,
                                    onClick = { repeatValue = stored },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                    else -> Unit
                }
            }

            item {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            if (ar) "التصوير المجدول" else "Scheduled capture",
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            if (ar) "للتشغيل التلقائي يجب تفعيل جلسة تصوير الشاشة أولًا. لن يسمح التطبيق بحفظ المهمة المجدولة قبل تفعيلها، حتى لا تُحفظ أتمتة لا تستطيع التصوير."
                            else "Automatic runs require an active screen-capture session. Shortcut will not save the scheduled task until it is activated, preventing a schedule that cannot capture.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = {
                                context.startActivity(
                                    Intent(context, ScreenCaptureActivity::class.java)
                                        .putExtra(ScreenCaptureActivity.EXTRA_PERSISTENT_START_ONLY, true),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (captureSessionReady) {
                                    if (ar) "✓ جلسة التصوير نشطة" else "✓ Capture session active"
                                } else {
                                    if (ar) "تفعيل جلسة التصوير أولًا" else "Activate capture session first"
                                },
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(if (ar) "الانتظار قبل التصوير" else "Wait before capture", fontWeight = FontWeight.Bold)
            DelayChips(ar, delayMs) { delayMs = it }
        }

        item {
            Text(if (ar) "بعد التقاط الصورة" else "After capture", fontWeight = FontWeight.Bold)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = !shareAfterSave,
                    onClick = { shareAfterSave = false },
                    label = { Text(if (ar) "حفظ الصورة فقط" else "Save screenshot only") },
                )
                FilterChip(
                    selected = shareAfterSave,
                    onClick = { shareAfterSave = true },
                    label = { Text(if (ar) "حفظ ثم مشاركة مع أي تطبيق" else "Save then share with any app") },
                )
            }
            Text(
                if (ar) "اسم الملف يحتوي التاريخ والوقت، كما يظهر التاريخ والوقت داخل الصورة نفسها."
                else "The file name includes the date/time, and the date/time is also stamped on the image itself.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (scheduled && !captureSessionReady) {
            item {
                Text(
                    if (ar) "زر الحفظ سيُفعّل بعد تشغيل جلسة تصوير الشاشة."
                    else "Save becomes available after the screen-capture session is activated.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        permissionMessage?.let { message ->
            item {
                Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }

        item {
            val trigger = if (scheduled) {
                RoutineTrigger(
                    type = RoutineTriggerType.TIME,
                    value = time,
                    repeat = repeat,
                    repeatValue = repeatValue,
                )
            } else {
                RoutineTrigger(RoutineTriggerType.MANUAL)
            }
            val routine = AutomationRoutine(
                name = name.ifBlank { if (ar) "لقطة تطبيق بالتاريخ" else "Dated app screenshot" },
                trigger = trigger,
                actions = listOf(
                    RoutineAction(
                        type = RoutineActionType.OPEN_APP_SCREENSHOT,
                        value = appPackage,
                        secondaryValue = delayMs,
                        parameters = mapOf(
                            "stampDateTime" to "true",
                            "persistentCapture" to scheduled.toString(),
                            "shareAnyApp" to shareAfterSave.toString(),
                        ),
                    ),
                ),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                    Text(if (ar) "إلغاء" else "Cancel")
                }
                Button(
                    onClick = { saveRoutine(routine) },
                    enabled = canSave,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (ar) "حفظ" else "Save")
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (showAppPicker) {
        var appPickerSearch by remember { mutableStateOf("") }
        val filteredApps = installedApps.filter { app ->
            appPickerSearch.isBlank() || app.label.contains(appPickerSearch, ignoreCase = true) ||
                app.packageName.contains(appPickerSearch, ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { showAppPicker = false },
            title = { Text(if (ar) "اختر التطبيق" else "Choose app") },
            text = {
                Column {
                    OutlinedTextField(
                        value = appPickerSearch,
                        onValueChange = { appPickerSearch = it },
                        label = { Text(if (ar) "بحث عن تطبيق" else "Search apps") },
                        placeholder = { Text(if (ar) "اكتب اسم التطبيق" else "Type an app name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (filteredApps.isEmpty()) Text(if (ar) "لا توجد نتائج" else "No matching apps")
                    LazyColumn {
                        items(filteredApps, key = { it.packageName }) { app ->
                        TextButton(
                            onClick = {
                                appPackage = app.packageName
                                showAppPicker = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(app.label)
                        }
                    }
                }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppPicker = false }) {
                    Text(if (ar) "إلغاء" else "Cancel")
                }
            },
        )
    }
}

@Composable
private fun RoutineBuilderScreen(
    initial: AutomationRoutine?,
    onCancel: () -> Unit,
    onSave: (AutomationRoutine) -> Unit,
) {
    val context = LocalContext.current
    val ar = LocalConfiguration.current.locales[0].language == "ar"
    val alarmManager = remember(context) { context.getSystemService(AlarmManager::class.java) }
    val installedApps = remember(context) { InstalledAppRepository(context).loadLaunchableApps() }
    val stableId = remember(initial?.id) { initial?.id ?: java.util.UUID.randomUUID().toString() }

    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var triggerType by remember(initial?.id) { mutableStateOf(initial?.trigger?.type ?: RoutineTriggerType.MANUAL) }
    var triggerValue by remember(initial?.id) { mutableStateOf(initial?.trigger?.value.orEmpty()) }
    var triggerRepeat by remember(initial?.id) { mutableStateOf(initial?.trigger?.repeat ?: RoutineRepeat.DAILY) }
    var triggerRepeatValue by remember(initial?.id) { mutableStateOf(initial?.trigger?.repeatValue.orEmpty()) }
    val conditions = remember(initial?.id) { mutableStateListOf<RoutineCondition>().apply { addAll(initial?.conditions.orEmpty()) } }
    val actions = remember(initial?.id) { mutableStateListOf<RoutineAction>().apply { addAll(initial?.actions.orEmpty()) } }

    var conditionType by remember { mutableStateOf(RoutineConditionType.BATTERY_ABOVE) }
    var conditionValue by remember { mutableStateOf("") }
    var conditionSecondary by remember { mutableStateOf("") }

    // A one-action template should edit its actual configured action.
    // Do not show an unrelated empty "Open app" form.
    val initialStep = remember(initial?.id) { initial?.actions?.singleOrNull() }
    var actionType by remember(initial?.id) { mutableStateOf(initialStep?.type ?: RoutineActionType.OPEN_APP) }
    var value by remember(initial?.id) { mutableStateOf(initialStep?.value.orEmpty()) }
    var secondary by remember(initial?.id) { mutableStateOf(initialStep?.secondaryValue.orEmpty()) }
    var params by remember(initial?.id) { mutableStateOf<Map<String, String>>(initialStep?.parameters ?: emptyMap()) }
    var continueOnError by remember(initial?.id) { mutableStateOf(initialStep?.continueOnError ?: false) }
    var showAdvancedActionOptions by remember { mutableStateOf(false) }
    var editingActionRef by remember(initial?.id) { mutableStateOf<RoutineAction?>(initialStep) }
    var lastRemovedAction by remember { mutableStateOf<Pair<Int, RoutineAction>?>(null) }
    var actionSearch by remember { mutableStateOf("") }
    var preflightExpanded by remember { mutableStateOf(true) }

    var pendingRoutine by remember { mutableStateOf<AutomationRoutine?>(null) }
    var permissionError by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var showActionPicker by remember { mutableStateOf(false) }
    var actionPickerSearch by remember { mutableStateOf("") }
    var showToolPicker by remember { mutableStateOf(false) }
    var toolPickerSearch by remember { mutableStateOf("") }

    val shareFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { selected ->
        if (selected != null) {
            val retained = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    selected, Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                true
            }.getOrDefault(false)
            value = selected.toString()
            params = params + ("mime" to (context.contentResolver.getType(selected) ?: "*/*"))
            Toast.makeText(
                context,
                if (retained) {
                    if (ar) "تم اختيار الملف وسيبقى متاحًا للاختصار" else "File selected and permission saved"
                } else {
                    if (ar) "تم اختيار الملف، لكن قد تحتاج اختياره مجددًا لاحقًا" else "Selected; permission may need renewal later"
                },
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    val botAttachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { selected ->
        if (selected != null) {
            val retained = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    selected, Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                true
            }.getOrDefault(false)
            params = params + ("attachment" to selected.toString())
            Toast.makeText(context, if (retained) {
                if (ar) "تم حفظ الملف المرفق وصلاحية الوصول" else "Attachment and permission saved"
            } else {
                if (ar) "تم اختيار الملف؛ قد يلزم السماح بالوصول إليه مجددًا" else "Selected; file access may need renewed permission"
            }, Toast.LENGTH_LONG).show()
        }
    }

    fun resetActionEditor() {
        showAdvancedActionOptions = false
        value = ""
        secondary = ""
        params = emptyMap()
        continueOnError = false
        editingActionRef = null
    }

    fun finishPendingSave() {
        pendingRoutine?.let(onSave)
        pendingRoutine = null
        permissionError = false
    }

    val exactAlarmLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { finishPendingSave() }

    fun requestExactAlarmOrSave() {
        val routine = pendingRoutine ?: return
        val exactNeeded = RoutinePermissionPolicy.needsExactAlarm(routine.trigger.type)
        val exactGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        if (exactNeeded && !exactGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            exactAlarmLauncher.launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
        } else {
            finishPendingSave()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) requestExactAlarmOrSave() else {
            pendingRoutine = null
            permissionError = true
        }
    }

    fun saveWithNeededPermissions(routine: AutomationRoutine) {
        pendingRoutine = routine
        permissionError = false
        val notificationsNeeded = RoutinePermissionPolicy.needsNotifications(routine.trigger.type, routine.actions)
        val notificationsGranted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (notificationsNeeded && !notificationsGranted && Build.VERSION.SDK_INT >= 33) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            requestExactAlarmOrSave()
        }
    }

    val visibleActionMeta = remember(actionSearch) {
        RoutineCatalog.actions.filter {
            actionSearch.isBlank() ||
                it.titleEn.contains(actionSearch, true) ||
                it.titleAr.contains(actionSearch, true) ||
                it.categoryEn.contains(actionSearch, true) ||
                it.categoryAr.contains(actionSearch, true)
        }
    }

    val previewRoutine = AutomationRoutine(
        id = stableId,
        name = name.ifBlank { if (ar) "اختصار جديد" else "New shortcut" },
        isEnabled = initial?.isEnabled ?: true,
        trigger = RoutineTrigger(
            type = triggerType,
            value = triggerValue,
            repeat = if (triggerType == RoutineTriggerType.TIME) triggerRepeat else RoutineRepeat.DAILY,
            repeatValue = if (triggerType == RoutineTriggerType.TIME) triggerRepeatValue else "",
        ),
        conditions = conditions.toList(),
        actions = actions.toList(),
    )
    val previewReview = RoutineReview.inspect(previewRoutine)

    LazyColumn(
        Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, top = 18.dp, end = 18.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(if (ar) "منشئ الاختصار" else "Shortcut Builder", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
            Text(
                if (ar) "عندما يحدث شيء → تحقق من الشروط → نفّذ الخطوات بالترتيب."
                else "When something happens → check conditions → run steps in order.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        item {
            AutomationBlueprintInputField(
                label = if (ar) "اسم الاختصار" else "Shortcut name",
                value = name,
                placeholder = if (ar) "مثال: تقرير الصباح" else "Example: Morning report",
                supportingText = if (ar) "اختر اسمًا واضحًا للتعرف على الاختصار" else "Choose a recognizable automation name",
                errorText = if (name.isBlank()) {
                    if (ar) "اسم الاختصار مطلوب" else "Shortcut name is required"
                } else null,
                keyboard = AutomationInputKeyboard.TEXT,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth().testTag("routine_builder_name"),
            )
        }

        item {
            SectionTitle(if (ar) "1. عندما" else "1. When")
            Button(
                onClick = {
                    val available = RoutineTriggerType.entries
                    android.app.AlertDialog.Builder(context)
                        .setTitle(if (ar) "اختر وقت أو حدث تشغيل الاختصار" else "Choose when to run")
                        .setSingleChoiceItems(
                            available.map { triggerTitle(it, ar) }.toTypedArray(),
                            available.indexOf(triggerType),
                        ) { dialog, which ->
                            val type = available[which]
                            triggerType = type
                            if (type !in setOf(RoutineTriggerType.TIME, RoutineTriggerType.BATTERY_BELOW, RoutineTriggerType.NFC)) triggerValue = ""
                            dialog.dismiss()
                        }
                        .setNegativeButton(if (ar) "إلغاء" else "Cancel", null)
                        .show()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text((if (ar) "المشغّل: " else "Trigger: ") + triggerTitle(triggerType, ar)) }
            ClearHint(RoutineCatalog.triggerHint(triggerType, ar), ar)
        }

        if (triggerType == RoutineTriggerType.TIME) {
            item {
                val now = Calendar.getInstance()
                val parts = triggerValue.split(":")
                val selectedHour = parts.getOrNull(0)?.toIntOrNull() ?: now.get(Calendar.HOUR_OF_DAY)
                val selectedMinute = parts.getOrNull(1)?.toIntOrNull() ?: now.get(Calendar.MINUTE)
                Button(
                    onClick = {
                        TimePickerDialog(
                            context,
                            { _, hour, minute -> triggerValue = String.format(Locale.US, "%02d:%02d", hour, minute) },
                            selectedHour,
                            selectedMinute,
                            true,
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (triggerValue.isBlank()) {
                            if (ar) "اختر الوقت" else "Choose time"
                        } else {
                            (if (ar) "الوقت المختار: " else "Selected time: ") + triggerValue
                        },
                    )
                }

                Text(if (ar) "التكرار" else "Repeat", fontWeight = FontWeight.Bold)
                Button(
                    onClick = {
                        val available = RoutineRepeat.entries
                        android.app.AlertDialog.Builder(context)
                            .setTitle(if (ar) "اختر التكرار" else "Choose recurrence")
                            .setSingleChoiceItems(
                                available.map { repeatLabel(it, ar) }.toTypedArray(),
                                available.indexOf(triggerRepeat),
                            ) { dialog, which ->
                                val repeat = available[which]
                                triggerRepeat = repeat
                                triggerRepeatValue = when (repeat) {
                                    RoutineRepeat.ONCE -> String.format(Locale.US, "%04d-%02d-%02d",
                                        now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH))
                                    RoutineRepeat.DAILY -> ""
                                    RoutineRepeat.WEEKLY -> {
                                        val iso = now.get(Calendar.DAY_OF_WEEK)
                                        if (iso == Calendar.SUNDAY) "7" else (iso - 1).toString()
                                    }
                                    RoutineRepeat.MONTHLY -> now.get(Calendar.DAY_OF_MONTH).toString()
                                    RoutineRepeat.YEARLY -> String.format(Locale.US, "%02d-%02d",
                                        now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH))
                                }
                                dialog.dismiss()
                            }
                            .setNegativeButton(if (ar) "إلغاء" else "Cancel", null)
                            .show()
                    }, modifier = Modifier.fillMaxWidth(),
                ) { Text((if (ar) "التكرار: " else "Repeat: ") + repeatLabel(triggerRepeat, ar)) }

                when (triggerRepeat) {
                    RoutineRepeat.ONCE -> {
                        val partsDate = triggerRepeatValue.split("-")
                        val year = partsDate.getOrNull(0)?.toIntOrNull() ?: now.get(Calendar.YEAR)
                        val month = partsDate.getOrNull(1)?.toIntOrNull() ?: (now.get(Calendar.MONTH) + 1)
                        val day = partsDate.getOrNull(2)?.toIntOrNull() ?: now.get(Calendar.DAY_OF_MONTH)
                        Button(
                            onClick = {
                                DatePickerDialog(
                                    context,
                                    { _, pickedYear, pickedMonth, pickedDay ->
                                        triggerRepeatValue = String.format(Locale.US, "%04d-%02d-%02d", pickedYear, pickedMonth + 1, pickedDay)
                                    },
                                    year,
                                    month - 1,
                                    day,
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (triggerRepeatValue.isBlank()) {
                                    if (ar) "اختر تاريخ التنفيذ" else "Choose run date"
                                } else {
                                    (if (ar) "التاريخ: " else "Date: ") + triggerRepeatValue
                                },
                            )
                        }
                    }

                    RoutineRepeat.DAILY -> ClearHint(
                        if (ar) "سيعمل الاختصار كل يوم في الوقت المحدد."
                        else "The shortcut will run every day at the selected time.",
                        ar,
                    )

                    RoutineRepeat.WEEKLY -> {
                        Text(if (ar) "اختر يوم الأسبوع" else "Choose weekday", fontWeight = FontWeight.Bold)
                        val days = if (ar) {
                            listOf("1" to "الاثنين", "2" to "الثلاثاء", "3" to "الأربعاء", "4" to "الخميس", "5" to "الجمعة", "6" to "السبت", "7" to "الأحد")
                        } else {
                            listOf("1" to "Monday", "2" to "Tuesday", "3" to "Wednesday", "4" to "Thursday", "5" to "Friday", "6" to "Saturday", "7" to "Sunday")
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(days) { (stored, label) ->
                                FilterChip(
                                    selected = triggerRepeatValue == stored,
                                    onClick = { triggerRepeatValue = stored },
                                    label = { Text(label) },
                                )
                            }
                        }
                        ClearHint(
                            if (ar) "سيعمل مرة كل أسبوع في اليوم والوقت اللذين اخترتهما."
                            else "The shortcut will run once each week on the selected weekday and time.",
                            ar,
                        )
                    }

                    RoutineRepeat.MONTHLY -> {
                        Text(if (ar) "اختر يوم الشهر" else "Choose day of month", fontWeight = FontWeight.Bold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items((1..31).toList()) { day ->
                                FilterChip(
                                    selected = triggerRepeatValue == day.toString(),
                                    onClick = { triggerRepeatValue = day.toString() },
                                    label = { Text(day.toString()) },
                                )
                            }
                        }
                        ClearHint(
                            if (ar) "سيعمل مرة كل شهر في هذا اليوم. إذا لم يوجد هذا اليوم في شهر معيّن، ينتقل إلى الشهر التالي الذي يحتويه."
                            else "Runs once each month on this day. If a month does not contain that day, it skips to the next month that does.",
                            ar,
                        )
                    }

                    RoutineRepeat.YEARLY -> {
                        val monthDay = triggerRepeatValue.split("-")
                        val month = monthDay.getOrNull(0)?.toIntOrNull() ?: (now.get(Calendar.MONTH) + 1)
                        val day = monthDay.getOrNull(1)?.toIntOrNull() ?: now.get(Calendar.DAY_OF_MONTH)
                        Button(
                            onClick = {
                                DatePickerDialog(
                                    context,
                                    { _, _, pickedMonth, pickedDay ->
                                        triggerRepeatValue = String.format(Locale.US, "%02d-%02d", pickedMonth + 1, pickedDay)
                                    },
                                    now.get(Calendar.YEAR),
                                    month - 1,
                                    day,
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (triggerRepeatValue.isBlank()) {
                                    if (ar) "اختر التاريخ السنوي" else "Choose yearly date"
                                } else {
                                    (if (ar) "التاريخ السنوي: " else "Yearly date: ") + triggerRepeatValue
                                },
                            )
                        }
                        ClearHint(
                            if (ar) "سيعمل مرة كل سنة في هذا التاريخ والوقت."
                            else "The shortcut will run once each year on this date and time.",
                            ar,
                        )
                    }
                }

                ClearHint(
                    if (ar) "اضغط لاختيار الوقت من الساعة بدل كتابته يدويًا."
                    else "Tap to choose the time from a clock instead of typing it manually.",
                    ar,
                )
            }
        } else if (triggerType == RoutineTriggerType.BATTERY_BELOW || triggerType == RoutineTriggerType.NFC) {
            item {
                OutlinedTextField(
                    value = triggerValue,
                    onValueChange = { triggerValue = it },
                    label = { Text(triggerValueLabel(triggerType, ar)) },
                    placeholder = { Text(triggerPlaceholder(triggerType, ar)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item {
            SectionTitle(if (ar) "2. شروط اختيارية" else "2. Optional conditions")
            ClearHint(
                if (ar) "الشروط اختيارية. إذا أضفت أكثر من شرط فيجب أن تتحقق جميعها قبل تنفيذ الخطوات. يمكنك سحب الشروط لاحقًا لتغيير ترتيب عرضها."
                else "Conditions are optional. If you add more than one, all must match before the steps run. You can drag conditions later to reorder them.",
                ar,
            )
            Button(
                onClick = {
                    val available = RoutineConditionType.entries
                    android.app.AlertDialog.Builder(context)
                        .setTitle(if (ar) "اختر نوع الشرط" else "Choose condition")
                        .setSingleChoiceItems(
                            available.map { conditionTitle(it, ar) }.toTypedArray(),
                            available.indexOf(conditionType),
                        ) { dialog, which ->
                            conditionType = available[which]
                            conditionValue = ""
                            conditionSecondary = ""
                            dialog.dismiss()
                        }
                        .setNegativeButton(if (ar) "إلغاء" else "Cancel", null)
                        .show()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text((if (ar) "نوع الشرط: " else "Condition: ") + conditionTitle(conditionType, ar)) }
            if (conditionType == RoutineConditionType.VARIABLE_EQUALS || conditionType == RoutineConditionType.VARIABLE_CONTAINS) {
                Text(if (ar) "اختر القيمة التي تريد فحصها" else "Choose the value to check", fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(
                        listOf(
                            "currentDate" to if (ar) "التاريخ الحالي" else "Current date",
                            "currentTime" to if (ar) "الوقت الحالي" else "Current time",
                            "batteryPercent" to if (ar) "نسبة البطارية" else "Battery percentage",
                            "dayOfWeek" to if (ar) "يوم الأسبوع" else "Day of week",
                        ),
                    ) { (storedValue, label) ->
                        FilterChip(
                            selected = conditionValue == storedValue,
                            onClick = { conditionValue = storedValue },
                            label = { Text(label) },
                        )
                    }
                }
            } else if (conditionType == RoutineConditionType.DAY_OF_WEEK) {
                Text(if (ar) "اختر يوم الأسبوع" else "Choose weekday", fontWeight = FontWeight.Bold)
                val dayOptions = if (ar) {
                    listOf("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")
                } else {
                    listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
                }
                Button(
                    onClick = {
                        android.app.AlertDialog.Builder(context)
                            .setTitle(if (ar) "اختر يوم الشرط" else "Choose condition weekday")
                            .setSingleChoiceItems(dayOptions.toTypedArray(),
                                (conditionValue.toIntOrNull() ?: 0) - 1) { dialog, index ->
                                conditionValue = (index + 1).toString()
                                dialog.dismiss()
                            }
                            .setNegativeButton(if (ar) "إلغاء" else "Cancel", null)
                            .show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val day = (conditionValue.toIntOrNull() ?: 0) - 1
                    Text(if (day in dayOptions.indices) dayOptions[day]
                        else if (ar) "اضغط لاختيار اليوم" else "Tap to choose day")
                }
            } else {
                OutlinedTextField(
                    value = conditionValue,
                    onValueChange = { conditionValue = it },
                    label = { Text(conditionValueLabel(conditionType, ar)) },
                    placeholder = { Text(conditionValueHint(conditionType, ar)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            ClearHint(conditionHint(conditionType, ar), ar)
            if (conditionType == RoutineConditionType.VARIABLE_EQUALS || conditionType == RoutineConditionType.VARIABLE_CONTAINS) {
                OutlinedTextField(
                    value = conditionSecondary,
                    onValueChange = { conditionSecondary = it },
                    label = { Text(if (ar) "القيمة المتوقعة" else "Expected value") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            TextButton(
                onClick = {
                    conditions += RoutineCondition(conditionType, conditionValue, conditionSecondary)
                    conditionValue = ""
                    conditionSecondary = ""
                },
                enabled = RoutineCondition(conditionType, conditionValue, conditionSecondary).isValid(),
            ) { Text(if (ar) "+ إضافة شرط" else "+ Add condition") }
        }

        itemsIndexed(conditions) { index, condition ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ReorderHandle(
                            ar = ar,
                            index = index,
                            size = conditions.size,
                            onMove = { from, to ->
                                val moved = conditions.removeAt(from)
                                conditions.add(to, moved)
                            },
                        )
                        Text(conditionDisplay(condition, ar), modifier = Modifier.weight(1f))
                        TextButton(onClick = { conditions.remove(condition) }) { Text(if (ar) "حذف" else "Remove") }
                    }
                }
            }
        }

        item {
            SectionTitle(if (ar) "3. نفّذ" else "3. Do")
            ClearHint(
                if (ar) "أضف ما تحتاجه من خطوات. ينفذ التطبيق الخطوات من الأعلى إلى الأسفل. اضغط مطولًا على مقبض السحب بجانب أي خطوة واسحبها لتغيير مكانها."
                else "Add as many steps as you need. Steps run from top to bottom. Long-press the drag handle beside a step and drag it to reorder.",
                ar,
            )
            if (actions.isNotEmpty()) {
                Text(if (ar) "اقتراحات مناسبة بعد الخطوة السابقة" else "Suggested after the previous step", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(RoutineCatalog.suggestions(actions.lastOrNull()?.type)) { type ->
                        val meta = RoutineCatalog.meta(type)
                        FilterChip(
                            selected = actionType == type,
                            onClick = { actionType = type; resetActionEditor() },
                            label = { Text(if (ar) meta.titleAr else meta.titleEn) },
                        )
                    }
                }
            }
            Button(
                onClick = { showActionPicker = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (ar) "بحث وتصفح جميع الإجراءات" else "Search and browse all actions")
            }

        }

        item {
            // Mobile-first: one searchable action chooser rather than dozens of
            // small, horizontal chips that conceal which action is selected.
            val selected = RoutineCatalog.meta(actionType)
            Text(
                (if (ar) "الإجراء الحالي: " else "Current action: ") +
                    (if (ar) selected.titleAr else selected.titleEn),
                fontWeight = FontWeight.Bold,
            )
            ClearHint(
                if (ar) "اضغط «بحث وتصفح جميع الإجراءات» لتغيير الإجراء. يُعرض محرر واحد واضح للإجراء المحدد."
                else "Tap Browse all actions to switch. Only the selected action's editor is shown.",
                ar,
            )
        }

        item {
            val meta = RoutineCatalog.meta(actionType)
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (ar) meta.titleAr else meta.titleEn, fontWeight = FontWeight.Bold)
                    ClearHint(if (ar) meta.hintAr else meta.hintEn, ar)

                    when (actionType) {
                        RoutineActionType.OPEN_APP,
                        RoutineActionType.OPEN_APP_SCREENSHOT,
                        -> {
                            val selectedLabel = installedApps.firstOrNull { it.packageName == value }?.label
                            Button(onClick = { showAppPicker = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(selectedLabel ?: if (ar) "اختر التطبيق" else "Choose app")
                            }
                            if (actionType == RoutineActionType.OPEN_APP_SCREENSHOT) {
                                DelayChips(ar, secondary.ifBlank { "2000" }) { secondary = it }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        if (ar) "كتابة التاريخ والوقت على الصورة" else "Stamp date and time on image",
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        checked = params["stampDateTime"].toBoolean(),
                                        onCheckedChange = { params = params + ("stampDateTime" to it.toString()) },
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        if (ar) "استخدام جلسة التصوير المستمرة للجدولة" else "Use persistent capture session for schedules",
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        checked = params["persistentCapture"].toBoolean(),
                                        onCheckedChange = { params = params + ("persistentCapture" to it.toString()) },
                                    )
                                }
                                ClearHint(
                                    if (ar) "للتنفيذ اليومي التلقائي فعّل جلسة التصوير المستمرة مرة واحدة. بعد إعادة تشغيل الهاتف تحتاج موافقة تصوير الشاشة من جديد."
                                    else "For unattended daily runs, start the persistent capture session once. After a phone restart, screen-capture consent is required again.",
                                    ar,
                                )
                                if (params["persistentCapture"].toBoolean()) {
                                    Button(
                                        onClick = {
                                            context.startActivity(
                                                Intent(context, ScreenCaptureActivity::class.java)
                                                    .putExtra(ScreenCaptureActivity.EXTRA_PERSISTENT_START_ONLY, true),
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            if (PersistentScreenCaptureService.isSessionActive(context)) {
                                                if (ar) "إعادة تفعيل جلسة التصوير" else "Reactivate capture session"
                                            } else {
                                                if (ar) "تفعيل جلسة التصوير الآن" else "Activate capture session now"
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        RoutineActionType.TAKE_SCREENSHOT -> {
                            DelayChips(ar, value.ifBlank { "3000" }) { value = it }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (ar) "كتابة التاريخ والوقت على الصورة" else "Stamp date and time on image",
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = params["stampDateTime"].toBoolean(),
                                    onCheckedChange = { params = params + ("stampDateTime" to it.toString()) },
                                )
                            }
                        }

                        RoutineActionType.WAIT -> {
                            Text(if (ar) "مدة الانتظار" else "Wait duration", fontWeight = FontWeight.Bold)
                            DelayChips(ar, value.ifBlank { "2000" }) { value = it }
                        }

                        RoutineActionType.PREPARE_WHATSAPP,
                        RoutineActionType.PREPARE_TELEGRAM,
                        -> {
                            OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text(if (ar) "المستلم" else "Recipient") }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = secondary, onValueChange = { secondary = it }, label = { Text(if (ar) "نص الرسالة" else "Message") }, modifier = Modifier.fillMaxWidth())
                        }

                        RoutineActionType.SEND_TELEGRAM_BOT -> {
                            OutlinedTextField(
                                value = params["botToken"].orEmpty(),
                                onValueChange = { params = params + ("botToken" to it) },
                                label = { Text(if (ar) "رمز البوت" else "Bot token") },
                                visualTransformation = PasswordVisualTransformation(),
                                supportingText = { Text(if (ar) "أدخل الرمز الذي حصلت عليه من بوت فاذر. يُحفظ محليًا ولا يدخل في النسخ الاحتياطي أو التصدير." else "Enter the token you received from BotFather. It stays local and is excluded from backups and exports.") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = params["chatId"].orEmpty(),
                                onValueChange = { params = params + ("chatId" to it) },
                                label = { Text(if (ar) "اسم مستخدم تيليجرام" else "Telegram username") },
                                placeholder = { Text(if (ar) "مثال: @username أو username" else "Example: @username or username") },
                                supportingText = { Text(if (ar) "يجب أن يكون المستخدم قد بدأ البوت وأرسل له رسالة واحدة على الأقل ليتم العثور على المحادثة الخاصة." else "For a private chat, the user must have started the bot and sent it at least one message so Shortcut can resolve the destination.") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = secondary,
                                onValueChange = { secondary = it },
                                label = { Text(if (ar) "نص الرسالة أو تعليق الصورة" else "Message or image caption") },
                                placeholder = { Text(if (ar) "مثال: تقرير اليوم" else "Example: Today's report") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (actions.lastOrNull()?.type in setOf(RoutineActionType.OPEN_APP_SCREENSHOT, RoutineActionType.TAKE_SCREENSHOT)) {
                                ClearHint(
                                    if (ar) "تم اكتشاف لقطة شاشة قبل هذه الخطوة. سيستخدم التطبيق الصورة الناتجة تلقائيًا كمرفق، ولا تحتاج إلى اختيار ملف يدويًا."
                                    else "A screenshot was detected before this step. Shortcut will automatically use that image as the attachment.",
                                    ar,
                                )
                            } else {
                                Button(
                                    onClick = { botAttachmentPicker.launch(arrayOf("*/*")) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(if (ar) "اختيار ملف لإرساله بواسطة البوت (اختياري)"
                                        else "Choose bot attachment (optional)")
                                }
                                if (params["attachment"].orEmpty().isNotBlank()) {
                                    val attachment = params["attachment"].orEmpty()
                                    val name = runCatching {
                                        context.contentResolver.query(
                                            Uri.parse(attachment),
                                            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                                            null, null, null,
                                        )?.use { cursor ->
                                            if (cursor.moveToFirst()) cursor.getString(0) else null
                                        }
                                    }.getOrNull()
                                    Text((if (ar) "الملف: " else "File: ") +
                                        (name ?: attachment.substringAfterLast('/').take(70)))
                                    TextButton(onClick = { params = params - "attachment" }) {
                                        Text(if (ar) "إزالة المرفق" else "Remove attachment")
                                    }
                                }
                                ClearHint(if (ar) "بدون مرفق تُرسل الرسالة النصية فقط. وإذا انتهت صلاحية الملف فستظهر رسالة خطأ واضحة عند التنفيذ."
                                    else "Without an attachment, only text is sent. Expired file access produces an explicit error.", ar)
                            }
                        }

                        RoutineActionType.CUSTOM_SCRIPT -> {
                            OutlinedTextField(
                                value = value,
                                onValueChange = { value = it.take(32_000) },
                                label = { Text(if (ar) "السكربت المخصص" else "Custom script") },
                                placeholder = { Text("return input.toUpperCase();") },
                                supportingText = {
                                    Text(
                                        if (ar) "استخدمه للحسابات ومعالجة النصوص والبيانات والمنطق المخصص. يعمل داخل بيئة محدودة ولا يملك وصولًا مباشرًا إلى نظام الهاتف. الحد الأقصى 32,000 حرف."
                                        else "Use it for calculations, text/data processing, and custom logic. It runs in a restricted environment with no direct phone-system access. Maximum 32,000 characters.",
                                    )
                                },
                                minLines = 5,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = secondary,
                                onValueChange = { secondary = it },
                                label = { Text(if (ar) "القيمة الداخلة الاختيارية" else "Optional input") },
                                placeholder = { Text(if (ar) "يمكن تركها فارغة" else "You can leave this empty") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        RoutineActionType.SET_VARIABLE -> {
                            OutlinedTextField(
                                value = value,
                                onValueChange = { value = it },
                                label = { Text(if (ar) "اسم المتغير" else "Variable name") },
                                placeholder = { Text(if (ar) "مثال: النتيجة" else "Example: result") },
                                supportingText = { Text(if (ar) "اختر اسمًا قصيرًا لتستخدم القيمة لاحقًا داخل نفس الاختصار." else "Choose a short name so later steps can reuse this value.") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = secondary,
                                onValueChange = { secondary = it },
                                label = { Text(if (ar) "القيمة التي تريد حفظها" else "Value to save") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            ClearHint(
                                if (ar) "مثال: إذا سميت المتغير «النتيجة»، يمكنك استخدام {{النتيجة}} داخل أي حقل نصي في الخطوات التالية."
                                else "Example: if you name the variable result, use {{result}} in text fields in later steps.",
                                ar,
                            )
                        }

                        RoutineActionType.READ_CLIPBOARD -> {
                            OutlinedTextField(
                                value = value,
                                onValueChange = { value = it },
                                label = { Text(if (ar) "اسم المتغير الذي سيحفظ النص" else "Variable name for clipboard text") },
                                placeholder = { Text(if (ar) "مثال: النص" else "Example: text") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            ClearHint(
                                if (ar) "سيقرأ التطبيق الحافظة عند وصول التنفيذ إلى هذه الخطوة. إذا سميت المتغير «النص»، استخدم {{النص}} في الخطوات التالية."
                                else "Shortcut reads the clipboard when this step runs. If you name the variable text, use {{text}} in later steps.",
                                ar,
                            )
                        }

                        RoutineActionType.COPY_TO_CLIPBOARD -> {
                            OutlinedTextField(
                                value = value,
                                onValueChange = { value = it },
                                label = { Text(if (ar) "النص المراد نسخه" else "Text to copy") },
                                placeholder = { Text(if (ar) "اكتب النص أو استخدم قيمة من خطوة سابقة" else "Enter text or use a value from a previous step") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            ClearHint(
                                if (ar) "يمكنك كتابة نص ثابت، أو إدخال متغير سابق بين قوسين مزدوجين مثل {{النتيجة}}."
                                else "You can enter fixed text or insert a previous variable using double braces, such as {{result}}.",
                                ar,
                            )
                        }

                        RoutineActionType.SAVE_TEXT_FILE -> {
                            OutlinedTextField(
                                value = value,
                                onValueChange = { value = it },
                                label = { Text(if (ar) "النص المراد حفظه" else "Text to save") },
                                placeholder = { Text(if (ar) "اكتب نصًا أو استخدم متغيرًا سابقًا" else "Enter text or use a previous variable") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = secondary,
                                onValueChange = { secondary = it },
                                label = { Text(if (ar) "اسم الملف" else "File name") },
                                placeholder = { Text(if (ar) "مثال: تقرير اليوم" else "Example: Daily report") },
                                supportingText = { Text(if (ar) "سيُحفظ الملف بصيغة TXT داخل مجلد Shortcut في التنزيلات." else "The TXT file is saved in the Shortcut folder inside Downloads.") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        RoutineActionType.SHARE_TEXT -> {
                            OutlinedTextField(
                                value = value,
                                onValueChange = { value = it },
                                label = { Text(if (ar) "النص المراد مشاركته" else "Text to share") },
                                placeholder = { Text(if (ar) "اكتب النص أو استخدم نتيجة سابقة" else "Enter text or use a previous result") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            ClearHint(
                                if (ar) "عند التنفيذ سيظهر لك اختيار تطبيق المشاركة مثل الرسائل أو البريد أو تيليجرام."
                                else "When this step runs, Android opens the share sheet so you can choose an app such as messaging, email, or Telegram.",
                                ar,
                            )
                        }

                        RoutineActionType.SHARE_FILE -> {
                            Text(if (ar) "اختر الملف الذي تريد مشاركته" else "Choose the file to share",
                                fontWeight = FontWeight.Bold)
                            Button(
                                onClick = { shareFilePicker.launch(arrayOf("*/*")) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (ar) "اختيار ملف من الهاتف" else "Choose file from phone")
                            }
                            if (value.isNotBlank()) {
                                Text(
                                    text = if (value == "{{lastFile}}") {
                                        if (ar) "المصدر: ملف الخطوة السابقة" else "Source: previous step output"
                                    } else {
                                        val name = runCatching {
                                            context.contentResolver.query(Uri.parse(value),
                                                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                                                null, null, null)?.use { cursor ->
                                                if (cursor.moveToFirst()) cursor.getString(0) else null
                                            }
                                        }.getOrNull()
                                        (if (ar) "الملف المحدد: " else "Selected: ") + (name ?: value.takeLast(75))
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            TextButton(onClick = {
                                value = "{{lastFile}}"
                            }) { Text(if (ar) "استخدام ملف من خطوة سابقة" else "Use a file from previous step") }
                            ClearHint(
                                if (ar) "إذا أردت مشاركة ملف جديد عند كل تشغيل، اختره الآن ثم احفظ. يفتح أندرويد نافذة اختيار تطبيق المشاركة عند التنفيذ. شرط الجمعة يعني أن التشغيل اليدوي ينفذ الإجراء يوم الجمعة فقط."
                                else "Select a file and save. Android opens its share chooser when the action runs. With the Friday condition, a manual run executes this action on Friday only.",
                                ar,
                            )
                        }

                        RoutineActionType.WEB_SEARCH -> {
                            OutlinedTextField(
                                value = value,
                                onValueChange = { value = it },
                                label = { Text(if (ar) "ما الذي تريد البحث عنه؟" else "What do you want to search for?") },
                                placeholder = { Text(if (ar) "نص ثابت أو متغير سابق" else "Fixed text or a previous variable") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        RoutineActionType.STOP_SHORTCUT -> {
                            ClearHint(
                                if (ar) "عندما يصل التنفيذ إلى هذه الخطوة، يتوقف الاختصار فورًا ولا ينفذ أي خطوة بعدها."
                                else "When execution reaches this block, the shortcut stops immediately and no later steps run.",
                                ar,
                            )
                        }

                        RoutineActionType.OPEN_TOOL -> {
                            val selectedTool = ToolCatalog.all().firstOrNull { it.id.name == value }
                            Button(
                                onClick = { showToolPicker = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    selectedTool?.let { if (ar) it.titleAr else it.titleEn }
                                        ?: if (ar) "اختر أداة من التطبيق" else "Choose a built-in tool",
                                )
                            }
                            ClearHint(
                                if (ar) "يمكنك تشغيل أدوات التطبيق نفسها داخل الاختصار، مثل QR وPDF وOCR وضغط الملفات والصور وأدوات الحافظة وغيرها."
                                else "You can launch Shortcut's built-in tools inside an automation, including QR, PDF, OCR, ZIP, image, clipboard, and other tools.",
                                ar,
                            )
                        }

                        RoutineActionType.OPEN_URL -> {
                            OutlinedTextField(
                                value = value,
                                onValueChange = { value = it.trim() },
                                label = { Text(if (ar) "رابط الصفحة" else "Page URL") },
                                placeholder = { Text("https://example.com") },
                                supportingText = { Text(if (ar) "اكتب https:// للمواقع، أو رابط تطبيق عميق صالحًا مثل tg://. فتح الرابط لا يعني اكتمال عمل التطبيق الخارجي." else "Use https:// for websites or a supported deep link such as tg://. Opening does not confirm external work.") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (value.isNotBlank() && (!value.matches(Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:.+")) ||
                                value.startsWith("javascript:", true) || value.startsWith("file:", true))) {
                                Text(if (ar) "أدخل رابطًا صالحًا يبدأ ببروتوكول، مثل https:// أو tg://" else "Enter a valid URL with a scheme, e.g. https:// or tg://",
                                    color = MaterialTheme.colorScheme.error)
                            }
                        }
                        RoutineActionType.OPEN_MAPS -> {
                            OutlinedTextField(
                                value = value,
                                onValueChange = { value = it },
                                label = { Text(if (ar) "المكان أو العنوان" else "Place or address") },
                                placeholder = { Text(if (ar) "مثل: مستشفى أو شارع أو إحداثيات" else "E.g. hospital, street or coordinates") },
                                supportingText = { Text(if (ar) "يفتح تطبيق الخرائط لعرض المكان؛ لا يبدأ التنقل تلقائيًا." else "Opens maps to show the location; navigation does not start automatically.") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        RoutineActionType.SHOW_NOTIFICATION -> {
                            OutlinedTextField(
                                value = value,
                                onValueChange = { value = it },
                                label = { Text(if (ar) "نص الإشعار الذي سيظهر" else "Notification text") },
                                supportingText = { Text(if (ar) "يلزم السماح بإشعارات Shortcut. يُعد نجاح الخطوة نجاح عرض الإشعار، وليس قراءته." else "Shortcut notification permission is required. Success means posted, not read.") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        else -> {
                            Text(if (ar) "لا تحتاج هذه الخطوة إلى بيانات إضافية" else "This action has no additional input",
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    TextButton(onClick = { showAdvancedActionOptions = !showAdvancedActionOptions }) {
                        Text(
                            if (showAdvancedActionOptions) {
                                if (ar) "إخفاء الخيارات المتقدمة ▲" else "Hide advanced options ▲"
                            } else {
                                if (ar) "إظهار الخيارات المتقدمة ▼" else "Show advanced options ▼"
                            },
                        )
                    }
                    if (showAdvancedActionOptions) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (ar) "الاستمرار عند فشل الخطوة" else "Continue if this step fails", modifier = Modifier.weight(1f))
                        Switch(checked = continueOnError, onCheckedChange = { continueOnError = it })
                    }
                    ClearHint(
                        if (ar) "إذا كان هذا الخيار مفعّلًا وفشلت الخطوة، فلن يتوقف الاختصار بل سينتقل إلى الخطوة التالية."
                        else "When enabled, a failure in this step will not stop the shortcut; the next step will still run.",
                        ar,
                    )

                    // These actions are independent of the runner's mutable variable state.
                    val parallelAllowed = actionType in setOf(
                        RoutineActionType.WAIT,
                        RoutineActionType.SHOW_NOTIFICATION,
                    )
                    if (parallelAllowed) {
                        OutlinedTextField(
                            value = params["parallelGroup"].orEmpty(),
                            onValueChange = { newGroup ->
                                params = if (newGroup.isBlank()) params - "parallelGroup"
                                else params + ("parallelGroup" to newGroup.trim().take(40))
                            },
                            label = { Text(if (ar) "مجموعة تنفيذ متوازي (اختياري)" else "Parallel group (optional)") },
                            supportingText = {
                                Text(if (ar) "الخطوات المتجاورة التي تحمل الاسم نفسه تعمل بالتوازي، ثم ينتظر المحرك اكتمالها."
                                else "Adjacent steps with the same name run concurrently; following steps wait for completion.")
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    }

                    val draft = RoutineAction(actionType, value, secondary, continueOnError, params)
                    val editorValid = draft.isValid() && (actionType != RoutineActionType.OPEN_URL ||
                        (value.matches(Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:.+")) &&
                            !value.startsWith("javascript:", true) && !value.startsWith("file:", true)))
                    if (!editorValid) {
                        Text(
                            if (ar) "أكمل الحقول المطلوبة أعلاه قبل إضافة هذه الخطوة."
                            else "Complete the required fields above before adding this step.",
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Button(
                        onClick = {
                            val editing = editingActionRef
                            if (editing == null) {
                                actions += draft
                            } else {
                                val editIndex = actions.indexOfFirst { it === editing }
                                if (editIndex >= 0) actions[editIndex] = draft else actions += draft
                            }
                            resetActionEditor()
                        },
                        enabled = editorValid,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (editingActionRef != null) {
                                if (ar) "حفظ تعديل الخطوة" else "Save step changes"
                            } else {
                                if (ar) "إضافة الخطوة" else "Add step"
                            },
                        )
                    }
                }
            }
        }

        if (lastRemovedAction != null) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(if (ar) "تم حذف الخطوة" else "Step removed",
                        style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = {
                        lastRemovedAction?.let { (position, removed) ->
                            actions.add(position.coerceIn(0, actions.size), removed)
                        }
                        lastRemovedAction = null
                    }) { Text(if (ar) "تراجع" else "Undo") }
                }
            }
        }
        itemsIndexed(actions) { index, action ->
            val meta = RoutineCatalog.meta(action.type)
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("${index + 1}. " + if (ar) meta.titleAr else meta.titleEn, fontWeight = FontWeight.Bold)
                    val appLabel = installedApps.firstOrNull { it.packageName == action.value }?.label
                    val summary = actionSummary(action, appLabel, ar)
                    if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodySmall)
                    previewReview.findings.filter { it.actionIndex == index }.forEach { finding ->
                        val message = when (finding.code) {
                            "INVALID_ACTION" -> if (ar) "هذه الخطوة غير صالحة" else "This step is invalid"
                            "SCREENSHOT_DELIVERY_NOT_CONFIGURED" -> if (ar) "أكمل إعدادات إرسال الصورة" else "Configure screenshot delivery"
                            "SCHEDULED_CAPTURE_MAY_REQUIRE_CONSENT" -> if (ar) "قد تحتاج موافقة تصوير الشاشة وقت التشغيل" else "Screen capture consent may be needed at run time"
                            "USERNAME_REQUIRES_EXISTING_BOT_CHAT" -> if (ar) "يجب أن يكون المستلم قد بدأ محادثة مع البوت" else "Recipient must have started a bot chat"
                            "SCRIPT_REQUIRES_REVIEW" -> if (ar) "راجع السكربت قبل تشغيله" else "Review the script before running"
                            "USER_INTERACTION_REQUIRED" -> if (ar) "تتطلب الخطوة تدخلاً يدويًا" else "This step requires user interaction"
                            "ACTIONS_AFTER_STOP_UNREACHABLE" -> if (ar) "لن تُنفذ الخطوات التالية بعد الإيقاف" else "Steps after stop will not execute"
                            else -> finding.code
                        }
                        Text(message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (finding.severity == RoutineReview.Severity.ERROR)
                                MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                        ReorderHandle(
                            ar = ar,
                            index = index,
                            size = actions.size,
                            onMove = { from, to ->
                                val moved = actions.removeAt(from)
                                actions.add(to, moved)
                            },
                        )
                        TextButton(onClick = {
                            actions.add(index + 1, action.copy(parameters = action.parameters.toMap()))
                            lastRemovedAction = null
                        }) { Text(if (ar) "نسخ" else "Duplicate") }
                        TextButton(onClick = {
                            actionType = action.type
                            value = action.value
                            secondary = action.secondaryValue
                            params = action.parameters
                            continueOnError = action.continueOnError
                            editingActionRef = action
                        }) { Text(if (ar) "تعديل" else "Edit") }
                        TextButton(onClick = {
                            if (editingActionRef === action) resetActionEditor()
                            lastRemovedAction = index to action
                            actions.remove(action)
                        }) { Text(if (ar) "حذف" else "Remove") }
                    }
                }
            }
        }

        if (
            triggerType == RoutineTriggerType.TIME &&
            actions.any {
                it.type == RoutineActionType.OPEN_APP_SCREENSHOT &&
                    !it.parameters["persistentCapture"].toBoolean()
            }
        ) {
            item {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    ),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            if (ar) "تنبيه للتصوير المجدول" else "Scheduled capture warning",
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            if (ar) {
                                "الأتمتة تعمل بوقت محدد، لكن جلسة التصوير المستمرة غير مفعلة في خطوة اللقطة. قد تحتاج موافقة يدوية وقت التنفيذ."
                            } else {
                                "This routine is time-triggered, but persistent capture is off for the screenshot step. It may require manual approval at run time."
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Button(
                            onClick = {
                                actions.indices.forEach { index ->
                                    val action = actions[index]
                                    if (action.type == RoutineActionType.OPEN_APP_SCREENSHOT) {
                                        actions[index] = action.copy(
                                            parameters = action.parameters + ("persistentCapture" to "true"),
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (ar) "تفعيل التصوير المستمر للقطات" else "Enable persistent capture")
                        }
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (ar) "ماذا ستفعل هذه الأتمتة؟" else "What will this automation do?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                val explanation = RoutineNarrator.describe(previewRoutine, ar)
                Text(explanation, style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard.setPrimaryClip(ClipData.newPlainText("Shortcut automation preview", explanation))
                    Toast.makeText(
                        context,
                        if (ar) "تم نسخ وصف الأتمتة" else "Automation description copied",
                        Toast.LENGTH_SHORT,
                    ).show()
                }) {
                    Text(if (ar) "نسخ الوصف" else "Copy description")
                }
            }
        }

        item {
            val routine = AutomationRoutine(
                id = stableId,
                name = name.ifBlank { if (ar) "اختصار جديد" else "New shortcut" },
                isEnabled = initial?.isEnabled ?: true,
                trigger = RoutineTrigger(
                    type = triggerType,
                    value = triggerValue,
                    repeat = if (triggerType == RoutineTriggerType.TIME) triggerRepeat else RoutineRepeat.DAILY,
                    repeatValue = if (triggerType == RoutineTriggerType.TIME) triggerRepeatValue else "",
                ),
                conditions = conditions.toList(),
                actions = actions.toList(),
            )

            val review = RoutineReview.inspect(routine)
            if (review.findings.isNotEmpty()) {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            Modifier.fillMaxWidth().expandCollapseToggle(preflightExpanded) {
                                preflightExpanded = !preflightExpanded
                            },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (ar) "فحص الاختصار: ${review.findings.size} ملاحظات"
                                else "Automation preflight: ${review.findings.size} findings",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(if (preflightExpanded) "−" else "+")
                        }
                        if (preflightExpanded) review.findings.forEach { finding ->
                            val label = when (finding.code) {
                                "INVALID_ACTION" -> if (ar) "إجراء غير صالح" else "Invalid action"
                                "INVALID_TRIGGER" -> if (ar) "مشغّل غير صالح" else "Invalid trigger"
                                "NAME_REQUIRED" -> if (ar) "اسم الاختصار مطلوب" else "Name is required"
                                "NO_ACTIONS" -> if (ar) "أضف إجراءً واحدًا على الأقل" else "Add at least one action"
                                "ID_REQUIRED" -> if (ar) "معرّف الاختصار غير صالح" else "Invalid automation ID"
                                "ROUTINE_DISABLED" -> if (ar) "الاختصار متوقف" else "Automation disabled"
                                "SCRIPT_REQUIRES_REVIEW" -> if (ar) "راجع السكربت قبل التشغيل" else "Review script before running"
                                "USER_INTERACTION_REQUIRED" -> if (ar) "يتطلب تدخل المستخدم" else "User interaction required"
                                "USERNAME_REQUIRES_EXISTING_BOT_CHAT" -> if (ar) "يجب أن يكون المستخدم قد بدأ محادثة مع البوت" else "Recipient must have started the bot"
                                "ACTIONS_AFTER_STOP_UNREACHABLE" -> if (ar) "خطوات بعد الإيقاف لن تنفذ" else "Steps after stop cannot run"
                                "SCREENSHOT_DELIVERY_NOT_CONFIGURED" -> if (ar) "إعداد إرسال الصورة غير مكتمل" else "Screenshot delivery is not configured"
                                "SCHEDULED_CAPTURE_MAY_REQUIRE_CONSENT" -> if (ar) "التصوير المجدول قد يحتاج موافقة تصوير الشاشة" else "Scheduled capture may require screen recording consent"
                                else -> if (finding.code.startsWith("INVALID_CONDITION")) {
                                    if (ar) "شرط غير صالح" else "Invalid condition"
                                } else finding.code
                            }
                            val location = finding.actionIndex?.let {
                                if (ar) "الخطوة ${it + 1}: " else "Step ${it + 1}: "
                            }.orEmpty()
                            Text(location + label,
                                color = if (finding.severity == RoutineReview.Severity.ERROR)
                                    MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (permissionError) {
                Text(
                    if (ar) "يلزم السماح بالإشعارات لهذا النوع من الأتمتة."
                    else "Notification permission is required for this type of automation.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text(if (ar) "إلغاء" else "Cancel") }
                Button(
                    onClick = { saveWithNeededPermissions(routine) },
                    enabled = routine.isValid() && review.canRun,
                    modifier = Modifier.weight(1f),
                ) { Text(if (ar) "حفظ" else "Save") }
            }
        }
    }

    if (showActionPicker) {
        val pickerItems = RoutineCatalog.actions.filter {
            actionPickerSearch.isBlank() ||
                it.titleAr.contains(actionPickerSearch, ignoreCase = true) ||
                it.titleEn.contains(actionPickerSearch, ignoreCase = true) ||
                it.categoryAr.contains(actionPickerSearch, ignoreCase = true) ||
                it.categoryEn.contains(actionPickerSearch, ignoreCase = true) ||
                it.hintAr.contains(actionPickerSearch, ignoreCase = true) ||
                it.hintEn.contains(actionPickerSearch, ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { showActionPicker = false },
            title = { Text(if (ar) "اختيار إجراء" else "Choose an action") },
            text = {
                Column {
                    OutlinedTextField(
                        value = actionPickerSearch,
                        onValueChange = { actionPickerSearch = it },
                        label = { Text(if (ar) "ابحث بالاسم أو الفئة أو الوظيفة" else "Search by name, category, or purpose") },
                        placeholder = { Text(if (ar) "مثال: حفظ، مشاركة، ملف، متغير، صورة..." else "Example: save, share, file, variable, image...") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    if (pickerItems.isEmpty()) Text(if (ar) "لا توجد إجراءات مطابقة للبحث" else "No matching actions")
                    LazyColumn {
                        items(pickerItems) { meta ->
                            TextButton(
                                onClick = {
                                    actionType = meta.type
                                    resetActionEditor()
                                    if (meta.type in setOf(RoutineActionType.OPEN_APP_SCREENSHOT, RoutineActionType.TAKE_SCREENSHOT)) {
                                        params = mapOf("stampDateTime" to "true")
                                    }
                                    showActionPicker = false
                                    actionPickerSearch = ""
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(if (ar) meta.titleAr else meta.titleEn, fontWeight = FontWeight.Bold)
                                    Text(
                                        (if (ar) meta.categoryAr else meta.categoryEn) + " • " + (if (ar) meta.hintAr else meta.hintEn),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showActionPicker = false }) {
                    Text(if (ar) "إغلاق" else "Close")
                }
            },
        )
    }

    if (showToolPicker) {
        val tools = ToolCatalog.all().filter {
            toolPickerSearch.isBlank() ||
                it.titleAr.contains(toolPickerSearch, ignoreCase = true) ||
                it.titleEn.contains(toolPickerSearch, ignoreCase = true) ||
                it.id.name.contains(toolPickerSearch, ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { showToolPicker = false },
            title = { Text(if (ar) "اختيار أداة" else "Choose a tool") },
            text = {
                Column {
                    OutlinedTextField(
                        value = toolPickerSearch,
                        onValueChange = { toolPickerSearch = it },
                        label = { Text(if (ar) "ابحث عن أداة" else "Search tools") },
                        placeholder = { Text(if (ar) "مثال: PDF، QR، نص، صور، ضغط..." else "Example: PDF, QR, text, images, ZIP...") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    if (tools.isEmpty()) Text(if (ar) "لا توجد أدوات مطابقة للبحث" else "No matching tools")
                    LazyColumn {
                        items(tools) { tool ->
                            TextButton(
                                onClick = {
                                    value = tool.id.name
                                    showToolPicker = false
                                    toolPickerSearch = ""
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (ar) tool.titleAr else tool.titleEn)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showToolPicker = false }) {
                    Text(if (ar) "إغلاق" else "Close")
                }
            },
        )
    }

    if (showAppPicker) {
        var appPickerSearch by remember { mutableStateOf("") }
        val filteredApps = installedApps.filter { app ->
            appPickerSearch.isBlank() || app.label.contains(appPickerSearch, ignoreCase = true) ||
                app.packageName.contains(appPickerSearch, ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { showAppPicker = false },
            title = { Text(if (ar) "اختر التطبيق" else "Choose app") },
            text = {
                Column {
                    OutlinedTextField(
                        value = appPickerSearch,
                        onValueChange = { appPickerSearch = it },
                        label = { Text(if (ar) "بحث عن تطبيق" else "Search apps") },
                        placeholder = { Text(if (ar) "اكتب اسم التطبيق" else "Type an app name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (filteredApps.isEmpty()) Text(if (ar) "لا توجد نتائج" else "No matching apps")
                    LazyColumn {
                        items(filteredApps, key = { it.packageName }) { app ->
                        TextButton(
                            onClick = {
                                value = app.packageName
                                if (actionType == RoutineActionType.OPEN_APP_SCREENSHOT && secondary.isBlank()) secondary = "2000"
                                showAppPicker = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(app.label) }
                    }
                }
                }
            },
            confirmButton = { TextButton(onClick = { showAppPicker = false }) { Text(if (ar) "إلغاء" else "Cancel") } },
        )
    }
}

@Composable
private fun DelayChips(ar: Boolean, selected: String, onSelect: (String) -> Unit) {
    Text(if (ar) "المدة" else "Delay", fontWeight = FontWeight.Bold)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(listOf(1000L, 2000L, 3000L, 5000L, 10_000L)) { delay ->
            FilterChip(
                selected = (selected.toLongOrNull() ?: 3000L) == delay,
                onClick = { onSelect(delay.toString()) },
                label = { Text("${delay / 1000} ${if (ar) "ث" else "s"}") },
            )
        }
    }
}

@Composable
private fun ClearHint(text: String, ar: Boolean) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Text(
            text = "💡 " + text,
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ReorderHandle(
    ar: Boolean,
    index: Int,
    size: Int,
    onMove: (Int, Int) -> Unit,
) {
    var dragged by remember(index, size) { mutableStateOf(0f) }
    Text(
        text = if (ar) "⋮⋮ سحب" else "⋮⋮ Drag",
        modifier = Modifier
            .padding(end = 8.dp)
            .pointerInput(index, size) {
                detectDragGesturesAfterLongPress(
                    onDragEnd = { dragged = 0f },
                    onDragCancel = { dragged = 0f },
                    onDrag = { change, amount ->
                        change.consume()
                        dragged += amount.y
                        val threshold = 48.dp.toPx()
                        if (abs(dragged) >= threshold) {
                            val target = if (dragged > 0) index + 1 else index - 1
                            if (target in 0 until size) onMove(index, target)
                            dragged = 0f
                        }
                    },
                )
            },
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
    )
}

private fun conditionHint(type: RoutineConditionType, ar: Boolean): String = when (type) {
    RoutineConditionType.BATTERY_ABOVE -> if (ar) "اكتب النسبة فقط، مثل 30. لن تنفذ الخطوات إلا إذا كانت البطارية أعلى منها." else "Enter a percentage such as 30. Steps run only when battery is above it."
    RoutineConditionType.BATTERY_BELOW -> if (ar) "اكتب النسبة فقط، مثل 20. لن تنفذ الخطوات إلا إذا كانت البطارية أقل منها." else "Enter a percentage such as 20. Steps run only when battery is below it."
    RoutineConditionType.DAY_OF_WEEK -> if (ar) "استخدم رقم اليوم: 1 الاثنين، 2 الثلاثاء، 3 الأربعاء، 4 الخميس، 5 الجمعة، 6 السبت، 7 الأحد." else "Use the ISO weekday: 1 Monday, 2 Tuesday, 3 Wednesday, 4 Thursday, 5 Friday, 6 Saturday, 7 Sunday."
    RoutineConditionType.VARIABLE_EQUALS -> if (ar) "اختر قيمة من الخيارات ثم اكتب القيمة التي يجب أن تساويها بالضبط." else "Choose a built-in value, then enter the exact value it must equal."
    RoutineConditionType.VARIABLE_CONTAINS -> if (ar) "اختر قيمة من الخيارات ثم اكتب النص الذي يجب أن يكون موجودًا داخلها." else "Choose a built-in value, then enter text that must appear inside it."
}

private fun conditionDisplay(condition: RoutineCondition, ar: Boolean): String {
    val valueLabel = when (condition.value) {
        "currentDate" -> if (ar) "التاريخ الحالي" else "Current date"
        "currentTime" -> if (ar) "الوقت الحالي" else "Current time"
        "batteryPercent" -> if (ar) "نسبة البطارية" else "Battery percentage"
        "dayOfWeek" -> if (ar) "يوم الأسبوع" else "Day of week"
        else -> condition.value
    }
    return conditionTitle(condition.type, ar) + ": " + valueLabel +
        if (condition.secondaryValue.isNotBlank()) " → " + condition.secondaryValue else ""
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
}

private fun repeatLabel(repeat: RoutineRepeat, ar: Boolean): String = when (repeat) {
    RoutineRepeat.ONCE -> if (ar) "مرة واحدة" else "Once"
    RoutineRepeat.DAILY -> if (ar) "يومي" else "Daily"
    RoutineRepeat.WEEKLY -> if (ar) "أسبوعي" else "Weekly"
    RoutineRepeat.MONTHLY -> if (ar) "شهري" else "Monthly"
    RoutineRepeat.YEARLY -> if (ar) "سنوي" else "Yearly"
}

private fun repeatSummary(trigger: RoutineTrigger, ar: Boolean): String = when (trigger.repeat) {
    RoutineRepeat.ONCE -> if (ar) "مرة واحدة • " + trigger.repeatValue else "Once • " + trigger.repeatValue
    RoutineRepeat.DAILY -> if (ar) "يومي" else "Daily"
    RoutineRepeat.WEEKLY -> {
        val day = trigger.repeatValue.toIntOrNull()
        val namesAr = listOf("", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")
        val namesEn = listOf("", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
        if (ar) "أسبوعي • " + (namesAr.getOrNull(day ?: 0) ?: "")
        else "Weekly • " + (namesEn.getOrNull(day ?: 0) ?: "")
    }
    RoutineRepeat.MONTHLY -> if (ar) "شهري • يوم " + trigger.repeatValue else "Monthly • day " + trigger.repeatValue
    RoutineRepeat.YEARLY -> if (ar) "سنوي • " + trigger.repeatValue else "Yearly • " + trigger.repeatValue
}

private fun triggerTitle(type: RoutineTriggerType, ar: Boolean): String = when (type) {
    RoutineTriggerType.MANUAL -> if (ar) "يدوي" else "Manual"
    RoutineTriggerType.TIME -> if (ar) "وقت يومي" else "Daily time"
    RoutineTriggerType.CHARGER_CONNECTED -> if (ar) "توصيل الشاحن" else "Charger connected"
    RoutineTriggerType.CHARGER_DISCONNECTED -> if (ar) "فصل الشاحن" else "Charger disconnected"
    RoutineTriggerType.BATTERY_BELOW -> if (ar) "البطارية أقل من" else "Battery below"
    RoutineTriggerType.NFC -> "NFC"
    RoutineTriggerType.BOOT -> if (ar) "تشغيل الجهاز" else "Device boot"
    RoutineTriggerType.DEVICE_UNLOCKED -> if (ar) "فتح قفل الهاتف" else "Device unlocked"
    RoutineTriggerType.FIRST_UNLOCK_DAILY -> if (ar) "أول فتح يوميًا" else "First daily unlock"
    RoutineTriggerType.FIRST_UNLOCK_AFTER_BOOT -> if (ar) "أول فتح بعد التشغيل" else "First unlock after boot"
    RoutineTriggerType.INTERNET_CONNECTED -> if (ar) "عودة الإنترنت" else "Internet connected"
    RoutineTriggerType.INTERNET_DISCONNECTED -> if (ar) "انقطاع الإنترنت" else "Internet disconnected"
}

private fun triggerValueLabel(type: RoutineTriggerType, ar: Boolean): String = when (type) {
    RoutineTriggerType.TIME -> if (ar) "الوقت" else "Time"
    RoutineTriggerType.BATTERY_BELOW -> if (ar) "نسبة البطارية" else "Battery percent"
    RoutineTriggerType.NFC -> if (ar) "اسم اختياري للوسم" else "Optional tag name"
    else -> if (ar) "القيمة" else "Value"
}

private fun triggerPlaceholder(type: RoutineTriggerType, ar: Boolean): String = when (type) {
    RoutineTriggerType.TIME -> "08:00"
    RoutineTriggerType.BATTERY_BELOW -> "20"
    RoutineTriggerType.NFC -> if (ar) "مثال: السيارة" else "Example: Car"
    else -> ""
}

private fun conditionTitle(type: RoutineConditionType, ar: Boolean): String = when (type) {
    RoutineConditionType.BATTERY_ABOVE -> if (ar) "البطارية أعلى من" else "Battery above"
    RoutineConditionType.BATTERY_BELOW -> if (ar) "البطارية أقل من" else "Battery below"
    RoutineConditionType.DAY_OF_WEEK -> if (ar) "يوم الأسبوع" else "Day of week"
    RoutineConditionType.VARIABLE_EQUALS -> if (ar) "متغير يساوي" else "Variable equals"
    RoutineConditionType.VARIABLE_CONTAINS -> if (ar) "متغير يحتوي" else "Variable contains"
}

private fun conditionValueLabel(type: RoutineConditionType, ar: Boolean): String = when (type) {
    RoutineConditionType.BATTERY_ABOVE,
    RoutineConditionType.BATTERY_BELOW,
    -> if (ar) "النسبة" else "Percent"
    RoutineConditionType.DAY_OF_WEEK -> if (ar) "اليوم 1-7" else "Day 1-7"
    RoutineConditionType.VARIABLE_EQUALS,
    RoutineConditionType.VARIABLE_CONTAINS,
    -> if (ar) "اسم المتغير" else "Variable name"
}

private fun conditionValueHint(type: RoutineConditionType, ar: Boolean): String = when (type) {
    RoutineConditionType.BATTERY_ABOVE,
    RoutineConditionType.BATTERY_BELOW,
    -> "30"
    RoutineConditionType.DAY_OF_WEEK -> if (ar) "1=الاثنين ... 7=الأحد" else "1=Monday ... 7=Sunday"
    else -> if (ar) "اختر قيمة من الخيارات" else "Choose a value from the options"
}

private fun actionValueHint(type: RoutineActionType, ar: Boolean): String = when (type) {
    RoutineActionType.OPEN_URL -> "https://example.com"
    RoutineActionType.OPEN_MAPS -> if (ar) "اسم المكان أو العنوان" else "Place or address"
    RoutineActionType.SHOW_NOTIFICATION -> if (ar) "نص الإشعار" else "Notification text"
    else -> if (ar) "أدخل القيمة" else "Enter value"
}

private fun actionSummary(action: RoutineAction, appLabel: String?, ar: Boolean): String = when (action.type) {
    RoutineActionType.OPEN_APP,
    RoutineActionType.OPEN_APP_SCREENSHOT,
    -> appLabel ?: action.value
    RoutineActionType.WAIT,
    RoutineActionType.TAKE_SCREENSHOT,
    -> "${(action.value.toLongOrNull() ?: action.secondaryValue.toLongOrNull() ?: 0L) / 1000.0} ${if (ar) "ث" else "s"}"
    RoutineActionType.SEND_TELEGRAM_BOT -> (if (ar) "مستخدم تيليجرام: " else "Telegram user: ") + action.parameters["chatId"].orEmpty()
    RoutineActionType.CUSTOM_SCRIPT -> action.value.lineSequence().firstOrNull().orEmpty().take(80)
    RoutineActionType.SET_VARIABLE -> (if (ar) "المتغير: " else "Variable: ") + action.value
    RoutineActionType.READ_CLIPBOARD -> (if (ar) "يحفظ في: " else "Stores in: ") + action.value
    RoutineActionType.COPY_TO_CLIPBOARD -> action.value.take(100)
    RoutineActionType.STOP_SHORTCUT -> if (ar) "يتوقف التنفيذ هنا" else "Execution stops here"
    RoutineActionType.SAVE_TEXT_FILE -> if (ar) "حفظ ملف نصي" else "Save text file"
    RoutineActionType.SHARE_TEXT -> if (ar) "مشاركة نص" else "Share text"
    RoutineActionType.SHARE_FILE -> if (ar) "مشاركة ملف" else "Share file"
    RoutineActionType.WEB_SEARCH -> if (ar) "بحث: " + action.value.take(70) else "Search: " + action.value.take(70)
    else -> action.value.take(100)
}

@Composable
private fun RoutineTemplateQuickStart(
    template: AutomationRoutine,
    onCancel: () -> Unit,
    onSave: (AutomationRoutine) -> Unit,
    onAdvanced: (AutomationRoutine) -> Unit,
) {
    val ar = LocalConfiguration.current.locales[0].language == "ar"
    var name by remember(template.id) { mutableStateOf(template.name) }
    val prepared = template.copy(name = name.trim())
    val ready = prepared.isValid() && RoutineReview.inspect(prepared).canRun
    LazyColumn(
        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { Text(if (ar) "إعداد القالب الجاهز" else "Ready automation setup",
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold) }
        item { OutlinedTextField(value = name, onValueChange = { name = it },
            label = { Text(if (ar) "اسم الأتمتة" else "Automation name") },
            modifier = Modifier.fillMaxWidth().testTag("routine_template_name")) }
        item { ElevatedCard(Modifier.fillMaxWidth(), colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (ar) "موعد التشغيل" else "Trigger", fontWeight = FontWeight.Bold)
                Text(triggerTitle(template.trigger.type, ar) + " · " + template.trigger.value)
                Text(if (ar) "الإجراءات" else "Actions", fontWeight = FontWeight.Bold)
                template.actions.forEach { action ->
                    val meta = RoutineCatalog.meta(action.type)
                    Text("• " + (if (ar) meta.titleAr else meta.titleEn))
                }
            }
        } }
        item { Text(if (ready) (if (ar) "القالب جاهز للحفظ." else "This template is ready to save.")
            else (if (ar) "هذا القالب يحتاج إعداد بيانات إضافية قبل تشغيله." else "This template needs more configuration before it can run."),
            color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
        item { Button(onClick = { onSave(prepared) }, enabled = ready,
            modifier = Modifier.fillMaxWidth()) { Text(if (ar) "حفظ الأتمتة" else "Save automation") } }
        item { Button(onClick = { onAdvanced(prepared) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (ar) "تعديل متقدم للإعدادات" else "Advanced configuration")
        } }
        item { TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
            Text(if (ar) "العودة للقوالب" else "Back to templates")
        } }
    }
}

@Composable
private fun RoutineTemplatesScreen(onBack: () -> Unit, onUse: (AutomationRoutine) -> Unit) {
    val ar = LocalConfiguration.current.locales[0].language == "ar"
    val templates = remember { RoutineTemplateCatalog.templates() }
    LazyColumn(
        Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, top = 18.dp, end = 18.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (ar) "قوالب الأتمتة" else "Automation templates", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                TextButton(onClick = onBack) { Text(if (ar) "رجوع" else "Back") }
            }
        }
        items(templates) { template ->
            ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        RoutineTemplateCatalog.title(template, ar),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 3,
                        softWrap = true,
                    )
                    Text(
                        RoutineTemplateCatalog.description(template, ar),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        softWrap = true,
                    )
                    Text(
                        triggerTitle(template.trigger.type, ar) + " • " + template.actions.firstOrNull()?.let { RoutineCatalog.meta(it.type).let { m -> if (ar) m.titleAr else m.titleEn } }.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Button(onClick = { onUse(template) }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (ar) "استخدام هذا القالب" else "Use this template")
                    }
                }
            }
        }
    }
}
