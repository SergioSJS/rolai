package app.meioorc.rolai

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.meioorc.rolai.OverlayPalette.ACCENT
import app.meioorc.rolai.OverlayPalette.ACCENT_BRIGHT
import app.meioorc.rolai.OverlayPalette.BORDER
import app.meioorc.rolai.OverlayPalette.CARD_STROKE
import app.meioorc.rolai.OverlayPalette.CHIP
import app.meioorc.rolai.OverlayPalette.FAN_BG
import app.meioorc.rolai.OverlayPalette.MUTED
import app.meioorc.rolai.OverlayPalette.RIPPLE
import app.meioorc.rolai.OverlayPalette.TEXT

/**
 * O que a bandeja mostra. Montado fora da view pra ser testavel.
 *
 * @param repeatTitle o que o botao grande rola.
 * @param repeatDetail o resultado que saiu da ultima vez, ou o que explica o
 *   titulo quando ainda nao houve rolagem.
 * @param last a ultima rolagem, pro "ajustar"; null = ainda nao rolou.
 */
data class TrayState(
    val repeatTitle: String,
    val repeatDetail: String,
    val last: LastRoll.Action?,
    val macros: List<Macro>,
    val hiddenMacros: Int,
) {
    companion object {
        /** Tres linhas de duas: o resto fica em "salvas". */
        const val MAX_MACROS = 6

        fun of(
            last: LastRoll.Action?,
            lastResult: String?,
            configured: LastRoll.Action,
            macros: List<Macro>,
            systems: Map<String, SystemInfo>,
        ): TrayState {
            val action = last ?: configured
            val described = when (action) {
                is LastRoll.Action.DeckDraw ->
                    if (action.count == 1) "puxar 1 carta" else "puxar ${action.count} cartas"
                else -> Macros.describe(action, systems) ?: Macros.suggestName(action, systems)
            }
            val name = Macros.find(macros, action)?.name
            // Sistema que esta versao nao tem nao rola: na lista completa ele
            // aparece explicado, aqui so ocuparia lugar.
            val usable = macros.filter { Macros.describe(it.action, systems) != null }
            return TrayState(
                repeatTitle = name ?: described,
                repeatDetail = when {
                    last == null -> "rolagem padrão"
                    lastResult != null -> lastResult
                    name != null -> described
                    else -> "de novo"
                },
                last = last,
                macros = usable.take(MAX_MACROS),
                hiddenMacros = macros.size - usable.take(MAX_MACROS).size,
            )
        }
    }
}

/**
 * A bandeja: um toque na bolha abre um cartao com o que mais se usa — a
 * ultima rolagem, um dado de cada, as salvas — e o caminho pro resto.
 *
 * Alternativa ao leque de mini-bolhas (RolaiSettings.isTrayEnabled). Rolar
 * daqui fecha a bandeja e mostra o resultado, como qualquer atalho.
 */
class QuickTray(private val context: Context) {

    var onRepeat: (() -> Unit)? = null
    var onAdjust: ((LastRoll.Action?) -> Unit)? = null
    var onRollDie: ((notation: String) -> Unit)? = null

    /** Segurar um dado: leva ele pro compositor, pra somar mais. */
    var onComposeDie: ((notation: String) -> Unit)? = null
    var onRunMacro: ((Macro) -> Unit)? = null
    var onEditMacro: ((Macro) -> Unit)? = null
    var onOpenMacros: (() -> Unit)? = null
    var onOpenHistory: (() -> Unit)? = null
    var onOpenRoom: (() -> Unit)? = null
    var onOpenComposer: (() -> Unit)? = null
    var onOpenSettings: (() -> Unit)? = null
    var onCollapse: (() -> Unit)? = null

    private val density = context.resources.displayMetrics.density
    private fun Int.dp(): Int = (this * density).toInt()

