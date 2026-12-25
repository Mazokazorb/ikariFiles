package com.mazokazorb.ikarifiles.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.mazokazorb.ikarifiles.model.FileCategory
import com.mazokazorb.ikarifiles.ui.theme.IkariMint
import com.mazokazorb.ikarifiles.ui.theme.IkariTeal

/**
 * Provides distinct icons and accent colors for files, including dedicated visuals for
 * disc images (`.iso`), split bundles (`.apks`/`.xapk`/`.apkm`), multi-volume parts (`.001`/`.z01`),
 * and specialized archives (`.arj`, `.lz4`, `.mtz`).
 */
fun iconForFile(cat: FileCategory, fileName: String = ""): Pair<ImageVector, Color> {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    when (ext) {
        "iso" -> return Icons.Rounded.Album to Color(0xFF1E88E5)
        "arj", "lz4", "tlz4" -> return Icons.Rounded.Inventory2 to Color(0xFFEF6C00)
        "mtz" -> return Icons.Rounded.Palette to Color(0xFF8E24AA)
        "001", "z01" -> return Icons.Rounded.ViewModule to Color(0xFFD84315)
        "apks", "xapk", "apkm" -> return Icons.Rounded.Layers to Color(0xFF2E7D32)
    }
    return when (cat) {
        FileCategory.FOLDER -> Icons.Rounded.Folder to IkariTeal
        FileCategory.VIDEO -> Icons.Rounded.Movie to IkariTeal
        FileCategory.AUDIO -> Icons.Rounded.AudioFile to IkariMint
        FileCategory.IMAGE -> Icons.Rounded.Image to Color(0xFFD97706)
        FileCategory.TEXT -> Icons.Rounded.Description to Color(0xFF1976D2)
        FileCategory.PDF -> Icons.Rounded.PictureAsPdf to Color(0xFFD32F2F)
        FileCategory.ARCHIVE -> Icons.Rounded.FolderZip to Color(0xFFE64A19)
        FileCategory.APK -> Icons.Rounded.Android to Color(0xFF388E3C)
        FileCategory.DOCUMENT -> Icons.AutoMirrored.Rounded.Article to Color(0xFF7B1FA2)
        FileCategory.OTHER -> Icons.AutoMirrored.Rounded.InsertDriveFile to Color(0xFF607D8B)
    }
}
