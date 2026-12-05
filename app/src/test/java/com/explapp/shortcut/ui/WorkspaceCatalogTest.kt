package com.explapp.shortcut.ui

import com.explapp.shortcut.search.CommandItem
import com.explapp.shortcut.search.CommandKind
import com.explapp.shortcut.search.CommandSearch
import com.explapp.shortcut.tools.ToolCatalog
import com.explapp.shortcut.tools.ToolId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceCatalogTest {
    @Test fun everyExistingToolHasExactlyOneVisibleGroup() {
        val tools = ToolCatalog.all()
        assertEquals(6, WorkspaceGroup.entries.size)
        assertEquals(ToolId.entries.toSet(), tools.map { it.id }.toSet())
        assertEquals(tools.size, tools.groupBy { WorkspaceCatalog.group(it.id) }.values.sumOf { it.size })
        assertTrue(WorkspaceGroup.entries.all { group -> tools.any { WorkspaceCatalog.group(it.id) == group } })
    }

    @Test fun searchMatchesBilingualSynonymsAndKeepsSavedItems() {
        val tools = ToolCatalog.all().map { WorkspaceCatalog.command(it, false) }
        val routine = CommandItem("routine:1", "إرسال التقرير", kind = CommandKind.ROUTINE)
        val template = CommandItem("template:8", "تذكير الدوام", listOf("shift reminder"), CommandKind.TEMPLATE)
        val items = tools + routine + template
        assertEquals(WorkspaceCatalog.command(ToolCatalog.all().single { it.id == ToolId.TABLE_PHOTO_EXCEL }, false),
            CommandSearch.filter(items, "صورة إلى إكسل").first())
        assertEquals(routine, CommandSearch.filter(items, "ارسال التقرير").single())
        assertEquals(template, CommandSearch.filter(items, "Shift reminder").single())
    }
    @Test fun realTemplatesAreSearchableInBothLanguages() {
        val ar = WorkspaceCatalog.templatePresets(true) + WorkspaceCatalog.starterTemplates(true)
        val en = WorkspaceCatalog.templatePresets(false) + WorkspaceCatalog.starterTemplates(false)
        assertTrue(TemplateToolPresets.entries.isNotEmpty())
        assertEquals(TemplateToolPresets.entries.map { "preset:${it.id}" }, ar.filter { it.id.startsWith("preset:") }.map { it.id })
        assertEquals(ar.map { it.id }, en.map { it.id })
        assertEquals("starter:whatsapp", CommandSearch.filter(ar, "جدولة واتساب").first().id)
        assertEquals("starter:telegram", CommandSearch.filter(en, "Schedule Telegram").first().id)
    }

    @Test fun firstUseShelfHasThreeRealToolsAndSavedToolsReplaceSuggestions() {
        val tools = ToolCatalog.all()
        val firstUse = WorkspaceCatalog.homeShelf(tools, emptySet(), emptyList())
        assertEquals(
            listOf(ToolId.DOCUMENT_SCANNER, ToolId.PDF_MERGE, ToolId.OFFLINE_TRANSLATE),
            firstUse.suggested.map { it.id },
        )
        assertTrue(firstUse.favorites.isEmpty())
        assertTrue(firstUse.recents.isEmpty())

        val returning = WorkspaceCatalog.homeShelf(
            tools,
            setOf(ToolId.PDF_MERGE),
            listOf(ToolId.PDF_MERGE, ToolId.IMAGE_CROP, ToolId.IMAGE_CROP, ToolId.QR_CREATE),
        )
        assertEquals(listOf(ToolId.PDF_MERGE), returning.favorites.map { it.id })
        assertEquals(listOf(ToolId.IMAGE_CROP, ToolId.QR_CREATE), returning.recents.map { it.id })
        assertTrue(returning.suggested.isEmpty())
    }

    @Test fun everyToolHasSpecificBilingualInstructionsAndTaskSearchFindsThem() {
        val tools = ToolCatalog.all()
        assertTrue(tools.all { tool ->
            val group = WorkspaceCatalog.group(tool.id)
            WorkspaceCatalog.detail(tool.id, true).let { it.isNotBlank() && it != group.detailsAr } &&
                WorkspaceCatalog.detail(tool.id, false).let { it.isNotBlank() && it != group.detailsEn }
        })
        val searchable = tools.map { WorkspaceCatalog.command(it, false) }
        assertEquals("tool:UNZIP_FILES", CommandSearch.filter(searchable, "extract archive").first().id)
        assertEquals("tool:IMAGE_CROP", CommandSearch.filter(searchable, "الاحتفاظ به من الصورة").first().id)
        assertTrue(WorkspaceCatalog.detail(ToolId.PDF_COMPRESS, true).contains("دون تعديل الملف الأصلي"))
    }

}
