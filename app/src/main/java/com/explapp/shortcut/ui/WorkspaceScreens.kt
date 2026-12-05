package com.explapp.shortcut.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.explapp.shortcut.search.CommandItem
import com.explapp.shortcut.search.CommandKind
import com.explapp.shortcut.tools.ShortcutTool
import com.explapp.shortcut.tools.ToolId

internal fun WorkspaceGroup.icon(): ImageVector = when (this) {
    WorkspaceGroup.FILES -> Icons.Default.Description
    WorkspaceGroup.MEDIA -> Icons.Default.Image
    WorkspaceGroup.LANGUAGE -> Icons.Default.Language
    WorkspaceGroup.ACCOUNTING -> Icons.Default.Calculate
    WorkspaceGroup.AUTOMATION -> Icons.Default.AutoAwesome
    WorkspaceGroup.UTILITIES -> Icons.Default.Build
}

@Composable
private fun WorkspaceGroup.colors(): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (this) {
        WorkspaceGroup.FILES, WorkspaceGroup.ACCOUNTING -> scheme.primaryContainer to scheme.onPrimaryContainer
        WorkspaceGroup.MEDIA, WorkspaceGroup.AUTOMATION -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        WorkspaceGroup.LANGUAGE, WorkspaceGroup.UTILITIES -> scheme.secondaryContainer to scheme.onSecondaryContainer
    }
}

