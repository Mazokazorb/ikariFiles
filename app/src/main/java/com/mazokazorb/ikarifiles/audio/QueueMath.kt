package com.mazokazorb.ikarifiles.audio

object QueueMath {
    fun indexAfterMove(currentIndex: Int, fromIndex: Int, toIndex: Int): Int = when {
        currentIndex == fromIndex -> toIndex
        fromIndex < currentIndex && toIndex >= currentIndex -> currentIndex - 1
        fromIndex > currentIndex && toIndex <= currentIndex -> currentIndex + 1
        else -> currentIndex
    }

    fun indexAfterRemove(currentIndex: Int, removedIndex: Int, newSize: Int): Int {
        if (newSize <= 0) return 0
        return when {
            removedIndex < currentIndex -> (currentIndex - 1).coerceIn(0, newSize - 1)
            removedIndex == currentIndex -> currentIndex.coerceIn(0, newSize - 1)
            else -> currentIndex.coerceIn(0, newSize - 1)
        }
    }
}
