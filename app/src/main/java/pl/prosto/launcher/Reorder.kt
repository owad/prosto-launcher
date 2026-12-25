package pl.prosto.launcher

/** Czysta logika przeciągania (bez Androida — testowana w testach jednostkowych). */
object Reorder {
    /**
     * Docelowe miejsce przeciąganego wiersza: tyle pozostałych wierszy, ile ma środek
     * powyżej środka przeciąganego. [tops] i [heights] to położenia sprzed przeciągania.
     */
    fun targetIndex(tops: IntArray, heights: IntArray, from: Int, draggedCenter: Float): Int {
        var above = 0
        for (i in tops.indices) {
            if (i != from && tops[i] + heights[i] / 2f < draggedCenter) above++
        }
        return above
    }

    /** Przesunięcie [from] → [to] (indeksy w liście wynikowej). Poza zakresem: lista bez zmian. */
    fun <T> move(list: List<T>, from: Int, to: Int): List<T> {
        if (from !in list.indices || to !in list.indices || from == to) return list
        val result = list.toMutableList()
        result.add(to, result.removeAt(from))
        return result
    }

    /**
     * Nowa kolejność kluczy ekranu głównego po przeciągnięciu wśród wierszy widocznych ([shown]).
     * Klucze z [all], których nie widać (np. aplikacja chwilowo niedostępna), zostają na końcu.
     */
    fun reorderHome(all: List<String>, shown: List<String>, from: Int, to: Int): List<String> {
        val moved = move(shown, from, to)
        val shownSet = shown.toSet()
        return moved + all.filter { it !in shownSet }
    }
}