    val dragHandle: TextView = TextView(context).apply {
        text = "Rolaí"
        setTextColor(TEXT)
        textSize = 15f
        letterSpacing = 0.02f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(4.dp(), 8.dp(), 0, 8.dp())
    }
    private val repeatTitle = line(15f, TEXT, bold = true)
    private val repeatDetail = line(12f, MUTED)
    private val repeatButton: View
    private val macrosGrid = column()
    private var state: TrayState? = null
    val scroll = MaxHeightScrollView(context)
    val view: LinearLayout

    init {
        repeatButton = row().apply {
            minimumHeight = 56.dp()
            setPadding(12.dp(), 8.dp(), 12.dp(), 8.dp())
            background = rippled(box(12, ACCENT))
            addView(icon(R.drawable.ic_replay, Color.WHITE), LinearLayout.LayoutParams(22.dp(), 22.dp()))
            addView(
                column().apply {
                    addView(repeatTitle)
                    addView(repeatDetail)
                },
                weighted(start = 10),
            )
            setOnClickListener { onRepeat?.invoke() }
        }
        repeatTitle.setTextColor(Color.WHITE)
        repeatDetail.setTextColor(Color.argb(0xE0, 0xFF, 0xFF, 0xFF))

        val body = column().apply {
            addView(
                row().apply {
                    addView(dragHandle, weighted())
                    addView(headerButton(R.drawable.ic_settings, "configurações") { onOpenSettings?.invoke() })
                    addView(headerButton(R.drawable.ic_close, "recolher") { onCollapse?.invoke() })
                },
            )
            addView(
                row().apply {
                    addView(repeatButton, weighted())
                    addView(
                        icon(R.drawable.ic_tune, ACCENT_BRIGHT).apply {
                            setPadding(15.dp(), 15.dp(), 15.dp(), 15.dp())
                            background = rippled(box(12, CHIP, BORDER))
                            contentDescription = "ajustar antes de rolar"
                            setOnClickListener { onAdjust?.invoke(state?.last) }
                        },
                        LinearLayout.LayoutParams(52.dp(), LinearLayout.LayoutParams.MATCH_PARENT)
                            .apply { marginStart = 6.dp() },
                    )
                },
                top(4),
            )
            addView(diceRow(), top(8))
            addView(macrosGrid, top(2))
            addView(navRow(), top(8))
        }
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        scroll.addView(body)
        view = column().apply {
            background = box(20, FAN_BG, CARD_STROKE)
            elevation = 12.dp().toFloat()
            setPadding(12.dp(), 6.dp(), 12.dp(), 8.dp())
            addView(scroll)
        }
    }

    fun render(state: TrayState) {
        this.state = state
        repeatTitle.text = state.repeatTitle
        repeatDetail.text = state.repeatDetail
        repeatButton.contentDescription = "rolar ${state.repeatTitle}, ${state.repeatDetail}"
        macrosGrid.removeAllViews()
        for (pair in state.macros.chunked(2)) {
            macrosGrid.addView(
                row().apply {
                    addView(macroButton(pair[0]), weighted())
                    // Sobrou uma: o vazio ao lado mantem a largura das outras.
                    addView(pair.getOrNull(1)?.let(::macroButton) ?: View(context), weighted(start = 6))
                },
                top(6),
            )
        }
        if (state.hiddenMacros > 0) {
            macrosGrid.addView(
                line(12f, ACCENT_BRIGHT).apply {
                    text = if (state.hiddenMacros == 1) "mais 1 salva" else "mais ${state.hiddenMacros} salvas"
                    gravity = Gravity.CENTER
                    setPadding(0, 10.dp(), 0, 10.dp())
                    background = rippled(box(10, Color.TRANSPARENT))
                    setOnClickListener { onOpenMacros?.invoke() }
                },
                top(2),
            )
        }
    }

