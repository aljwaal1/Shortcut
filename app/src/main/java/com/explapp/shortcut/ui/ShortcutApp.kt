package com.explapp.shortcut.ui

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.DesignServices
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.explapp.shortcut.R
import com.explapp.shortcut.backup.BackupTransferActivity
import com.explapp.shortcut.data.MessageStore
import com.explapp.shortcut.data.ShortcutStore
import com.explapp.shortcut.domain.MessagePlatform
import com.explapp.shortcut.domain.ScheduledAppShortcut
import com.explapp.shortcut.domain.ScheduledMessage
import com.explapp.shortcut.execution.TaskExecutionReporter
import com.explapp.shortcut.quality.CrashLogStore
import com.explapp.shortcut.automation.routines.RoutineStore
import com.explapp.shortcut.search.CommandItem
import com.explapp.shortcut.search.CommandKind
import com.explapp.shortcut.search.CommandSearch
import com.explapp.shortcut.automation.routines.RoutineTemplateCatalog
import com.explapp.shortcut.tools.ToolId
import com.explapp.shortcut.tools.ToolCatalog
import com.explapp.shortcut.tools.ToolRouter
import com.explapp.shortcut.tools.ToolPreferencesStore
import com.explapp.shortcut.tools.PersistentScreenCaptureService
import com.explapp.shortcut.tools.FloatingScreenshotSetupActivity
import com.explapp.shortcut.tools.FloatingVideoSetupActivity
import com.explapp.shortcut.scheduler.ScheduleRestore
import com.explapp.shortcut.scheduler.AndroidAlarmScheduler
import com.explapp.shortcut.scheduler.AndroidMessageScheduler

private const val PREFS = "shortcut_preferences"
private const val KEY_ONBOARDING = "onboarding_complete"

private enum class MainTab(val label: Int, val icon: ImageVector) {
    HOME(R.string.home, Icons.Default.Home),
    TOOLS(R.string.tools, Icons.Default.Build),
    AUTOMATION(R.string.templates, Icons.Default.AutoAwesome),
    SETTINGS(R.string.settings, Icons.Default.Settings),
}