@Composable
internal fun WorkspaceHeading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun WorkspaceCard(
    title: String,
    detail: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    group: WorkspaceGroup? = null,
    favorite: Boolean? = null,
    onFavorite: (() -> Unit)? = null,
    ar: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val (container, onContainer) = group?.colors() ?: (scheme.surfaceVariant to scheme.onSurfaceVariant)
    ElevatedCard(modifier = modifier, shape = RoundedCornerShape(20.dp), onClick = onClick) {
        Row(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 76.dp)
                .background(Brush.linearGradient(listOf(container.copy(alpha = 0.6f), scheme.surface)))
                .padding(start = 12.dp, end = if (onFavorite == null) 12.dp else 2.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(color = container, shape = RoundedCornerShape(12.dp)) {
                Icon(icon, contentDescription = null, tint = onContainer, modifier = Modifier.padding(9.dp).size(22.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            if (onFavorite != null) {
                IconButton(onClick = onFavorite) {
                    Icon(
                        if (favorite == true) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = when {
                            ar && favorite == true -> "إزالة من المفضلة: $title"
                            ar -> "إضافة إلى المفضلة: $title"
                            favorite == true -> "Remove from favorites: $title"
                            else -> "Add to favorites: $title"
                        },
                        tint = if (favorite == true) scheme.primary else scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryRow(
    groups: List<WorkspaceGroup>,
    ar: Boolean,
    onGroup: (WorkspaceGroup) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        groups.forEach { group ->
            WorkspaceCard(group.title(ar), group.detail(ar), group.icon(), Modifier.weight(1f), group = group) { onGroup(group) }
        }
        if (groups.size == 1) Spacer(Modifier.weight(1f))
    }
}

@Composable
internal fun WorkspaceTools(
    padding: PaddingValues,
    ar: Boolean,
    current: WorkspaceGroup?,
    tools: List<ShortcutTool>,
    favorites: Set<ToolId>,
    onGroup: (WorkspaceGroup) -> Unit,
    onBack: () -> Unit,
    onOpen: (ToolId) -> Unit,
    onFavorite: (ToolId) -> Unit,
    onSearch: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        val columns = if (maxWidth >= 630.dp && LocalConfiguration.current.fontScale <= 1.3f) 2 else 1
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (current != null) IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, if (ar) "رجوع إلى الأقسام" else "Back to categories")
                    }
                    Column(Modifier.weight(1f)) {
                        WorkspaceHeading(
                            current?.title(ar) ?: if (ar) "دليل الأدوات" else "Tool directory",
                            current?.detail(ar) ?: if (ar) "اختر ما تريد إنجازه" else "Find a tool by what it does",
                        )
                    }
                    IconButton(onClick = onSearch) { Icon(Icons.Default.Search, if (ar) "بحث في التطبيق" else "Search app") }
                }
            }
            if (current == null) {
                if (columns == 1) items(WorkspaceGroup.entries, key = { it.name }) { group ->
                    WorkspaceCard(group.title(ar), group.detail(ar), group.icon(), Modifier.fillMaxWidth(), group = group) { onGroup(group) }
                } else items(WorkspaceGroup.entries.chunked(2)) { CategoryRow(it, ar, onGroup) }
            } else {
                val sectionTools = tools.filter { WorkspaceCatalog.group(it.id) == current }
                items(sectionTools.chunked(columns)) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { tool ->
                            ToolWorkspaceCard(tool, ar, favorites, Modifier.weight(1f), onOpen, onFavorite)
                        }
                        if (row.size < columns) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolWorkspaceCard(
    tool: ShortcutTool, ar: Boolean, favorites: Set<ToolId>, modifier: Modifier,
    onOpen: (ToolId) -> Unit, onFavorite: (ToolId) -> Unit,
) {
    val group = WorkspaceCatalog.group(tool.id)
    WorkspaceCard(
        if (ar) tool.titleAr else tool.titleEn,
        WorkspaceCatalog.detail(tool.id, ar), group.icon(), modifier.testTag("workspace_tool_${tool.id.name}"),
        group = group, favorite = tool.id in favorites, onFavorite = { onFavorite(tool.id) }, ar = ar,
    ) { onOpen(tool.id) }
}

@Composable
internal fun WorkspaceHome(
    padding: PaddingValues, ar: Boolean, query: String, onQuery: (String) -> Unit, searchRequest: Int, onSearchRequested: () -> Unit,
    matches: List<CommandItem>, onMatch: (CommandItem) -> Unit,
    favorites: Set<ToolId>, shelf: WorkspaceCatalog.HomeShelf,
    latestTitle: String?, latestDetail: String, onHistory: () -> Unit,
    onGroup: (WorkspaceGroup) -> Unit, onOpen: (ToolId) -> Unit, onFavorite: (ToolId) -> Unit,
    onCreate: () -> Unit, onBrowse: () -> Unit, onExitSearch: (() -> Unit)? = null,
) {
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(searchRequest) {
        if (searchRequest > 0) {
            listState.scrollToItem(1)
            withFrameNanos { }
            focusRequester.requestFocus()
            onSearchRequested()
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        val paired = maxWidth >= 570.dp && LocalConfiguration.current.fontScale <= 1.3f
        LazyColumn(state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                WorkspaceHeading("Shortcut", if (ar) "أدواتك ومهامك اليومية في مكان واحد" else "Tools and routines for your day")
            }
            item {
                val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
                val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onExitSearch != null) {
                        IconButton(
                            onClick = {
                                focusManager.clearFocus()
                                keyboard?.hide()
                                onExitSearch()
                            },
                            modifier = Modifier.testTag("workspace_search_back"),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, if (ar) "رجوع إلى الأدوات" else "Back to tools")
                        }
                    }
                    OutlinedTextField(
                        value = query, onValueChange = onQuery, singleLine = true,
                        modifier = Modifier.weight(1f).focusRequester(focusRequester).testTag("workspace_search"),
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        label = { Text(if (ar) "ابحث في Shortcut" else "Search Shortcut") },
                        placeholder = { Text(if (ar) "مثال: دمج PDF" else "Example: merge PDF") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = {
                            focusManager.clearFocus()
                            keyboard?.hide()
                        }),
                        trailingIcon = if (query.isBlank()) null else {
                            { TextButton(onClick = { onQuery("") }) { Text(if (ar) "مسح" else "Clear") } }
                        },
                    )
                }
            }
            if (query.isNotBlank()) {
                if (matches.isEmpty()) item {
                    WorkspaceHeading(if (ar) "لا توجد نتائج" else "No results", if (ar) "جرّب كلمة أخرى أو اسم الأداة بالإنجليزية." else "Try another keyword or the Arabic title.")
                }
                items(matches, key = { it.id }) { result ->
                    val (icon, label) = when (result.kind) {
                        CommandKind.TOOL -> Icons.Default.Build to if (ar) "أداة" else "Tool"
                        CommandKind.ROUTINE -> Icons.Default.AutoAwesome to if (ar) "أتمتة محفوظة" else "Saved automation"
                        CommandKind.TEMPLATE -> Icons.Default.CollectionsBookmark to if (ar) "قالب" else "Template"
                        CommandKind.SCHEDULED -> Icons.Default.Schedule to if (ar) "مهمة مجدولة" else "Scheduled task"
                    }
                    WorkspaceCard(result.label, label, icon, Modifier.fillMaxWidth()) { onMatch(result) }
                }
            } else if (onExitSearch != null) {
                item {
                    WorkspaceHeading(
                        if (ar) "ما الذي تريد إنجازه؟" else "What would you like to do?",
                        if (ar) "ابحث بكلمة مثل «إكسل» أو «تصوير شاشة»، بالعربية أو الإنجليزية."
                        else "Search for a task like “merge PDF” or “screen recording,” in English or Arabic.",
                    )
                }
            } else {
                item {
                    Button(onClick = onCreate, modifier = Modifier.fillMaxWidth().testTag("workspace_create")) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text(if (ar) "إنشاء أتمتة" else "Create automation", Modifier.padding(start = 6.dp))
                    }
                }
                item {
                    TextButton(onClick = onBrowse, modifier = Modifier.testTag("workspace_browse_tools")) {
                        Text(if (ar) "تصفّح كل الأدوات" else "Browse all tools")
                    }
                }
                if (shelf.suggested.isNotEmpty()) {
                    item {
                        WorkspaceHeading(
                            if (ar) "ابدأ بمهمة" else "Start with a task",
                            if (ar) "اختر أداة وافتحها مباشرة." else "Open a tool and get started.",
                        )
                    }
                    items(shelf.suggested, key = { "suggested:${it.id.name}" }) { tool ->
                        ToolWorkspaceCard(tool, ar, favorites, Modifier.fillMaxWidth(), onOpen, onFavorite)
                    }
                }
                if (shelf.favorites.isNotEmpty()) {
                    item { WorkspaceHeading(if (ar) "المفضلة" else "Favorites", if (ar) "الأدوات التي حفظتها" else "Your starred tools") }
                    items(shelf.favorites, key = { "favorite:${it.id.name}" }) { tool ->
                        ToolWorkspaceCard(tool, ar, favorites, Modifier.fillMaxWidth(), onOpen, onFavorite)
                    }
                }
                if (shelf.recents.isNotEmpty()) {
                    item { WorkspaceHeading(if (ar) "المستخدمة مؤخرًا" else "Recently used", if (ar) "أعد فتح أداة استخدمتها" else "Reopen a tool you used") }
                    items(shelf.recents, key = { "recent:${it.id.name}" }) { tool ->
                        ToolWorkspaceCard(tool, ar, favorites, Modifier.fillMaxWidth(), onOpen, onFavorite)
                    }
                }
                item {
                    WorkspaceHeading(
                        if (ar) "الأقسام" else "Categories",
                        if (ar) "اضغط النجمة بجانب أي أداة لتظهر في المفضلة."
                        else "Star a tool to keep it in Favorites.",
                    )
                }
                if (paired) items(WorkspaceGroup.entries.chunked(2)) { CategoryRow(it, ar, onGroup) }
                else items(WorkspaceGroup.entries, key = { it.name }) { group ->
                    WorkspaceCard(group.title(ar), group.detail(ar), group.icon(), Modifier.fillMaxWidth(), group = group) { onGroup(group) }
                }
                item {
                    WorkspaceCard(
                        latestTitle ?: if (ar) "لا توجد عمليات بعد" else "No runs yet", latestDetail,
                        Icons.Default.History, Modifier.fillMaxWidth(), onClick = onHistory,
                    )
                }
            }
        }
    }
}

@Composable
internal fun WorkspaceAutomation(
    padding: PaddingValues, ar: Boolean, active: Int, paused: Int, scheduled: Int,
    onCreate: () -> Unit, onMy: () -> Unit, onTemplates: () -> Unit,
    onScheduled: () -> Unit, onHistory: () -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { WorkspaceHeading(if (ar) "الأتمتة" else "Automation", if (ar) "أنشئ المهام وتابع حالتها من مكان واحد." else "Build routines and follow their status in one place.") }
        item { Button(onClick = onCreate, modifier = Modifier.fillMaxWidth().testTag("automation_create")) {
            Icon(Icons.Default.Add, contentDescription = null)
            Text(if (ar) "إنشاء أتمتة" else "Create automation", Modifier.padding(start = 6.dp))
        } }
        item { WorkspaceCard(if (ar) "أتمتاتي" else "My automations",
            if (ar) "نشطة: $active • متوقفة: $paused" else "$active active • $paused paused",
            Icons.Default.AutoAwesome, Modifier.fillMaxWidth().testTag("automation_my"), group = WorkspaceGroup.AUTOMATION, onClick = onMy) }
        item { WorkspaceCard(if (ar) "القوالب الجاهزة" else "Templates",
            if (ar) "ابدأ بقالب وعدّله حسب حاجتك" else "Start with a ready-made, editable routine",
            Icons.Default.CollectionsBookmark, Modifier.fillMaxWidth().testTag("automation_templates"), group = WorkspaceGroup.FILES, onClick = onTemplates) }
        item { WorkspaceCard(if (ar) "المهام المجدولة" else "Scheduled tasks",
            if (ar) "$scheduled من مواعيد التطبيقات والرسائل" else "$scheduled scheduled apps and messages",
            Icons.Default.Schedule, Modifier.fillMaxWidth().testTag("automation_scheduled"), group = WorkspaceGroup.MEDIA, onClick = onScheduled) }
        item { WorkspaceCard(if (ar) "سجل التنفيذ" else "Execution history",
            if (ar) "راجع ما نجح وما يحتاج إلى متابعة" else "See completed and failed runs",
            Icons.Default.History, Modifier.fillMaxWidth().testTag("automation_history"), group = WorkspaceGroup.LANGUAGE, onClick = onHistory) }
    }
}

@Composable
internal fun WorkspaceCreate(
    padding: PaddingValues, ar: Boolean, onBack: () -> Unit, onAdvanced: () -> Unit,
    onApp: () -> Unit, onMessage: (com.explapp.shortcut.domain.MessagePlatform) -> Unit, onScreenshot: () -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, if (ar) "رجوع" else "Back") }
                WorkspaceHeading(if (ar) "إنشاء أتمتة" else "Create automation", if (ar) "ابدأ بمهمة واحدة، أو اجمع عدة خطوات في أتمتة واحدة." else "Start with one task, or combine actions in a multi-step automation.")
            }
        }
        item { WorkspaceCard(if (ar) "أتمتة متعددة الخطوات" else "Multi-step automation",
            if (ar) "حدّد المشغّل والشروط والإجراءات" else "Choose a trigger, conditions and actions",
            Icons.Default.AutoAwesome, Modifier.fillMaxWidth(), group = WorkspaceGroup.AUTOMATION, onClick = onAdvanced) }
        item { WorkspaceCard(if (ar) "فتح تطبيق بموعد" else "Open a scheduled app",
            if (ar) "اختر التطبيق والوقت والتكرار" else "Pick an app, a time and repeat options",
            Icons.Default.Schedule, Modifier.fillMaxWidth(), group = WorkspaceGroup.UTILITIES, onClick = onApp) }
        item { WorkspaceCard(if (ar) "تحضير رسالة واتساب" else "Prepare a WhatsApp message",
            if (ar) "جهّز الرسالة في وقت محدد ثم أكد إرسالها" else "Prepare a message on schedule, then confirm sending",
            Icons.Default.Description, Modifier.fillMaxWidth(), group = WorkspaceGroup.LANGUAGE) {
            onMessage(com.explapp.shortcut.domain.MessagePlatform.WHATSAPP)
        } }
        item { WorkspaceCard(if (ar) "تحضير رسالة تيليجرام" else "Prepare a Telegram message",
            if (ar) "جهّز الرسالة في وقت محدد ثم أكد إرسالها" else "Prepare a message on schedule, then confirm sending",
            Icons.Default.Description, Modifier.fillMaxWidth(), group = WorkspaceGroup.FILES) {
            onMessage(com.explapp.shortcut.domain.MessagePlatform.TELEGRAM)
        } }
        item { WorkspaceCard(if (ar) "فتح تطبيق والتقاط الشاشة" else "Open an app and take a screenshot",
            if (ar) "اختر التطبيق. قد يطلب أندرويد موافقتك على الالتقاط." else "Choose the app. Android may ask you to approve screen capture.",
            Icons.Default.Image, Modifier.fillMaxWidth(), group = WorkspaceGroup.MEDIA, onClick = onScreenshot) }
    }
}
