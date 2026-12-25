package com.mazokazorb.ikarifiles.ui.screens

import com.mazokazorb.ikarifiles.model.FtpRemoteEntry
import com.mazokazorb.ikarifiles.model.SortBy

/**
 * Pure filtering, sorting, and remote-path rules extracted from FtpClientScreen.
 */
internal object FtpClientRules {

    fun filterAndSort(
        entries: List<FtpRemoteEntry>,
        showHidden: Boolean,
        searchQuery: String,
        sortOption: SortOption
    ): List<FtpRemoteEntry> {
        var list = entries
        if (!showHidden) list = list.filter { !it.name.startsWith(".") }
        if (searchQuery.isNotBlank()) {
            val q = searchQuery.trim().lowercase()
            list = list.filter { it.name.lowercase().contains(q) }
        }
        val comparator: Comparator<FtpRemoteEntry> = when (sortOption.sortBy) {
            SortBy.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortBy.SIZE -> compareBy { it.sizeBytes }
            SortBy.DATE -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.rawDate }
            SortBy.TYPE -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name.substringAfterLast('.', "") }
        }
        val finalCmp = if (sortOption.ascending) comparator else comparator.reversed()
        return list.sortedWith(compareBy<FtpRemoteEntry> { !it.isDirectory }.then(finalCmp))
    }
}