@Composable
fun ShortcutApp() {
    val context = LocalContext.current
    val ar = LocalConfiguration.current.locales[0].language == "ar"
    val store = remember(context) { ShortcutStore(context.applicationContext) }
    val scheduler = remember(context) { AndroidAlarmScheduler(context.applicationContext) }
    val messageStore = remember(context) { MessageStore(context.applicationContext) }
    val messageScheduler = remember(context) { AndroidMessageScheduler(context.applicationContext) }
    val shortcuts = remember { mutableStateListOf<ScheduledAppShortcut>().apply { addAll(store.load()) } }
    val messages = remember { mutableStateListOf<ScheduledMessage>().apply { addAll(messageStore.load()) } }
    var onboardingComplete by remember {
        mutableStateOf(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ONBOARDING, false))
    }
    var showBuilder by rememberSaveable { mutableStateOf(false) }
    var showMessageBuilder by rememberSaveable { mutableStateOf<MessagePlatform?>(null) }
    var editingShortcutId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingMessageId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingShortcut = shortcuts.firstOrNull { it.id == editingShortcutId }
    val editingMessage = messages.firstOrNull { it.id == editingMessageId }
    var showPermissions by rememberSaveable { mutableStateOf(false) }
    val workspace = rememberSaveableStateHolder()
    BackHandler(showPermissions || editingShortcut != null || editingMessage != null || showBuilder || showMessageBuilder != null) {
        when {
            showPermissions -> showPermissions = false
            editingShortcut != null -> editingShortcutId = null
            editingMessage != null -> editingMessageId = null
            showBuilder -> showBuilder = false
            else -> showMessageBuilder = null
        }
    }

    fun scheduleShortcut(item: ScheduledAppShortcut): ScheduledAppShortcut {
        if (!item.isEnabled) {
            runCatching { scheduler.cancelById(item.id) }
            return item
        }
        if (scheduler.schedule(item)) return item
        runCatching { scheduler.cancelById(item.id) }
        Toast.makeText(
            context,
            if (ar) {
                "تعذر جدولة المهمة. تم حفظها كمتوقفة بدل إظهارها كمفعلة."
            } else {
                "Could not schedule this task. It was saved as paused instead of appearing active."
            },
            Toast.LENGTH_LONG,
        ).show()
        return item.copy(isEnabled = false)
    }

    fun scheduleMessage(item: ScheduledMessage): ScheduledMessage {
        if (!item.isEnabled) {
            runCatching { messageScheduler.cancelById(item.id) }
            return item
        }
        if (messageScheduler.schedule(item)) return item
        runCatching { messageScheduler.cancelById(item.id) }
        Toast.makeText(
            context,
            if (ar) {
                "تعذر جدولة الرسالة. تم حفظها كمتوقفة بدل إظهارها كمفعلة."
            } else {
                "Could not schedule this message. It was saved as paused instead of appearing active."
            },
            Toast.LENGTH_LONG,
        ).show()
        return item.copy(isEnabled = false)
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, store, messageStore) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val currentShortcuts = store.load()
                val currentMessages = messageStore.load()
                if (shortcuts.toList() != currentShortcuts) {
                    shortcuts.clear()
                    shortcuts.addAll(currentShortcuts)
                }
                if (messages.toList() != currentMessages) {
                    messages.clear()
                    messages.addAll(currentMessages)
                }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        val shortcutRestored = shortcuts.filter { it.isEnabled }.map { shortcut ->
            runCatching { scheduler.schedule(shortcut) }.getOrDefault(false)
        }
        val messageRestored = messages.filter { it.isEnabled }.map { message ->
            runCatching { messageScheduler.schedule(message) }.getOrDefault(false)
        }
        if (false in shortcutRestored || false in messageRestored) {
            val retryQueued = runCatching { ScheduleRestore.enqueueRetry(context.applicationContext) }.isSuccess
            val note = if (retryQueued) {
                if (ar) "تعذّر إعادة جدولة بعض المواعيد. ستتم إعادة المحاولة تلقائيًا."
                else "Some schedules could not be restored. Shortcut will retry automatically."
            } else {
                if (ar) "تعذّر إعادة جدولة بعض المواعيد. افتح المهام المجدولة وراجع إعداداتها."
                else "Some schedules could not be restored. Open Scheduled tasks and review their settings."
            }
            Toast.makeText(context, note, Toast.LENGTH_LONG).show()
        }
    }

    when {
        !onboardingComplete -> OnboardingScreen(
            onDone = {
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putBoolean(KEY_ONBOARDING, true).apply()
                onboardingComplete = true
            },
        )
        showPermissions -> PermissionsScreen(onBack = { showPermissions = false })
        editingShortcut != null -> CreateShortcutScreen(
            initial = editingShortcut,
            onCancel = { editingShortcutId = null },
            onSave = { saved ->
                val persisted = scheduleShortcut(saved)
                val index = shortcuts.indexOfFirst { it.id == persisted.id }
                if (index >= 0) shortcuts[index] = persisted else shortcuts.add(persisted)
                store.save(shortcuts)
                editingShortcutId = null
            },
        )
        editingMessage != null -> CreateMessageScreen(
            initial = editingMessage,
            initialPlatform = editingMessage.platform,
            onCancel = { editingMessageId = null },
            onSave = { saved ->
                val persisted = scheduleMessage(saved)
                val index = messages.indexOfFirst { it.id == persisted.id }
                if (index >= 0) messages[index] = persisted else messages.add(persisted)
                messageStore.save(messages)
                editingMessageId = null
            },
        )
        showBuilder -> CreateShortcutScreen(
            onCancel = { showBuilder = false },
            onSave = { shortcut ->
                val persisted = scheduleShortcut(shortcut)
                val existing = shortcuts.indexOfFirst { it.id == persisted.id }
                if (existing < 0) shortcuts.add(persisted) else shortcuts[existing] = persisted
                store.save(shortcuts)
                showBuilder = false
            },
        )
        showMessageBuilder != null -> CreateMessageScreen(
            initialPlatform = showMessageBuilder ?: MessagePlatform.WHATSAPP,
            onCancel = { showMessageBuilder = null },
            onSave = { message ->
                val persisted = scheduleMessage(message)
                val existing = messages.indexOfFirst { it.id == persisted.id }
                if (existing < 0) messages.add(persisted) else messages[existing] = persisted
                messageStore.save(messages)
                showMessageBuilder = null
            },
        )
        else -> workspace.SaveableStateProvider("workspace") {
            MainShell(
                shortcuts = shortcuts,
                messages = messages,
                onCreateShortcut = { showBuilder = true },
                onCreateMessage = { showMessageBuilder = it },
                onEditShortcut = { editingShortcutId = it.id },
                onEditMessage = { editingMessageId = it.id },
                onOpenPermissions = { showPermissions = true },
            )
        }
    }
}

@Composable
private fun OnboardingScreen(onDone: () -> Unit) {
    val pages = listOf(
        R.string.onboarding_title_1 to R.string.onboarding_body_1,
        R.string.onboarding_title_2 to R.string.onboarding_body_2,
        R.string.onboarding_title_3 to R.string.onboarding_body_3,
    )
    var page by rememberSaveable { mutableIntStateOf(0) }
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            modifier = Modifier.size(72.dp),
            shape = CircleShape,
            color = if (page == 2) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
        ) {
            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (page == 2) Icons.Default.Language else Icons.Default.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(34.dp),
                    tint = if (page == 2) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(stringResource(pages[page].first), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(pages[page].second),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(18.dp))
        Text(
            "${page + 1} / ${pages.size}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(28.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onDone) { Text(stringResource(R.string.skip)) }
            Button(onClick = { if (page < pages.lastIndex) page++ else onDone() }) {
                Text(stringResource(if (page < pages.lastIndex) R.string.next else R.string.get_started))
            }
        }
    }
}

private enum class AutomationPage { HUB, CREATE, TEMPLATES, HISTORY }

