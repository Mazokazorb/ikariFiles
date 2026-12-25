package com.mazokazorb.ikarifiles.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mazokazorb.ikarifiles.model.SortBy
import com.mazokazorb.ikarifiles.ui.theme.tvFocusHighlight

enum class SortOption(
    val sortBy: SortBy,
    val ascending: Boolean,
    val labelPt: String,
    val labelEn: String
) {
    NAME_ASC(SortBy.NAME, true, "Nome do arquivo (A a Z)", "File name (A to Z)"),
    NAME_DESC(SortBy.NAME, false, "Nome do arquivo (Z a A)", "File name (Z to A)"),
    DATE_DESC(SortBy.DATE, false, "Modificado (mais recente primeiro)", "Modified (newest first)"),
    DATE_ASC(SortBy.DATE, true, "Modificado (mais antigo primeiro)", "Modified (oldest first)"),
    TYPE_ASC(SortBy.TYPE, true, "Tipo (A a Z)", "Type (A to Z)"),
    TYPE_DESC(SortBy.TYPE, false, "Tipo (Z a A)", "Type (Z to A)"),
    SIZE_DESC(SortBy.SIZE, false, "Tamanho (maior primeiro)", "Size (largest first)"),
    SIZE_ASC(SortBy.SIZE, true, "Tamanho (menor primeiro)", "Size (smallest first)");

    fun label(isPt: Boolean): String = if (isPt) labelPt else labelEn

    companion object {
        fun from(sortBy: SortBy, ascending: Boolean): SortOption {
            return entries.firstOrNull { it.sortBy == sortBy && it.ascending == ascending } ?: NAME_ASC
        }
    }
}

@Composable
fun SortByModalDialog(
    current: SortOption,
    isPt: Boolean,
    onSelect: (SortOption) -> Unit,
    onDismiss: () -> Unit
) {
    val activeColor = IkariTeal
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(vertical = 18.dp)) {
                Text(
                    text = if (isPt) "ORDENAR POR" else "SORT BY",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
                )
                Spacer(Modifier.height(4.dp))
                SortOption.entries.forEach { option ->
                    val selected = option == current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusHighlight(RoundedCornerShape(8.dp))
                            .clickable {
                                onSelect(option)
                                onDismiss()
                            }
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = option.label(isPt),
                            fontSize = 15.sp,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                            color = if (selected) activeColor else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = activeColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
