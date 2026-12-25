package com.mazokazorb.ikarifiles.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mazokazorb.ikarifiles.model.FileCategory
import com.mazokazorb.ikarifiles.ui.theme.IkariMint
import com.mazokazorb.ikarifiles.util.FormatUtils

private data class StorageSegment(val labelPt: String, val labelEn: String, val color: Color, val bytes: Long)

@Composable
fun StorageBreakdownBar(
    byCategory: Map<FileCategory, Long>,
    totalCapacityBytes: Long,
    isPt: Boolean
) {
    val videoBytes = byCategory[FileCategory.VIDEO] ?: 0L
    val audioBytes = byCategory[FileCategory.AUDIO] ?: 0L
    val imageBytes = byCategory[FileCategory.IMAGE] ?: 0L
    val docsBytes = (byCategory[FileCategory.PDF] ?: 0L) +
        (byCategory[FileCategory.DOCUMENT] ?: 0L) +
        (byCategory[FileCategory.TEXT] ?: 0L)
    val otherBytes = (byCategory[FileCategory.ARCHIVE] ?: 0L) +
        (byCategory[FileCategory.APK] ?: 0L) +
        (byCategory[FileCategory.OTHER] ?: 0L)

    val segments = listOf(
        StorageSegment("Vídeos", "Videos", IkariTeal, videoBytes),
        StorageSegment("Músicas", "Music", IkariMint, audioBytes),
        StorageSegment("Fotos", "Photos", Color(0xFFFFB74D), imageBytes),
        StorageSegment("Docs", "Docs", Color(0xFF90CAF9), docsBytes),
        StorageSegment("Outros", "Other", Color(0xFFFF8A65), otherBytes)
    ).filter { it.bytes > 0L }

    if (segments.isEmpty() || totalCapacityBytes <= 0L) return

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            segments.forEach { seg ->
                val weight = (seg.bytes.toFloat() / totalCapacityBytes.toFloat()).coerceAtLeast(0.015f)
                Box(
                    modifier = Modifier
                        .weight(weight)
                        .fillMaxHeight()
                        .background(seg.color)
                )
            }
            val usedSum = segments.sumOf { it.bytes }.toFloat()
            val freeWeight = ((totalCapacityBytes - usedSum).coerceAtLeast(0f)) / totalCapacityBytes.toFloat()
            if (freeWeight > 0.01f) {
                Spacer(modifier = Modifier.weight(freeWeight))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            segments.take(4).forEach { seg ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(seg.color))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "${if (isPt) seg.labelPt else seg.labelEn} ${FormatUtils.formatBytes(seg.bytes)}",
                        fontSize = 10.sp,
                        maxLines = 1,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