@Composable
private fun MainShell(
    shortcuts: List<ScheduledAppShortcut>,
    messages: List<ScheduledMessage>,
    onCreateShortcut: () -> Unit,
    onCreateMessage: (MessagePlatform) -> Unit,
    onEditShortcut: (ScheduledAppShortcut) -> Unit,
    onEditMessage: (ScheduledMessage) -> Unit,
    onOpenPermissions: () -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val ar = LocalConfiguration.current.locales[0].language == "ar"
    val preferences = remember(context) { ToolPreferencesStore(context.applicationContext) }
    val reporter = remember(context) { TaskExecutionReporter(context.applicationContext) }
    val routineStore = remember(context) { RoutineStore(context.applicationContext) }
    val tools = remember { ToolCatalog.all() }
    var selected by rememberSaveable { mutableStateOf(MainTab.HOME) }
    var group by rememberSaveable { mutableStateOf<WorkspaceGroup?>(null) }
    var automation by rememberSaveable { mutableStateOf(AutomationPage.HUB) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchingFromTools by rememberSaveable { mutableStateOf(false) }
    var homeSearchRequests by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var favorites by remember { mutableStateOf(preferences.favorites()) }
    var recents by remember { mutableStateOf(preferences.recents()) }
    val states = rememberSaveableStateHolder()
    DisposableEffect(owner, preferences) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                favorites = preferences.favorites()
                recents = preferences.recents()
                refresh++
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val latest = remember(refresh) { reporter.last() }
    val relevant = selected == MainTab.AUTOMATION || (selected == MainTab.HOME && query.isNotBlank())
    val routineSummaries = remember(refresh, relevant) { if (relevant) routineStore.summaries() else emptyList() }
    val searchActive = selected == MainTab.HOME && query.isNotBlank()
    val searchItems = remember(searchActive, tools, routineSummaries, ar, shortcuts.toList(), messages.toList()) {
        if (!searchActive) emptyList() else buildList {
            addAll(tools.map { WorkspaceCatalog.command(it, ar) })
            addAll(WorkspaceCatalog.templatePresets(ar))
            addAll(WorkspaceCatalog.starterTemplates(ar))
            routineSummaries.forEach { add(CommandItem("routine:${it.id}", it.name, listOf(it.triggerName), CommandKind.ROUTINE)) }
            shortcuts.forEach { add(CommandItem("scheduled-app:${it.id}", it.name, listOf(it.packageName), CommandKind.SCHEDULED)) }
            messages.forEach { add(CommandItem("scheduled-message:${it.id}", it.name, listOf(it.platform.name), CommandKind.SCHEDULED)) }
            RoutineTemplateCatalog.templates().forEachIndexed { index, item ->
                add(CommandItem("template:$index", RoutineTemplateCatalog.title(item, ar),
                    listOf(RoutineTemplateCatalog.title(item, true), RoutineTemplateCatalog.title(item, false), item.name),
                    CommandKind.TEMPLATE))
            }
        }
    }
    val matches = remember(searchItems, query) { CommandSearch.filter(searchItems, query) }

    fun openTools(groupValue: WorkspaceGroup? = null) {
        searchingFromTools = false
        group = groupValue
        selected = MainTab.TOOLS
    }
    fun closeToolSearch() {
        searchingFromTools = false
        query = ""
        homeSearchRequests = 0
        selected = MainTab.TOOLS
    }
    fun openAutomation(page: AutomationPage) {
        automation = page
        selected = MainTab.AUTOMATION
    }
    fun openRoutine(mode: String = "", id: String? = null, template: Int? = null) {
        context.startActivity(
            Intent(context, MyAutomationsActivity::class.java).apply {
                putExtra(MyAutomationsActivity.EXTRA_START_MODE, mode)
                id?.let { putExtra(MyAutomationsActivity.EXTRA_ROUTINE_ID, it) }
                template?.let { putExtra(MyAutomationsActivity.EXTRA_TEMPLATE_INDEX, it) }
            }
        )
    }
    fun openScheduled() { context.startActivity(Intent(context, ScheduledTasksManagerActivity::class.java)) }
    fun openTool(id: ToolId) {
        recents = preferences.recordRecent(id)
        context.startActivity(ToolRouter.intent(context, id))
    }
    fun toggleFavorite(id: ToolId) { favorites = preferences.toggleFavorite(id) }
    fun selectMatch(item: CommandItem) {
        val id = item.id.substringAfter(':')
        when (item.id.substringBefore(':')) {
            "tool" -> runCatching { ToolId.valueOf(id) }.getOrNull()?.let(::openTool)
            "routine" -> openRoutine(id = id)
            "template" -> openRoutine(MyAutomationsActivity.MODE_TEMPLATES, template = id.toIntOrNull())
            "preset" -> TemplateToolPresets.entries.firstOrNull { it.id == id }?.let {
                TemplateLibraryStore(context).recordOpen(it.id)
                openTool(it.tool)
            }
            "starter" -> when (id) {
                "scheduled_app" -> onCreateShortcut()
                "whatsapp" -> onCreateMessage(MessagePlatform.WHATSAPP)
                "telegram" -> onCreateMessage(MessagePlatform.TELEGRAM)
                else -> Unit
            }
            "scheduled-app" -> shortcuts.firstOrNull { it.id == id }?.let(onEditShortcut)
            "scheduled-message" -> messages.firstOrNull { it.id == id }?.let(onEditMessage)
        }
    }

    BackHandler(selected != MainTab.HOME || query.isNotEmpty() || searchingFromTools) {
        when {
            selected == MainTab.HOME && searchingFromTools -> closeToolSearch()
            selected == MainTab.TOOLS && group != null -> group = null
            selected == MainTab.AUTOMATION && automation != AutomationPage.HUB -> automation = AutomationPage.HUB
            selected != MainTab.HOME -> selected = MainTab.HOME
            else -> query = ""
        }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp) {
                MainTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = selected == tab,
                        onClick = {
                            if (searchingFromTools) {
                                searchingFromTools = false
                                query = ""
                                homeSearchRequests = 0
                            }
                            if (selected == tab && tab == MainTab.TOOLS) group = null
                            if (selected == tab && tab == MainTab.AUTOMATION) automation = AutomationPage.HUB
                            selected = tab
                        },
                        modifier = Modifier.testTag("workspace_tab_${tab.name.lowercase(java.util.Locale.ROOT)}"),
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = {
                            Text(
                                if (tab == MainTab.AUTOMATION) (if (ar) "الأتمتة" else "Automation") else stringResource(tab.label),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                }
            }
        },
    ) { padding ->
        states.SaveableStateProvider(selected.name) {
            when (selected) {
                MainTab.HOME -> WorkspaceHome(
                    padding, ar, query, { query = it }, homeSearchRequests, { homeSearchRequests = 0 }, matches, ::selectMatch, favorites,
                    WorkspaceCatalog.homeShelf(tools, favorites, recents),
                    latestTitle = latest?.let { if (ar) it.summaryAr else it.summaryEn },
                    latestDetail = if (ar) "آخر تنفيذ • افتح سجل التنفيذ" else "Latest activity • Open execution history",
                    onHistory = { openAutomation(AutomationPage.HISTORY) }, onGroup = ::openTools,
                    onOpen = ::openTool, onFavorite = ::toggleFavorite, onCreate = { openAutomation(AutomationPage.CREATE) },
                    onBrowse = { openTools() }, onExitSearch = if (searchingFromTools) ::closeToolSearch else null,
                )
                MainTab.TOOLS -> states.SaveableStateProvider("tools_${group?.name ?: "categories"}") {
                    WorkspaceTools(
                        padding, ar, group, tools, favorites, ::openTools, { group = null }, ::openTool, ::toggleFavorite,
                        onSearch = {
                            query = ""
                            searchingFromTools = true
                            selected = MainTab.HOME
                            homeSearchRequests++
                        },
                    )
                }
                MainTab.AUTOMATION -> {
                    states.SaveableStateProvider("automation_${automation.name}") {
                        when (automation) {
                            AutomationPage.HUB -> WorkspaceAutomation(
                                padding, ar, routineSummaries.count { it.enabled }, routineSummaries.count { !it.enabled },
                                shortcuts.size + messages.size,
                                onCreate = { automation = AutomationPage.CREATE },
                                onMy = { openRoutine() }, onTemplates = { automation = AutomationPage.TEMPLATES },
                                onScheduled = ::openScheduled, onHistory = { automation = AutomationPage.HISTORY },
                            )
                            AutomationPage.CREATE -> WorkspaceCreate(
                                padding, ar, onBack = { automation = AutomationPage.HUB },
                                onAdvanced = { openRoutine(MyAutomationsActivity.MODE_CREATE) },
                                onApp = onCreateShortcut, onMessage = onCreateMessage,
                                onScreenshot = { openRoutine(MyAutomationsActivity.MODE_SCREENSHOT) },
                            )
                            AutomationPage.TEMPLATES -> TemplatesScreen(
                                padding, onCreateShortcut, onCreateMessage, onBack = { automation = AutomationPage.HUB },
                                onOpenAdvancedTemplates = { openRoutine(MyAutomationsActivity.MODE_TEMPLATES) },
                                onOpenScreenshotTemplate = { openRoutine(MyAutomationsActivity.MODE_SCREENSHOT) },
                            )
                            AutomationPage.HISTORY -> Column(Modifier.fillMaxSize().padding(padding)) {
                                TextButton(onClick = { automation = AutomationPage.HUB }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                                    Text(if (ar) "رجوع إلى الأتمتة" else "Back to automation", Modifier.padding(start = 8.dp))
                                }
                                ExecutionHistoryScreen(PaddingValues())
                            }
                        }
                    }
                }
                MainTab.SETTINGS -> SettingsScreen(padding, onOpenPermissions, onOpenHistory = { openAutomation(AutomationPage.HISTORY) })
            }
        }
    }
}

