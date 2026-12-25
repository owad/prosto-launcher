package pl.prosto.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class ReorderTest {
    // Cztery wiersze po 100 px: środki na 50, 150, 250, 350.
    private val tops = intArrayOf(0, 100, 200, 300)
    private val heights = intArrayOf(100, 100, 100, 100)

    @Test
    fun targetIndexStaysPutWithoutMovement() {
        assertEquals(1, Reorder.targetIndex(tops, heights, from = 1, draggedCenter = 150f))
    }

    @Test
    fun targetIndexMovesDownPastCenters() {
        assertEquals(1, Reorder.targetIndex(tops, heights, from = 0, draggedCenter = 151f))
        assertEquals(2, Reorder.targetIndex(tops, heights, from = 0, draggedCenter = 251f))
        assertEquals(3, Reorder.targetIndex(tops, heights, from = 0, draggedCenter = 999f))
    }

    @Test
    fun targetIndexMovesUp() {
        assertEquals(2, Reorder.targetIndex(tops, heights, from = 3, draggedCenter = 249f))
        assertEquals(0, Reorder.targetIndex(tops, heights, from = 3, draggedCenter = 10f))
    }

    @Test
    fun moveReordersList() {
        assertEquals(listOf("b", "c", "a", "d"), Reorder.move(listOf("a", "b", "c", "d"), 0, 2))
        assertEquals(listOf("d", "a", "b", "c"), Reorder.move(listOf("a", "b", "c", "d"), 3, 0))
    }

    @Test
    fun moveIgnoresOutOfRange() {
        val list = listOf("a", "b")
        assertEquals(list, Reorder.move(list, 0, 5))
        assertEquals(list, Reorder.move(list, -1, 0))
    }

    @Test
    fun reorderHomeKeepsHiddenKeysAtEnd() {
        val all = listOf("a", "gone", "b", "c")
        val shown = listOf("a", "b", "c")
        assertEquals(listOf("b", "c", "a", "gone"), Reorder.reorderHome(all, shown, 0, 2))
    }
}