    private fun diceRow(): LinearLayout = row().apply {
        for ((i, key) in DICE.withIndex()) {
            val die = TextView(context).apply {
                text = "d$key"
                setTextColor(TEXT)
                textSize = 13f
                maxLines = 1
                setTypeface(Typeface.DEFAULT_BOLD)
                gravity = Gravity.CENTER
                background = rippled(box(10, CHIP, BORDER))
                setPadding(0, 8.dp(), 0, 8.dp())
                setCompoundDrawablesWithIntrinsicBounds(
                    null, DieIconDrawable(key, ACCENT_BRIGHT, density), null, null,
                )
                compoundDrawablePadding = 3.dp()
                contentDescription = "rolar 1 d$key, segure para somar mais"
                setOnClickListener { onRollDie?.invoke("1d$key") }
                setOnLongClickListener { onComposeDie?.invoke("1d$key"); true }
            }
            addView(die, weighted(start = if (i == 0) 0 else 4))
        }
    }

    private fun macroButton(macro: Macro): View = row().apply {
        minimumHeight = 48.dp()
        setPadding(8.dp(), 6.dp(), 8.dp(), 6.dp())
        background = rippled(box(10, CHIP, BORDER))
        if (!macro.look.isEmpty) {
            addView(
                icon(macro.look.iconRes, macro.look.argb),
                LinearLayout.LayoutParams(20.dp(), 20.dp()).apply { marginEnd = 8.dp() },
            )
        }
        addView(line(13.5f, TEXT, bold = true).apply { text = macro.name }, weighted())
        contentDescription = "rolar ${macro.name}"
        setOnClickListener { onRunMacro?.invoke(macro) }
        setOnLongClickListener { onEditMacro?.invoke(macro); true }
    }

    private fun navRow(): LinearLayout = row().apply {
        fun item(iconRes: Int, label: String, onClick: () -> Unit) =
            column().apply {
                gravity = Gravity.CENTER
                setPadding(0, 7.dp(), 0, 7.dp())
                background = rippled(box(10, Color.TRANSPARENT))
                addView(icon(iconRes, ACCENT_BRIGHT), LinearLayout.LayoutParams(20.dp(), 20.dp()))
                addView(line(11f, MUTED).apply { text = label }, wrap())
                contentDescription = label
                setOnClickListener { onClick() }
            }
        addView(item(R.drawable.ic_dice, "montar") { onOpenComposer?.invoke() }, weighted())
        addView(item(R.drawable.ic_bookmark, "salvas") { onOpenMacros?.invoke() }, weighted())
        addView(item(R.drawable.ic_history, "histórico") { onOpenHistory?.invoke() }, weighted())
        addView(item(R.drawable.ic_people, "sala") { onOpenRoom?.invoke() }, weighted())
    }

    // ---------- pecas ----------

    private fun headerButton(iconRes: Int, label: String, onClick: () -> Unit) =
        icon(iconRes, MUTED).apply {
            setPadding(10.dp(), 10.dp(), 10.dp(), 10.dp())
            background = rippled(box(999, Color.TRANSPARENT))
            contentDescription = label
            layoutParams = LinearLayout.LayoutParams(40.dp(), 40.dp())
            setOnClickListener { onClick() }
        }

    private fun icon(iconRes: Int, tint: Int) = ImageView(context).apply {
        setImageResource(iconRes)
        imageTintList = ColorStateList.valueOf(tint)
    }

    private fun line(size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        setTextColor(color)
        textSize = size
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun row() = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    private fun wrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
    )

    private fun weighted(start: Int = 0) =
        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            .apply { marginStart = start.dp() }

    private fun top(margin: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { topMargin = margin.dp() }

    private fun box(radius: Int, color: Int, stroke: Int? = null) = GradientDrawable().apply {
        cornerRadius = radius.dp().toFloat()
        setColor(color)
        if (stroke != null) setStroke(1.dp(), stroke)
    }

    /** Mascara opaca: sem ela, ripple sobre fundo transparente nao aparece. */
    private fun rippled(content: GradientDrawable): RippleDrawable {
        val mask = GradientDrawable().apply {
            cornerRadius = content.cornerRadius
            setColor(Color.WHITE)
        }
        return RippleDrawable(ColorStateList.valueOf(RIPPLE), content, mask)
    }

    private companion object {
        val DICE = listOf("4", "6", "8", "10", "12", "20", "100")
    }
}