@Composable
private fun SectionLabel(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TemplatesScreen(
    padding: PaddingValues,
    onCreateShortcut: () -> Unit,
    onCreateMessage: (MessagePlatform) -> Unit,
    onBack: () -> Unit,
    onOpenAdvancedTemplates: () -> Unit,
    onOpenScreenshotTemplate: () -> Unit,
) {
    val configuration = LocalConfiguration.current
    val ar = configuration.locales[0].language == "ar"
    var templateSearch by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val store = remember(context) { TemplateLibraryStore(context) }
    val toolStore = remember(context) { ToolPreferencesStore(context.applicationContext) }
    var favorites by remember { mutableStateOf(store.favorites()) }
    var recent by remember { mutableStateOf(store.recent()) }
    var selectedCategory by rememberSaveable { mutableStateOf(TemplateLibraryFilter.ALL) }
    data class TemplateUi(val id: String, val category: String, val title: String, val description: String, val accent: Color, val action: () -> Unit)
    val templates = listOf(
        TemplateUi("advanced", "automation", if (ar) "قوالب الأتمتة المتقدمة" else "Advanced automations",
            if (ar) "سلاسل إجراءات جاهزة يمكنك تعديلها" else "Ready multi-step workflows to customize",
            MaterialTheme.colorScheme.primary, onOpenAdvancedTemplates),
        TemplateUi("screenshot", "media", if (ar) "فتح تطبيق وتصوير الشاشة" else "Open app and capture screen",
            if (ar) "اختر التطبيق وأضف التاريخ واحفظ الصورة" else "Choose an app, stamp the date and save the image",
            MaterialTheme.colorScheme.secondary, onOpenScreenshotTemplate),
        TemplateUi("scheduled_app", "automation", stringResource(R.string.template_open_app),
            if (ar) "افتح تطبيقًا في وقت تحدده" else "Open an app at a chosen time",
            MaterialTheme.colorScheme.primary, onCreateShortcut),
        TemplateUi("whatsapp", "messaging", stringResource(R.string.template_whatsapp),
            if (ar) "إعداد رسالة واتساب مجدولة" else "Prepare a scheduled WhatsApp message",
            MaterialTheme.colorScheme.secondary) { onCreateMessage(MessagePlatform.WHATSAPP) },
        TemplateUi("telegram", "messaging", stringResource(R.string.template_telegram),
            if (ar) "إعداد رسالة تيليجرام" else "Prepare a Telegram message",
            MaterialTheme.colorScheme.tertiary) { onCreateMessage(MessagePlatform.TELEGRAM) },
    ) + TemplateToolPresets.entries.map { preset ->
        TemplateUi(
            id = preset.id,
            category = preset.category,
            title = if (ar) preset.titleAr else preset.titleEn,
            description = if (ar) preset.descriptionAr else preset.descriptionEn,
            accent = when (preset.category) {
                "pdf" -> MaterialTheme.colorScheme.primary
                "images" -> MaterialTheme.colorScheme.secondary
                "files" -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.primary
            },
            action = {
                context.startActivity(ToolRouter.intent(context, preset.tool))
                toolStore.recordRecent(preset.tool)
            },
        )
    }
    val visibleTemplates = TemplateLibraryFilter.select(
        templates.map { template ->
            val preset = TemplateToolPresets.entries.firstOrNull { it.id == template.id }
            TemplateDescriptor(
                template.id, template.title, template.description, template.category,
                searchTerms = preset?.let {
                    "${it.titleAr} ${it.titleEn} ${it.descriptionAr} ${it.descriptionEn}"
                }.orEmpty(),
            )
        },
        templateSearch, selectedCategory, favorites, recent,
    ).mapNotNull { descriptor -> templates.firstOrNull { it.id == descriptor.id } }
    val openTemplate: (TemplateUi) -> Unit = { template ->
        recent = store.recordOpen(template.id)
        template.action()
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, if (ar) "رجوع إلى الأتمتة" else "Back to automation")
                }
                SectionLabel(
                    title = stringResource(R.string.ready_templates),
                    subtitle = if (ar) "ابدأ من قالب جاهز ثم عدله كما تريد" else "Start from a ready template and make it yours",
                )
            }
        }
        item {
            androidx.compose.material3.OutlinedTextField(
                value = templateSearch,
                onValueChange = { templateSearch = it },
                label = { Text(if (ar) "ابحث عن قالب" else "Search templates") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val filters = listOf(
                    TemplateLibraryFilter.ALL to (if (ar) "الكل" else "All"),
                    TemplateLibraryFilter.FAVORITES to (if (ar) "المفضلة" else "Favorites"),
                    TemplateLibraryFilter.RECENT to (if (ar) "الأخيرة" else "Recent"),
                    "automation" to (if (ar) "الأتمتة" else "Automation"),
                    "messaging" to (if (ar) "الرسائل" else "Messages"),
                    "media" to (if (ar) "الوسائط" else "Media"),
                    "pdf" to "PDF",
                    "images" to (if (ar) "الصور" else "Images"),
                    "files" to (if (ar) "الملفات" else "Files"),
                    "quick" to (if (ar) "أدوات سريعة" else "Quick"),
                )
                items(filters.size) { index ->
                    val (key, label) = filters[index]
                    androidx.compose.material3.FilterChip(
                        selected = selectedCategory == key,
                        onClick = { selectedCategory = key },
                        label = { Text(label) },
                    )
                }
            }
        }
        if (visibleTemplates.isEmpty()) {
            item {
                InlineNotice(
                    title = if (ar) "لا توجد قوالب مطابقة" else "No matching templates",
                    body = if (ar) "جرّب البحث بكلمة أخرى أو امسح حقل البحث." else "Try another term or clear your search.",
                    color = MaterialTheme.colorScheme.primary,
                    action = {
                        TextButton(onClick = { templateSearch = ""; selectedCategory = TemplateLibraryFilter.ALL }) {
                            Text(if (ar) "عرض جميع القوالب" else "Show all templates")
                        }
                    },
                )
            }
        }
        items(visibleTemplates, key = { it.id }) { template ->
            ElevatedCard(shape = RoundedCornerShape(26.dp), 
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.elevatedCardColors(containerColor = template.accent.copy(alpha = 0.09f)),
                onClick = { openTemplate(template) },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AccentIcon(Icons.Default.AutoAwesome, template.accent)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(template.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            template.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { favorites = store.toggleFavorite(template.id) }) {
                        Icon(
                            imageVector = if (template.id in favorites) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = if (template.id in favorites) {
                                if (ar) "إزالة من المفضلة" else "Remove from favorites"
                            } else {
                                if (ar) "إضافة إلى المفضلة" else "Add to favorites"
                            },
                            tint = template.accent,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(padding: PaddingValues, onOpenPermissions: () -> Unit, onOpenHistory: () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val ar = configuration.locales[0].language == "ar"
    val crashStore = remember(context) { CrashLogStore(context.applicationContext) }
    var crashRecord by remember { mutableStateOf(crashStore.last()) }
    var infoDialog by rememberSaveable { mutableStateOf<String?>(null) }
    val packageInfo = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
    }
    val versionName = packageInfo?.versionName.orEmpty()
    val buildNumber = packageInfo?.let { androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(it) }
    var clearTemporary by rememberSaveable { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    fun openProjectPage(path: String = "") {
        val base = "https://github.com/aljwaal1/Shortcut"
        val uri = Uri.parse(if (path.isBlank()) base else base + "/" + path)
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { WorkspaceHeading(stringResource(R.string.settings), if (ar) "تحكّم في خيارات التطبيق وبياناتك" else "Manage app preferences and your data") }
        item { WorkspaceHeading(if (ar) "المظهر واللغة" else "Appearance & language",
            if (ar) "يتبع حجم الخط إعدادات العرض في أندرويد" else "Text size follows Android display settings") }
        item {
            ElevatedCard(shape = RoundedCornerShape(26.dp), 
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AccentIcon(Icons.Default.Language, MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.language), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { setAppLocale("ar") }) { Text("العربية") }
                        TextButton(onClick = { setAppLocale("en") }) { Text("English") }
                        TextButton(onClick = { setAppLocale("") }) { Text(stringResource(R.string.language_system)) }
                    }
                }
            }
        }
        item {
            ElevatedCard(shape = RoundedCornerShape(26.dp), 
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)),
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AccentIcon(Icons.Default.Settings, MaterialTheme.colorScheme.tertiary)
                        Text(stringResource(R.string.theme), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    val currentThemeMode = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .getInt("theme_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = {
                            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                                .putInt("theme_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM).apply()
                            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
                        }) {
                            Text(if (ar) "النظام" else "System")
                        }
                        TextButton(onClick = {
                            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                                .putInt("theme_mode", AppCompatDelegate.MODE_NIGHT_NO).apply()
                            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
                        }) {
                            Text(if (ar) "فاتح" else "Light")
                        }
                        TextButton(onClick = {
                            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                                .putInt("theme_mode", AppCompatDelegate.MODE_NIGHT_YES).apply()
                            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
                        }) {
                            Text(if (ar) "داكن" else "Dark")
                        }
                    }
                    Text(
                        when (currentThemeMode) {
                            AppCompatDelegate.MODE_NIGHT_NO -> if (ar) "المظهر الحالي: فاتح" else "Current appearance: Light"
                            AppCompatDelegate.MODE_NIGHT_YES -> if (ar) "المظهر الحالي: داكن" else "Current appearance: Dark"
                            else -> if (ar) "المظهر الحالي: حسب النظام" else "Current appearance: System"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item { WorkspaceHeading(if (ar) "التصوير والتسجيل" else "Capture & recording",
            if (ar) "اضبط الأزرار العائمة والمؤشرات" else "Configure floating controls and indicators") }
        item { WorkspaceCard(
            if (ar) "التقاط الشاشة والزر العائم" else "Screen capture and floating button",
            if (ar) "الظهور والموضع والحجم ومدة التفعيل" else "Visibility, position, size and session duration",
            Icons.Default.CameraAlt, Modifier.fillMaxWidth().testTag("settings_screenshot"), group = WorkspaceGroup.MEDIA,
        ) { context.startActivity(Intent(context, FloatingScreenshotSetupActivity::class.java)) } }
        item { WorkspaceCard(
            if (ar) "تسجيل الشاشة فيديو" else "Screen recording",
            if (ar) "الزر العائم ومؤشر التسجيل وخيارات البدء والإيقاف" else "Floating controls, recording indicator and start/stop options",
            Icons.Default.CameraAlt, Modifier.fillMaxWidth().testTag("settings_recording"), group = WorkspaceGroup.MEDIA,
        ) { context.startActivity(Intent(context, FloatingVideoSetupActivity::class.java)) } }
        item { WorkspaceHeading(if (ar) "الخصوصية والأذونات" else "Privacy & permissions",
            if (ar) "راجع ما تحتاجه كل ميزة ولماذا" else "See what each capability needs and why") }
        item { WorkspaceCard(stringResource(R.string.permissions),
            if (ar) "الإشعارات والمواعيد الدقيقة وظهور الأزرار العائمة" else "Notifications, exact alarms and floating controls",
            Icons.Default.Settings, Modifier.fillMaxWidth().testTag("settings_permissions"), group = WorkspaceGroup.LANGUAGE, onClick = onOpenPermissions) }
        item { WorkspaceCard(stringResource(R.string.privacy),
            if (ar) "كيف يتعامل Shortcut مع البيانات" else "How Shortcut handles data",
            Icons.Default.Settings, Modifier.fillMaxWidth(), group = WorkspaceGroup.LANGUAGE) { infoDialog = "privacy" } }
        item { WorkspaceHeading(if (ar) "البيانات والنسخ الاحتياطي" else "Data & backups",
            if (ar) "تحكم في مهامك وملفاتك المحلية" else "Manage local tasks and files") }
        item { WorkspaceCard(stringResource(R.string.backup),
            if (ar) "تصدير المهام والأتمتة أو استعادتها" else "Export or restore tasks and automations",
            Icons.Default.CollectionsBookmark, Modifier.fillMaxWidth().testTag("settings_backup"), group = WorkspaceGroup.FILES,
        ) { context.startActivity(Intent(context, BackupTransferActivity::class.java)) } }
        item { WorkspaceCard(if (ar) "تنظيف الملفات المؤقتة" else "Clean up temporary files",
            if (ar) "ملفات معالجة قديمة فقط؛ لا يمس الملفات المحفوظة" else "Old working files only; saved files are preserved",
            Icons.Default.Delete, Modifier.fillMaxWidth(), group = WorkspaceGroup.FILES) { clearTemporary = true } }
        item { WorkspaceHeading(if (ar) "حول التطبيق" else "About this app",
            if (ar) "الإصدار $versionName • البناء ${buildNumber ?: "—"}" else "Version $versionName • Build ${buildNumber ?: "—"}") }
        item { WorkspaceCard(stringResource(R.string.about),
            if (ar) "معلومات التطبيق" else "App information",
            Icons.Default.AutoAwesome, Modifier.fillMaxWidth()) { infoDialog = "about" } }
        item { WorkspaceCard(if (ar) "سجل التحديثات" else "Release notes",
            if (ar) "اطّلع على تحديثات Shortcut على GitHub" else "See Shortcut updates on GitHub",
            Icons.Default.ListAlt, Modifier.fillMaxWidth()) { openProjectPage("releases") } }
        item { WorkspaceCard(stringResource(R.string.report_problem),
            if (ar) "افتح صفحة المشروع واكتب المشكلة" else "Describe a problem on the project page",
            Icons.Default.BugReport, Modifier.fillMaxWidth()) { openProjectPage("issues/new") } }
        item { WorkspaceCard(stringResource(R.string.feedback),
            if (ar) "شارك اقتراحًا أو راجع الملاحظات الحالية" else "Suggest an improvement or review feedback",
            Icons.Default.Chat, Modifier.fillMaxWidth()) { openProjectPage("issues") } }
        item { WorkspaceCard(if (ar) "سجل التنفيذ" else "Execution history",
            if (ar) "النتائج الأخيرة والتقارير" else "Recent results and reports",
            Icons.Default.History, Modifier.fillMaxWidth(), onClick = onOpenHistory) }
        if (crashRecord != null) {
            item {
                ElevatedCard(shape = RoundedCornerShape(26.dp), 
                    onClick = { infoDialog = "crash" },
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.07f)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(17.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AccentIcon(Icons.Default.History, MaterialTheme.colorScheme.error)
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (ar) "آخر توقف غير متوقع" else "Last unexpected crash",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                crashRecord?.displayTime().orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text("→", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
    if (clearTemporary) {
        AlertDialog(
            onDismissRequest = { clearTemporary = false },
            title = { Text(if (ar) "تنظيف الملفات المؤقتة؟" else "Clean up temporary files?") },
            text = { Text(if (ar) "تُحذف ملفات العمل التي مضى عليها أكثر من سبعة أيام فقط. لا تُحذف المستندات المحفوظة أو النسخ الاحتياطية."
                else "Only working files older than seven days are removed. Saved documents and backups are not deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    clearTemporary = false
                    scope.launch {
                        val removed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            WorkspaceTemporaryFiles.clean(context.cacheDir)
                        }
                        Toast.makeText(context,
                            if (ar) "الملفات المؤقتة المحذوفة: $removed" else "Temporary files removed: $removed",
                            Toast.LENGTH_SHORT).show()
                    }
                }) { Text(if (ar) "تنظيف" else "Clean") }
            },
            dismissButton = { TextButton(onClick = { clearTemporary = false }) { Text(if (ar) "إلغاء" else "Cancel") } },
        )
    }

    infoDialog?.let { dialog ->
        val isPrivacy = dialog == "privacy"
        val isCrash = dialog == "crash"
        AlertDialog(
            onDismissRequest = { infoDialog = null },
            title = {
                Text(
                    when {
                        isCrash -> if (ar) "تفاصيل آخر توقف" else "Last crash details"
                        isPrivacy -> stringResource(R.string.privacy)
                        else -> stringResource(R.string.about)
                    },
                    fontWeight = FontWeight.ExtraBold,
                )
            },
            text = {
                Text(
                    when {
                        isCrash -> {
                            val record = crashRecord
                            if (record == null) {
                                if (ar) "لا توجد تفاصيل متاحة." else "No crash details available."
                            } else {
                                record.displayTime() + "\n" +
                                    (if (ar) "المسار: " else "Thread: ") + record.threadName + "\n\n" +
                                    record.summary + "\n\n" + record.stackTrace.take(5000)
                            }
                        }
                        isPrivacy -> {
                            if (ar) "يعمل Shortcut محليًا قدر الإمكان ولا يحتاج إلى حساب. لا يرسل بياناتك إلى خادم خاص بالتطبيق. بعض الميزات تتصل بخدمات خارجية فقط عندما تطلب ذلك، مثل Telegram Bot API أو فتح روابط خارجية. يمكنك مراجعة الصلاحيات من صفحة الصلاحيات."
                            else "Shortcut works locally whenever possible and does not require an account. It does not send your data to an app-owned server. Some features contact external services only when you request them, such as the Telegram Bot API or opening external links. You can review permissions from the Permissions screen."
                        }
                        else -> {
                            if (ar) "Shortcut $versionName — تطبيق أندرويد محلي للأتمتة والأدوات اليومية. صُمم ليجمع الجدولة والأدوات والاختصارات في واجهة واحدة سريعة."
                            else "Shortcut $versionName — a local-first Android automation and utility app designed to combine scheduling, tools and shortcuts in one fast interface."
                        }
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { infoDialog = null }) {
                    Text(if (ar) "حسنًا" else "OK")
                }
            },
            dismissButton = if (isCrash) {
                {
                    TextButton(onClick = {
                        crashStore.clear()
                        crashRecord = null
                        infoDialog = null
                    }) {
                        Text(if (ar) "مسح السجل" else "Clear log")
                    }
                }
            } else null,
        )
    }
}

@Composable
private fun PermissionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val configuration = LocalConfiguration.current
    val ar = configuration.locales[0].language == "ar"
    var refreshKey by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refreshKey++ }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationsGranted = remember(refreshKey) {
        androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    val alarmManager = remember(context) { context.getSystemService(AlarmManager::class.java) }
    val exactAlarmGranted = remember(refreshKey) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
    }

    val overlayGranted = remember(refreshKey) { Settings.canDrawOverlays(context) }
    val settingsLabel = if (ar) "فتح إعدادات أندرويد" else "Open Android settings"
    val permissionDisabled = if (ar) "غير مفعّلة" else "Not enabled"

    fun openPermissionSetting(intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(context,
                if (ar) "تعذّر فتح هذه الصفحة. راجع صفحة Shortcut في إعدادات التطبيقات."
                else "This settings page is unavailable. Open Shortcut in Android’s app settings.",
                Toast.LENGTH_LONG,
            ).show()
        } catch (_: SecurityException) {
            Toast.makeText(context,
                if (ar) "لا يسمح الجهاز بفتح هذا الإعداد. راجع إعدادات الجهاز."
                else "Your device restricts this setting. Check device settings.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                }
                Column {
                    Text(stringResource(R.string.permissions), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                    Text(
                        if (ar) "لا نطلب إلا ما تحتاجه الميزة" else "Only permissions needed by the feature",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            PermissionCard(
                title = stringResource(R.string.notification_permission),
                description = if (ar) "تسمح بعرض النتائج والرسائل الجاهزة وزر «فتح الآن». إذا أوقفتها فلن تظهر هذه التنبيهات."
                else "Shows task results, prepared messages and the Open now fallback. These alerts won’t appear if notifications are off.",
                granted = notificationsGranted,
                actionLabel = settingsLabel,
                disabledLabel = permissionDisabled,
                action = if (!notificationsGranted) {
                    {
                        openPermissionSetting(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                        )
                    }
                } else null,
            )
        }
        item {
            PermissionCard(
                title = stringResource(R.string.exact_alarm_permission),
                description = if (ar) "لتنفيذ المهام في موعدها بدقة. بدونها قد يشغّل أندرويد المهمة في وقت تقريبي."
                else "Helps tasks run at their exact time. Without it, Android may run the task at an approximate time.",
                granted = exactAlarmGranted,
                actionLabel = settingsLabel,
                disabledLabel = permissionDisabled,
                action = if (!exactAlarmGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    {
                        openPermissionSetting(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")),
                        )
                    }
                } else null,
            )
        }
        item {
            PermissionCard(
                title = if (ar) "الظهور فوق التطبيقات" else "Display over other apps",
                description = if (ar) "يسمح بإظهار زر عائم للتصوير والتسجيل. هذا الإذن وحده لا يبدأ التقاط الشاشة."
                else "Allows the floating screenshot and recording controls to appear. It does not start screen capture by itself.",
                granted = overlayGranted,
                actionLabel = settingsLabel,
                disabledLabel = permissionDisabled,
                action = if (!overlayGranted) {
                    {
                        openPermissionSetting(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
                        )
                    }
                } else null,
            )
        }
        item {
            WorkspaceHeading(
                if (ar) "موافقة التقاط الشاشة" else "Screen capture consent",
                if (ar) "عند بدء الالتقاط، استخدم نافذة أندرويد لتأكيد المشاركة. لا يمكن منحها مسبقًا هنا."
                else "When you start capturing, confirm sharing in the Android dialog. You can’t grant this ahead of time here.",
            )
        }

    }
}

@Composable
private fun PermissionCard(
    title: String, description: String, granted: Boolean, actionLabel: String,
    disabledLabel: String, action: (() -> Unit)?,
) {
    val accent = if (granted) Color(0xFF1B9C68) else MaterialTheme.colorScheme.tertiary
    ElevatedCard(shape = RoundedCornerShape(26.dp), 
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(containerColor = accent.copy(alpha = 0.08f)),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = CircleShape, color = accent.copy(alpha = 0.16f), modifier = Modifier.size(12.dp)) {}
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                if (granted) stringResource(R.string.permission_granted) else disabledLabel,
                style = MaterialTheme.typography.labelLarge,
                color = accent,
                fontWeight = FontWeight.Bold,
            )
            if (action != null) Button(onClick = action) { Text(actionLabel) }
        }
    }
}

private fun setAppLocale(tag: String) {
    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
}
