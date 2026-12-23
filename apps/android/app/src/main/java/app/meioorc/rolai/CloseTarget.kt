package app.meioorc.rolai

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import kotlin.math.hypot

/**
 * O X que aparece embaixo enquanto a bolha e arrastada: soltar em cima dele
 * desliga o botao flutuante. Nao recebe toque nenhum — quem acompanha o dedo
 * e o arrasto da bolha, que pergunta por [track].
 */
class CloseTarget(private val context: Context) {

    private var holder: FrameLayout? = null
    private lateinit var circle: ImageView
    private lateinit var background: GradientDrawable
    private var windowManager: WindowManager? = null
    private var over = false

    private val density = context.resources.displayMetrics.density
    private fun Int.dp(): Int = (this * density).toInt()

    fun show(wm: WindowManager) {
        if (holder != null) return
        over = false
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL }
        circle = ImageView(context).apply {
            setImageResource(R.drawable.ic_close)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            val pad = 17.dp()
            setPadding(pad, pad, pad, pad)
            background = this@CloseTarget.background
        }
        paint()
        val view = FrameLayout(context).apply {
            addView(circle, FrameLayout.LayoutParams(SIZE_DP.dp(), SIZE_DP.dp(), Gravity.CENTER))
        }
        val params = WindowManager.LayoutParams(
            WINDOW_DP.dp(),
            WINDOW_DP.dp(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = BOTTOM_DP.dp()
        }
        runCatching { wm.addView(view, params) }.onSuccess {
            holder = view
            windowManager = wm
        }.onFailure { android.util.Log.w("rolai", "alvo de fechar nao abriu", it) }
    }

    /** O dedo esta em cima? Coordenadas da tela, as mesmas de `rawX/rawY`. */
    fun track(rawX: Float, rawY: Float): Boolean {
        val view = holder ?: return false
        if (view.width == 0) return false
        val at = IntArray(2)
        view.getLocationOnScreen(at)
        val distance = hypot(rawX - at[0] - view.width / 2f, rawY - at[1] - view.height / 2f)
        val now = distance < REACH_DP.dp()
        if (now != over) {
            over = now
            paint()
            circle.animate().scaleX(if (over) 1.25f else 1f).scaleY(if (over) 1.25f else 1f)
                .setDuration(120).start()
            if (over) circle.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
        return over
    }

    fun hide() {
        val view = holder ?: return
        holder = null
        runCatching { windowManager?.removeView(view) }
    }

    private fun paint() {
        background.setColor(if (over) OverlayPalette.DANGER else OverlayPalette.FAN_BG)
        background.setStroke(2.dp(), if (over) Color.WHITE else OverlayPalette.DANGER)
    }

    private companion object {
        const val SIZE_DP = 56
        const val WINDOW_DP = 84
        const val BOTTOM_DP = 28

        /** Raio que conta como "em cima": maior que o circulo, porque o dedo
         *  tapa o alvo e ninguem mira no centro. */
        const val REACH_DP = 58
    }
}
