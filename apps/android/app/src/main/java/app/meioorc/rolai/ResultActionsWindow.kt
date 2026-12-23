package app.meioorc.rolai

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Botoes que aparecem com o resultado: "de novo", "ajustar", "salvar".
 *
 * Janela PROPRIA, e nao parte do OverlayView, por causa da ordem: enquanto o
 * dado esta na tela o palco (DiceStageWindow) cobre tudo e engole o toque pra
 * dispensar o dado. Botao embaixo dele so responderia no segundo toque. Esta
 * janela e adicionada a cada resultado, entao fica sempre por cima.
 */
class ResultActionsWindow(private val context: Context) {

    data class Button(val label: String, val iconRes: Int, val onClick: () -> Unit)

    private var row: LinearLayout? = null
    private var windowManager: WindowManager? = null

    private val density = context.resources.displayMetrics.density
    private fun Int.dp(): Int = (this * density).toInt()

    fun show(wm: WindowManager, message: String?, buttons: List<Button>) {
        hide()
        val view = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(6.dp(), 6.dp(), 6.dp(), 6.dp())
            background = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(OverlayPalette.FAN_BG)
                setStroke(1.dp(), OverlayPalette.CARD_STROKE)
            }
        }
        if (message != null) {
            view.addView(
                TextView(context).apply {
                    text = message
                    setTextColor(OverlayPalette.TEXT)
                    textSize = 13f
                    maxLines = 2
                    maxWidth = 190.dp()
                    setPadding(12.dp(), 0, 6.dp(), 0)
                },
            )
        }
        for (button in buttons) view.addView(buttonView(button))
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // Mesmo sistema de coordenadas do palco (tela fisica inteira):
            // a placa do resultado reserva o lugar daqui (`foot` na URL).
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (navigationBarDp(context) + MARGIN_DP).dp()
        }
        runCatching { wm.addView(view, params) }.onSuccess {
            row = view
            windowManager = wm
        }.onFailure { android.util.Log.w("rolai", "botoes do resultado nao abriram", it) }
    }

    fun hide() {
        val view = row ?: return
        row = null
        runCatching { windowManager?.removeView(view) }
    }

    private fun buttonView(button: Button): TextView =
        TextView(context).apply {
            text = button.label
            setTextColor(OverlayPalette.TEXT)
            textSize = 13.5f
            maxLines = 1
            gravity = Gravity.CENTER_VERTICAL
            minHeight = HEIGHT_DP.dp()
            setPadding(12.dp(), 0, 14.dp(), 0)
            val icon = context.getDrawable(button.iconRes)?.mutate()
            icon?.setBounds(0, 0, 18.dp(), 18.dp())
            icon?.setTint(OverlayPalette.ACCENT_BRIGHT)
            setCompoundDrawables(icon, null, null, null)
            compoundDrawablePadding = 6.dp()
            val mask = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(Color.WHITE)
            }
            background = RippleDrawable(ColorStateList.valueOf(OverlayPalette.RIPPLE), null, mask)
            setOnClickListener { button.onClick() }
        }

    companion object {
        private const val MARGIN_DP = 14
        private const val HEIGHT_DP = 44

        /** Quanto a placa do resultado sobe pra caber isto embaixo dela: a
         *  janela inteira (botao + borda), menos os 32px que a pagina ja
         *  deixa, mais um respiro. */
        fun footDp(context: Context): Int =
            navigationBarDp(context) + MARGIN_DP + HEIGHT_DP + 12 - 32 + 8

        /** Altura da barra de navegacao: a de tres botoes fica POR CIMA das
         *  janelas de overlay e esconderia tudo. */
        private fun navigationBarDp(context: Context): Int {
            val res = context.resources
            val id = res.getIdentifier("navigation_bar_height", "dimen", "android")
            return if (id == 0) 0 else (res.getDimension(id) / res.displayMetrics.density).toInt()
        }
    }
}
