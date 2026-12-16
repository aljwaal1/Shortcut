package com.explapp.shortcut.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val INPUT_REVIEW_PAGE_SIZE = 4
private val inputNameDispatcher = Dispatchers.IO.limitedParallelism(4)
private data class ReadName(val providerName: String?)

/** Review selections before processing without pausing the UI to read provider metadata. */
@Composable
internal fun <T : Any> GuidedInputReview(
    items: List<T>,
    arabic: Boolean,
    busy: Boolean,
    readDisplayName: (T) -> String?,
    onRemove: (T) -> Unit,
) {
    if (items.isEmpty()) return
    var visibleCount by rememberSaveable { mutableIntStateOf(INPUT_REVIEW_PAGE_SIZE) }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(top = 12.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                if (arabic) "الملفات المحددة (${items.size})" else "Selected files (${items.size})",
                modifier = Modifier.padding(horizontal = 14.dp).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            items.take(visibleCount).forEachIndexed { index, item ->
                key(item) {
                    val readName by produceState<ReadName?>(null, item) {
                        value = ReadName(withContext(inputNameDispatcher) {
                            try {
                                readDisplayName(item)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                null
                            }
                        })
                    }
                    val fallback = if (arabic) "ملف ${index + 1}" else "File ${index + 1}"
                    val label = GuidedInputReviewPolicy.displayName(readName?.providerName, fallback)
                    val displayLabel = if (readName != null) label else if (arabic) {
                        "جارٍ قراءة اسم الملف ${index + 1}…"
                    } else {
                        "Reading name for file ${index + 1}…"
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            displayLabel,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        IconButton(
                            onClick = { onRemove(item) },
                            enabled = !busy,
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = if (arabic) "إزالة $label" else "Remove $label",
                            )
                        }
                    }
                }
            }
            if (items.size > visibleCount) {
                TextButton(
                    onClick = { visibleCount = minOf(visibleCount + INPUT_REVIEW_PAGE_SIZE, items.size) },
                    modifier = Modifier.padding(horizontal = 6.dp),
                ) {
                    val remaining = items.size - visibleCount
                    Text(if (arabic) "عرض المزيد ($remaining متبقية)" else "Show more ($remaining remaining)")
                }
            }
        }
    }
}
