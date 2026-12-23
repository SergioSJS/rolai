package app.meioorc.rolai

import android.annotation.SuppressLint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView

/** Onde a linha cai: quantas das outras tem o meio acima do meio dela.
 *  Par de `dropIndex` em apps/web/src/useDragReorder.ts. */
fun dropIndex(rows: List<Pair<Int, Int>>, from: Int, offset: Float): Int {
    val (top, height) = rows.getOrNull(from) ?: return from
    val middle = top + height / 2f + offset
    return rows.withIndex().count { (i, r) -> i != from && r.first + r.second / 2f < middle }
}

/**
 * Arrastar uma linha pela alca pra reordenar a lista.
 *
 * Durante o gesto a lista NAO muda: a linha segue o dedo e as outras abrem
 * espaco por `translationY`. Reordenar de verdade a cada passo recriaria a
 * linha tocada, e o gesto morreria no meio. A ordem so e gravada ao soltar.
 */
class RowDrag(
    private val list: ViewGroup,
    private val scroll: ScrollView,
    private val from: Int,
    private val onDrop: (Int) -> Unit,
) : View.OnTouchListener {
    private var rows: List<Pair<Int, Int>> = emptyList()
    private var startY = 0f
    private var fingerY = 0f
    private var to = from
    private var active = false

    // Com o dedo na alca nao ha outro jeito de alcancar o resto de uma lista
    // comprida: perto da borda do cartao, ela rola sozinha.
    private val autoScroll = object : Runnable {
        override fun run() {
            if (!active) return
            val at = IntArray(2)
            scroll.getLocationOnScreen(at)
            val edge = 48 * scroll.resources.displayMetrics.density
            val step = (6 * scroll.resources.displayMetrics.density).toInt()
            val before = scroll.scrollY
            if (fingerY < at[1] + edge) scroll.scrollBy(0, -step)
            else if (fingerY > at[1] + scroll.height - edge) scroll.scrollBy(0, step)
            if (scroll.scrollY != before) place()
            scroll.postOnAnimation(this)
        }
    }

    @SuppressLint("ClickableViewAccessibility") // as setas fazem o mesmo sem arrastar
    override fun onTouch(view: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                rows = (0 until list.childCount).map { list.getChildAt(it).let { v -> v.top to v.height } }
                fingerY = event.rawY
                startY = event.rawY + scroll.scrollY
                to = from
                active = true
                view.parent.requestDisallowInterceptTouchEvent(true)
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                list.getChildAt(from)?.translationZ = 12f * view.resources.displayMetrics.density
                scroll.postOnAnimation(autoScroll)
            }
            MotionEvent.ACTION_MOVE -> if (active) {
                fingerY = event.rawY
                place()
            }
            MotionEvent.ACTION_UP -> finish(drop = true)
            MotionEvent.ACTION_CANCEL -> finish(drop = false)
        }
        return true
    }

    private fun place() {
        val offset = fingerY + scroll.scrollY - startY
        to = dropIndex(rows, from, offset)
        val gap = if (rows.size > 1) rows[1].first - rows[0].first - rows[0].second else 0
        val room = (rows[from].second + gap).toFloat()
        for (i in rows.indices) {
            list.getChildAt(i)?.translationY = when {
                i == from -> offset
                i in (from + 1)..to -> -room
                i in to until from -> room
                else -> 0f
            }
        }
    }

    private fun finish(drop: Boolean) {
        if (!active) return
        active = false
        for (i in 0 until list.childCount) {
            list.getChildAt(i).apply { translationY = 0f; translationZ = 0f }
        }
        if (drop && to != from) onDrop(to)
    }
}
