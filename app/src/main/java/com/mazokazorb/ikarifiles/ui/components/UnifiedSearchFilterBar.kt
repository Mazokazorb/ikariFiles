package com.mazokazorb.ikarifiles.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.model.FileCategory
import com.mazokazorb.ikarifiles.model.classifyExtension
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight

enum class SearchTypeFilter(val labelPt: String, val labelEn: String) {
    ALL("Todos", "All"),
    VIDEO("Vídeo", "Video"),
    AUDIO("Áudio", "Audio"),
    IMAGE("Imagem", "Image"),
    DOCS("Docs", "Docs"),
    APK("APK", "APK"),
    ARCHIVE("ZIP/RAR", "Archive")
}

enum class SearchSizeFilter(val minBytes: Long, val labelPt: String, val labelEn: String) {
    ANY(0L, "Qualquer", "Any"),
    MB10(10L * 1024L * 1024L, ">10 MB", ">10 MB"),
    MB100(100L * 1024L * 1024L, ">100 MB", ">100 MB"),
    GB1(1024L * 1024L * 1024L, ">1 GB", ">1 GB")
}

enum class SearchDateFilter(val maxAgeMs: Long, val labelPt: String, val labelEn: String) {
    ANY(0L, "Qualquer data", "Any date"),
    TODAY(24L * 60L * 60L * 1000L, "Hoje", "Today"),
    WEEK(7L * 24L * 60L * 60L * 1000L, "7 dias", "7 days"),
    MONTH(30L * 24L * 60L * 60L * 1000L, "30 dias", "30 days")
}

data class UnifiedFilterState(
    val query: String = "",
    val type: SearchTypeFilter = SearchTypeFilter.ALL,
    val minSize: SearchSizeFilter = SearchSizeFilter.ANY,
    val maxAge: SearchDateFilter = SearchDateFilter.ANY
) {
    fun matches(
        name: String,
        isDirectory: Boolean,
        sizeBytes: Long,
        lastModifiedMs: Long = 0L,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (query.isNotBlank() && !name.contains(query, ignoreCase = true)) return false
        if (type != SearchTypeFilter.ALL) {
            if (isDirectory) return false
            val cat = classifyExtension(name.substringAfterLast('.', ""))
            val ok = when (type) {
                SearchTypeFilter.VIDEO -> cat == FileCategory.VIDEO
                SearchTypeFilter.AUDIO -> cat == FileCategory.AUDIO
                SearchTypeFilter.IMAGE -> cat == FileCategory.IMAGE
                SearchTypeFilter.DOCS -> cat == FileCategory.PDF || cat == FileCategory.DOCUMENT || cat == FileCategory.TEXT
                SearchTypeFilter.APK -> cat == FileCategory.APK
                SearchTypeFilter.ARCHIVE -> cat == FileCategory.ARCHIVE
                SearchTypeFilter.ALL -> true
            }
            if (!ok) return false
        }
        if (minSize.minBytes > 0L && (isDirectory || sizeBytes < minSize.minBytes)) return false
        if (maxAge.maxAgeMs > 0L && lastModifiedMs > 0L && (nowMs - lastModifiedMs) > maxAge.maxAgeMs) return false
        return true
    }
}

/**
 * Shared search & quick-filter bar used identically in both ExplorerScreen and FtpClientScreen.
 */
@Composable
fun UnifiedSearchFilterBar(
    state: UnifiedFilterState,
    isPt: Boolean,
    recentQueries: List<String> = emptyList(),
    showDateFilters: Boolean = true,
    onSubmit: (String) -> Unit = {},
    onChange: (UnifiedFilterState) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        OutlinedTextField(
            value = state.query,
            onValueChange = { onChange(state.copy(query = it)) },
            singleLine = true,
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                IconButton(
                    modifier = Modifier.tvFocusHighlight(CircleShape),
                    onClick = {
                        if (state.query.isNotEmpty()) onChange(state.copy(query = ""))
                        else onClose()
                    }
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = if (isPt) "Limpar/Fechar" else "Clear/Close")
                }
            },
            placeholder = { Text(if (isPt) "Buscar por nome..." else "Search by name...") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmit(state.query) }),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SearchTypeFilter.entries.forEach { tf ->
                FilterChip(
                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)),
                    selected = state.type == tf,
                    onClick = { onChange(state.copy(type = tf)) },
                    label = { Text(if (isPt) tf.labelPt else tf.labelEn, fontSize = 11.sp) }
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SearchSizeFilter.entries.forEach { sf ->
                FilterChip(
                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)),
                    selected = state.minSize == sf,
                    onClick = { onChange(state.copy(minSize = sf)) },
                    label = { Text(if (isPt) sf.labelPt else sf.labelEn, fontSize = 11.sp) }
                )
            }
            if (showDateFilters) SearchDateFilter.entries.filter { it != SearchDateFilter.ANY }.forEach { df ->
                FilterChip(
                    modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)),
                    selected = state.maxAge == df,
                    onClick = {
                        onChange(state.copy(maxAge = if (state.maxAge == df) SearchDateFilter.ANY else df))
                    },
                    label = { Text(if (isPt) df.labelPt else df.labelEn, fontSize = 11.sp) }
                )
            }
        }
        if (recentQueries.isNotEmpty() && state.query.isBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                recentQueries.take(6).forEach { q ->
                    AssistChip(
                        modifier = Modifier.tvFocusHighlight(RoundedCornerShape(8.dp)),
                        onClick = { onChange(state.copy(query = q)) },
                        label = { Text(q, fontSize = 11.sp) }
                    )
                }
            }
        }
    }
}
