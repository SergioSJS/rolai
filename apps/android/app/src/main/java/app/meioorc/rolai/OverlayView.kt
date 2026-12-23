package app.meioorc.rolai

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import app.meioorc.rolai.OverlayPalette.ACCENT
import app.meioorc.rolai.OverlayPalette.ACCENT_BRIGHT
import app.meioorc.rolai.OverlayPalette.BORDER
import app.meioorc.rolai.OverlayPalette.CARD_STROKE
import app.meioorc.rolai.OverlayPalette.CHIP
import app.meioorc.rolai.OverlayPalette.DANGER
import app.meioorc.rolai.OverlayPalette.FAILURE_TEXT
import app.meioorc.rolai.OverlayPalette.FAN_BG
import app.meioorc.rolai.OverlayPalette.MUTED
import app.meioorc.rolai.OverlayPalette.PANEL
import app.meioorc.rolai.OverlayPalette.PARTIAL_TEXT
import app.meioorc.rolai.OverlayPalette.RIPPLE
import app.meioorc.rolai.OverlayPalette.ROW_SOLID
import app.meioorc.rolai.OverlayPalette.SURFACE
import app.meioorc.rolai.OverlayPalette.TEXT
import kotlin.math.abs

/**
 * View flutuante do overlay (desenhada via WindowManager pelo
 * OverlayService). Tier "texto puro" da escada de qualidade
 * (docs/architecture.md) — NUNCA 3D aqui (o 3D e o palco, DiceStageWindow).
 *
 * Quatro estados:
 *  - COLLAPSED: so a bolha redonda, ancorada na borda, arrastavel;
 *  - FAN: a bolha abre as mini-bolhas — rolar (a ULTima rolagem OU puxada,
 *    o que tiver sido feito por ultimo; ou a configurada se ainda nao rolou
 *    nada), historico, sala e compor (onde mora a secao Baralho tambem);
 *  - TRAY: a bandeja (QuickTray), que substitui o FAN quando ligada nas
 *    configuracoes; tocar fora fecha;
 *  - MACROS: rolagens salvas (specs/13) — um toque rola e fecha; segurar,
 *    ou "organizar", abre pra editar;
 *  - PANEL: o compositor (chips de dado + notacao digitavel + ROLAR),
 *    aberto pelo dado de seis faces do fan;
 *  - HISTORY: cartao compacto com o ultimo resultado em destaque e as
 *    ultimas rolagens da sala — abre SO pela mini-bolha do relogio;
 *  - RESULT: flash compacto com o resultado de uma rolagem pelo atalho —
 *    some sozinho em RESULT_FLASH_MS ou ao toque. Os botoes "de novo,
 *    ajustar, salvar" que o acompanham sao outra janela
 *    (ResultActionsWindow).
 *
 * Segurar a bolha abre as configuracoes; arrastar mostra um X embaixo
 * (CloseTarget), e soltar nele desliga o botao flutuante.
 *
 * O campo de notacao digitavel exige janela focavel — e o FLAG_NOT_FOCUSABLE
 * e o que impede o overlay de roubar o teclado do app em primeiro plano (o
 * leitor de PDF). Por isso o flag so sai enquanto o PANEL esta aberto:
 * quem troca e o OverlayService, via onWindowFocusMode.
 *
 * Visual segue os tokens do apps/web (styles.css): fundo #14181C,
 * borda 1dp branca 10%, accent #1D9E75, texto #E8ECF0, muted #8B95A1.
 */
class OverlayView(context: Context) {

    /**
     * Raiz do overlay.
     *
     * O padding e o espaco onde a SOMBRA do elevation desenha: sem ele a
     * janela (WRAP_CONTENT) termina na borda da bolha e a sombra sai cortada
     * reto. Mas ele tambem empurra a bolha pra dentro — e essa era a folga
     * que deixava o botao longe da borda.
     *
     * Solucao: padding pequeno aqui + x negativo na janela
     * (OverlayService.EDGE_INSET_DP) compensando quase todo ele. Sobra uma
     * bordinha fina, e a sombra continua inteira.
     *
     * clipChildren/clipToPadding = false: sem isso o padding nao adianta,
     * o desenho e recortado nos limites mesmo assim.
     */
    val root: FrameLayout = FrameLayout(context).apply {
        clipChildren = false
        clipToPadding = false
        val folga = (SHADOW_PAD_DP * context.resources.displayMetrics.density).toInt()
        setPadding(folga, folga, folga, folga)
    }

    /** ROLAR do painel com o campo vazio: rolagem rapida das configuracoes. */
    var onRollClicked: (() -> Unit)? = null

    /** ROLAR com notacao montada nos chips ou digitada no campo. */
    var onRollNotation: ((String) -> Unit)? = null

    /**
     * Composicao adotada como rolagem do botao.
     *
     * Montar o pool e minimizar SEM rolar nao mudava nada: o botao recolhido
     * dispara a notacao das configuracoes, e a composicao vivia so no campo
     * do painel. Quem compoe espera que aquilo passe a ser "a rolagem" —
     * entao ao recolher, o que estiver escrito vira a rolagem rapida.
     */
    var onComposedNotation: ((String) -> Unit)? = null

    /** Desligar o botao flutuante sem passar pela tela de configuracoes. */
    var onCloseOverlay: (() -> Unit)? = null

    /** Bolha solta em cima do X: desliga tambem, avisando como religar. */
    var onDroppedOnClose: (() -> Unit)? = null

    /** O resultado de uma rolagem saiu da tela (tempo, toque, outro cartao). */
    var onResultGone: (() -> Unit)? = null
    val isShowingResult: Boolean get() = mode == Mode.RESULT

    /** Acoes de sala do painel do overlay (espelham a tela de config). */
    var onJoinRoom: (() -> Unit)? = null
    var onCreateRoom: (() -> Unit)? = null
    var onLeaveRoom: (() -> Unit)? = null

    /**
     * Copiar o link da sala atual — toque unico, igual "Sair": nao precisa
     * de teclado, entao nao precisa abrir a tela de config (ao contrario de
     * Entrar/Criar, que digitam codigo).
     */
    var onCopyRoomLink: (() -> Unit)? = null

    /** Ultimo roster recebido — exibido no painel de sala. */
    private var roster: List<String> = emptyList()

    /** Mini-bolha de rolagem do fan: ultima rolagem, ou a configurada — vale
     *  pra dado OU carta, o que tiver sido feito por ultimo (ver
     *  OverlayService.lastRollAction). */
    var onQuickRoll: (() -> Unit)? = null

    /** Botao "puxar" da secao Baralho do painel (specs/08-baralho.md).
     *  Recebe a quantidade escolhida no stepper. */
    var onDrawCard: ((count: Int) -> Unit)? = null

    /** Botao "reembaralhar" da secao Baralho. */
    var onReshuffleDeck: (() -> Unit)? = null

    /**
     * Rolagem de sistema com os inputs preenchidos no painel (JSON pronto
     * pro motor). Existe pra CD e bonus deixarem de morar so na tela de
     * configuracoes: perguntar aqui e o que evita sair do jogo pra mudar
     * uma CD.
     */
    var onRollWithInputs: ((String) -> Unit)? = null

    /**
     * Sistema "overlay" (roll_under): a notacao e o que o compositor de
     * chips montou, e os inputs (ex. "valor testado") vao junto — o
     * profile so avalia outcome_rules sobre o resultado, nao tem dado
     * proprio (ver rollOverlay em rules-engine/profile.ts).
     */
    var onRollOverlay: ((notation: String, inputsJson: String) -> Unit)? = null

    /**
     * Botao "montar" do fan: abre o compositor COM os campos
     * do sistema ativo, se houver — quem resolve qual sistema esta ativo e
     * o OverlayService (esta view nao sabe de systems.json).
     */
    var onOpenComposer: (() -> Unit)? = null
    var onOpenApp: (() -> Unit)? = null
    var onOpenSettings: (() -> Unit)? = null

    /** Aba de modo tocada dentro da caixa (ex.: Infaernum "Ideias") — troca
     *  o sistema ativo sem sair pras configuracoes. Espelha as
     *  `family-tabs` do RollPanel da web. */
    var onSelectFamilyMember: ((String) -> Unit)? = null

    /**
     * Forçar (o push do Year Zero): recalcula o pool a partir da rolagem
     * anterior e rola de novo — um toque, como na mesa. A conta nao mora
     * aqui nem em Kotlin nenhum: quem calcula e `yzePush.ts`, chamado pela
     * WebView headless (AGENTS.md).
     */
    var onForcePush: ((String) -> Unit)? = null

    /** Painel do sistema fechado sem rolar — salva os campos digitados (e a
     *  notacao do composer, se o sistema ativo for "overlay") como novo
     *  padrao (ver setMode). */
    var onPersistSystemInputs: ((inputsJson: String, notation: String?) -> Unit)? = null

    /** PANEL aberto = a janela precisa de foco (teclado); saiu dele = repor
     *  o FLAG_NOT_FOCUSABLE. Quem troca o flag e o OverlayService. */
    var onWindowFocusMode: ((Boolean) -> Unit)? = null

    /** Rolagem salva pronta pra lista; `detail` null = nao rola nesta versao. */
    data class MacroRow(val macro: Macro, val detail: String?)

    /** Mini-bolha do marcador: quem le as rolagens salvas e o Service, que
     *  responde com [showMacros]. */
    var onOpenMacros: (() -> Unit)? = null
    var onRunMacro: ((Macro) -> Unit)? = null
    var onEditMacro: ((Macro) -> Unit)? = null

    /** "dar nome" depois de salvar com um toque: abre com o nome em edicao. */
    var onNameMacro: ((Macro) -> Unit)? = null
    var onMoveMacro: ((id: String, delta: Int) -> Unit)? = null
    var onMoveMacroTo: ((id: String, index: Int) -> Unit)? = null
    var onDeleteMacro: ((id: String) -> Unit)? = null

    /** Devolve o que impediu de salvar, ou null se salvou. `id` = atualizar. */
    var onSaveMacro:
        ((name: String, action: LastRoll.Action, look: MacroLook, id: String?) -> String?)? = null

    /** Resposta de salvar com um toque; `macro` = a recem-criada, pra dar
     *  nome. Null quando nao criou (lista cheia, ou ja estava salva). */
    data class QuickSave(val message: String, val macro: Macro?)
    var onQuickSave: ((LastRoll.Action) -> QuickSave)? = null

    /** Um toque na bolha abre a bandeja (true) ou o leque. */
    var opensTray: () -> Boolean = { false }

    /** O Service responde com [showTray]. */
    var onOpenTray: (() -> Unit)? = null
    val isTrayOpen: Boolean get() = mode == Mode.TRAY
    val tray = QuickTray(context)
    var suggestMacroName: ((LastRoll.Action) -> String)? = null

    private enum class Mode { COLLAPSED, FAN, PANEL, HISTORY, ROOM, MACROS, TRAY, RESULT }
    private var mode = Mode.COLLAPSED

    private val bubble: ImageView
    private val fan: LinearLayout
    private val panel: LinearLayout
    private val historyPanel: LinearLayout
    private val roomPanel: LinearLayout
    private val macrosPanel: LinearLayout
    private lateinit var macrosScroll: MaxHeightScrollView
    private lateinit var macrosTitle: TextView
    private lateinit var macrosList: LinearLayout
    private lateinit var macrosOrganizeButton: TextView
    private var macroRows: List<MacroRow> = emptyList()
    private var organizingMacros = false
    private var confirmingDeleteId: String? = null

    private lateinit var saveMacroBox: LinearLayout
    private lateinit var saveMacroName: EditText
    private lateinit var saveMacroButton: TextView
    private lateinit var saveMacroNewButton: TextView
    private lateinit var saveMacroMessage: TextView
    private lateinit var saveMacroLookButton: ImageView
    private lateinit var saveMacroLookPicker: LinearLayout
    private var saveMacroLook = MacroLook()

    /** Rolagem salva aberta pra edicao; null = salvar cria uma nova. */
    private var editingMacro: Macro? = null

    /** Sistema que preencheu a aba Sistema — dono dos campos na tela. */
    private var activeSystemInfo: SystemInfo? = null
    private lateinit var panelScroll: MaxHeightScrollView
    private lateinit var historyScroll: MaxHeightScrollView
    private lateinit var roomScroll: MaxHeightScrollView

    enum class PanelTab { SYSTEM, DICE, DECK }
    private var currentPanelTab = PanelTab.DICE
    private lateinit var tabSystemButton: TextView
    private lateinit var tabDiceButton: TextView
    private lateinit var tabDeckButton: TextView
    private lateinit var familyTabsRow: LinearLayout
    private lateinit var systemContainer: LinearLayout
    private lateinit var diceContainer: LinearLayout
    private lateinit var deckContainer: LinearLayout
    private lateinit var deckRemainingView: TextView
    private lateinit var systemTitle: TextView
    private lateinit var systemFields: LinearLayout
    private lateinit var profileRollButton: TextView
    private lateinit var pushButton: TextView
    private lateinit var overlaySystemSection: LinearLayout
    private lateinit var overlaySystemTitle: TextView
    private lateinit var overlaySystemFields: LinearLayout
    private var activeOverlayInfo: SystemInfo? = null
    private val systemInputViews = LinkedHashMap<String, Pair<ProfileInput, View>>()
    private val resultFlash: TextView
    private lateinit var dragHandle: TextView
    private lateinit var historyDragHandle: TextView
    private lateinit var roomStatusView: TextView
    private lateinit var roomRosterView: TextView
    private lateinit var statusDot: TextView
    private lateinit var statusView: TextView
    private lateinit var panelResultView: TextView
    private lateinit var historyResultView: TextView
    private lateinit var historyList: LinearLayout
    private lateinit var activityView: TextView
    private lateinit var notationInput: EditText
    private lateinit var rollButton: TextView
    private val chips = LinkedHashMap<String, TextView>()
    private var deckCount = 1
    private lateinit var deckCountView: TextView
    private var quickNotation: String = ""
    private class HistoryEntry(val line: String, val action: LastRoll.Action?) {
        var saved: QuickSave? = null
    }
    private val history = ArrayDeque<HistoryEntry>()

    private val dp = context.resources.displayMetrics.density

    private fun Int.dp(): Int = (this * dp).toInt()

    init {
        bubble = ImageView(context).apply {
            setImageResource(R.drawable.ic_d20)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            val pad = 14.dp()
            setPadding(pad, pad, pad, pad)
            background = rippled(
                circle(ACCENT).apply { setStroke(2.dp(), ACCENT_BRIGHT) },
            )
            elevation = 6.dp().toFloat()
            contentDescription = "rolai — abrir acoes de rolagem"
            layoutParams = FrameLayout.LayoutParams(56.dp(), 56.dp())
            setOnClickListener {
                when {
                    mode == Mode.FAN -> setMode(Mode.COLLAPSED)
                    opensTray() -> onOpenTray?.invoke()
                    else -> setMode(Mode.FAN)
                }
            }
            setOnLongClickListener { onOpenSettings?.invoke(); true }
        }

        fan = buildFan(context)
        fan.visibility = View.GONE
        panel = buildPanelCard(context)
        panel.visibility = View.GONE
        historyPanel = buildHistoryPanel(context)
        historyPanel.visibility = View.GONE
        roomPanel = buildRoomPanel(context)
        roomPanel.visibility = View.GONE
        macrosPanel = buildMacrosPanel(context)
        macrosPanel.visibility = View.GONE

        // Flash de resultado da rolagem pelo atalho: compacto, some sozinho
        // (RESULT_FLASH_MS) ou ao toque. NAO abre o cartao de historico.
        resultFlash = TextView(context).apply {
            setTextColor(TEXT)
            textSize = 15f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = cardBackground()
            elevation = 10.dp().toFloat()
            setPadding(14.dp(), 10.dp(), 14.dp(), 10.dp())
            setLineSpacing(3.dp().toFloat(), 1f)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = 62.dp() }
            setOnClickListener { setMode(Mode.COLLAPSED) }
        }

        root.addView(bubble)
        root.addView(fan)
        root.addView(panel)
        root.addView(historyPanel)
        root.addView(roomPanel)
        root.addView(macrosPanel)
        root.addView(resultFlash)
        tray.view.visibility = View.GONE
        root.addView(
            tray.view,
            FrameLayout.LayoutParams(TRAY_WIDTH_DP.dp(), FrameLayout.LayoutParams.WRAP_CONTENT),
        )
        tray.onRepeat = { onQuickRoll?.invoke() }
        tray.onRollDie = { onRollNotation?.invoke(it) }
        tray.onRunMacro = { onRunMacro?.invoke(it) }
        tray.onEditMacro = { onEditMacro?.invoke(it) }
        tray.onOpenMacros = {
            organizingMacros = false
            onOpenMacros?.invoke()
        }
        tray.onOpenHistory = { setMode(Mode.HISTORY) }
        tray.onOpenRoom = { setMode(Mode.ROOM) }
        tray.onOpenComposer = { onOpenComposer?.invoke() }
        tray.onOpenSettings = { onOpenSettings?.invoke() }
        tray.onCollapse = { setMode(Mode.COLLAPSED) }
        // So a bandeja pede este evento (ver OverlayService.setOverlayFocusable).
        root.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE && isTrayOpen) setMode(Mode.COLLAPSED)
            false
        }
    }

    // ---------- fan (mini-bolhas) ----------

    private fun buildFan(context: Context): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            // Abaixo da bolha principal, com as mini-bolhas (44dp)
            // centralizadas no eixo dela (56dp): (56-44)/2 = 6.
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = 62.dp()
                marginStart = 6.dp()
            }
            addView(miniBubble(context, R.drawable.ic_d20, "rolar") { onQuickRoll?.invoke() })
            addView(
                miniBubble(context, R.drawable.ic_bookmark, "rolagens salvas") {
                    organizingMacros = false
                    onOpenMacros?.invoke()
                },
            )
            addView(
                miniBubble(context, R.drawable.ic_history, "historico de rolagens") {
                    setMode(Mode.HISTORY)
                },
            )
            addView(
                miniBubble(context, R.drawable.ic_people, "sala e jogadores") {
                    setMode(Mode.ROOM)
                },
            )
            addView(
                miniBubble(context, R.drawable.ic_dice, "montar rolagem") {
                    onOpenComposer?.invoke()
                },
            )
        }

    private fun miniBubble(
        context: Context,
        iconRes: Int,
        description: String,
        onClick: () -> Unit,
    ): ImageView =
        ImageView(context).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(ACCENT_BRIGHT)
            val pad = 11.dp()
            setPadding(pad, pad, pad, pad)
            // Escuro, mas puxado pro verde da marca e com aro visivel: em
            // PANEL puro as mini-bolhas sumiam sobre fundo escuro e nao
            // pareciam do mesmo app que a bolha principal.
            background = rippled(circle(FAN_BG).apply { setStroke(1.dp(), ACCENT) })
            elevation = 6.dp().toFloat()
            contentDescription = description
            layoutParams = LinearLayout.LayoutParams(44.dp(), 44.dp())
            setOnClickListener { onClick() }
        }

    /**
     * Monta o cartao do compositor (painel completo).
     */
    private fun buildPanelCard(context: Context): LinearLayout {
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        statusDot = TextView(context).apply {
            text = "●"
            textSize = 10f
            setTextColor(MUTED)
            setPadding(0, 0, 6.dp(), 0)
        }
        dragHandle = TextView(context).apply {
            text = "Rolaí"
            setTextColor(TEXT)
            textSize = 15f
            letterSpacing = 0.02f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val collapseButton = collapseButton(context)
        header.addView(statusDot)
        header.addView(dragHandle)
        header.addView(collapseButton)

        statusView = TextView(context).apply {
            setTextColor(MUTED)
            textSize = 11f
        }

        // Abas: Sistema (quando ativo) | Dados | Baralho
        val modeTabsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        tabSystemButton = familyTabButton(context, "Sistema", currentPanelTab == PanelTab.SYSTEM) {
            setPanelTab(PanelTab.SYSTEM)
        }.apply { visibility = View.GONE }
        tabDiceButton = familyTabButton(context, context.getString(R.string.overlay_tab_dice), currentPanelTab == PanelTab.DICE) {
            setPanelTab(PanelTab.DICE)
        }
        tabDeckButton = familyTabButton(context, context.getString(R.string.overlay_tab_deck), currentPanelTab == PanelTab.DECK) {
            setPanelTab(PanelTab.DECK)
        }
        modeTabsRow.addView(
            tabSystemButton,
            LinearLayout.LayoutParams(0, 32.dp(), 1f),
        )
        modeTabsRow.addView(
            tabDiceButton,
            LinearLayout.LayoutParams(0, 32.dp(), 1f).apply {
                marginStart = 4.dp()
            },
        )
        modeTabsRow.addView(
            tabDeckButton,
            LinearLayout.LayoutParams(0, 32.dp(), 1f).apply {
                marginStart = 4.dp()
            },
        )

        // ---------- ABA 1: SISTEMA ----------
        familyTabsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
        }
        systemTitle = TextView(context).apply {
            setTextColor(MUTED)
            textSize = 11f
            isAllCaps = true
            letterSpacing = 0.06f
            setTypeface(typeface, Typeface.BOLD)
        }
        systemFields = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        profileRollButton = TextView(context).apply {
            setText(R.string.roll_button)
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.04f
            isAllCaps = true
            background = rippled(
                GradientDrawable().apply {
                    cornerRadius = 10.dp().toFloat()
                    setColor(ACCENT)
                },
            )
            setPadding(0, 10.dp(), 0, 10.dp())
            setOnClickListener {
                val overlay = activeOverlayInfo
                if (overlay != null) {
                    val not = notationInput.text.toString().trim().ifEmpty {
                        quickNotation.ifEmpty { "1d20" }
                    }
                    onRollOverlay?.invoke(not, currentInputsJson())
                } else {
                    onRollWithInputs?.invoke(currentInputsJson())
                }
            }
        }
        // Botao secundario de proposito (contorno, nao preenchido): quem
        // rola do zero continua sendo o ROLAR acima. So aparece quando ha
        // uma rolagem propria pra forcar — ver setPushAvailable.
        pushButton = TextView(context).apply {
            text = "FORÇAR"
            gravity = Gravity.CENTER
            setTextColor(ACCENT)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.04f
            isAllCaps = true
            visibility = View.GONE
            background = rippled(
                GradientDrawable().apply {
                    cornerRadius = 10.dp().toFloat()
                    setColor(Color.TRANSPARENT)
                    setStroke(1.dp(), ACCENT)
                },
            )
            setPadding(0, 8.dp(), 0, 8.dp())
            setOnClickListener { onForcePush?.invoke(currentInputsJson()) }
        }
        systemContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (currentPanelTab == PanelTab.SYSTEM) View.VISIBLE else View.GONE
            addView(familyTabsRow, vParams(topMargin = 2))
            addView(systemTitle, vParams(topMargin = 4))
            addView(systemFields, vParams(topMargin = 4))
            addView(rollRow(context, profileRollButton), vParams(topMargin = 8))
            addView(pushButton, vParams(topMargin = 6))
        }

        // ---------- ABA 2: DADOS LIVRES & SISTEMA OVERLAY ----------
        overlaySystemTitle = TextView(context).apply {
            setTextColor(MUTED)
            textSize = 11f
            isAllCaps = true
            letterSpacing = 0.06f
            setTypeface(typeface, Typeface.BOLD)
        }
        overlaySystemFields = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        overlaySystemSection = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(overlaySystemTitle, vParams(topMargin = 2))
            addView(overlaySystemFields, vParams(topMargin = 4))
        }

        val rowTop = chipRow(context, DICE_KEYS.take(6))
        val rowBottom = chipRow(context, DICE_KEYS.drop(6))

        notationInput = EditText(context).apply {
            setHint(R.string.overlay_notation_hint)
            setHintTextColor(MUTED)
            setTextColor(TEXT)
            textSize = 13f
            setSingleLine()
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = 8.dp().toFloat()
                setColor(CHIP)
                setStroke(1.dp(), BORDER)
            }
            setPadding(8.dp(), 6.dp(), 8.dp(), 6.dp())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    updateRollButton()
                    syncChipsWithNotation(s?.toString().orEmpty())
                }
            })
        }

        val clearComposerButton = stepperGlyphButton(context, "✕", "limpar pool") { clearPool() }

        val notationRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                notationInput,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            addView(
                clearComposerButton,
                LinearLayout.LayoutParams(32.dp(), 32.dp()).apply { marginStart = 6.dp() },
            )
        }

        rollButton = TextView(context).apply {
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.04f
            isAllCaps = true
            background = rippled(
                GradientDrawable().apply {
                    cornerRadius = 10.dp().toFloat()
                    setColor(ACCENT)
                },
            )
            setPadding(0, 10.dp(), 0, 10.dp())
            setOnClickListener { rollCurrent() }
        }

        diceContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (currentPanelTab == PanelTab.DICE) View.VISIBLE else View.GONE
            addView(overlaySystemSection)
            addView(rowTop, vParams(topMargin = 4))
            addView(rowBottom, vParams(topMargin = 4))
            addView(notationRow, vParams(topMargin = 6))
            addView(rollRow(context, rollButton), vParams(topMargin = 8))
        }

        // ---------- ABA 3: BARALHO ----------
        deckCountView = TextView(context).apply {
            text = deckCount.toString()
            setTextColor(TEXT)
            textSize = 15f
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
        }
        fun stepDeckCount(delta: Int) {
            deckCount = (deckCount + delta).coerceIn(1, DECK_MAX_COUNT)
            deckCountView.text = deckCount.toString()
        }
        val drawButton = TextView(context).apply {
            setText(R.string.overlay_deck_draw)
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.04f
            isAllCaps = true
            background = rippled(
                GradientDrawable().apply {
                    cornerRadius = 10.dp().toFloat()
                    setColor(ACCENT)
                },
            )
            setPadding(12.dp(), 8.dp(), 12.dp(), 8.dp())
            setOnClickListener { onDrawCard?.invoke(deckCount) }
        }
        val deckStepperRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                stepperGlyphButton(context, "−", "menos cartas") { stepDeckCount(-1) },
                LinearLayout.LayoutParams(32.dp(), 32.dp()),
            )
            addView(
                deckCountView,
                LinearLayout.LayoutParams(32.dp(), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = 4.dp()
                    marginEnd = 4.dp()
                },
            )
            addView(
                stepperGlyphButton(context, "+", "mais cartas") { stepDeckCount(1) },
                LinearLayout.LayoutParams(32.dp(), 32.dp()),
            )
            addView(
                drawButton,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = 8.dp()
                },
            )
        }

        val reshuffleButton = actionButton(context, R.string.overlay_deck_reshuffle) {
            onReshuffleDeck?.invoke()
        }
        deckRemainingView = TextView(context).apply {
            setTextColor(MUTED)
            textSize = 11f
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        val deckActionRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                reshuffleButton,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            addView(
                deckRemainingView,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = 6.dp()
                },
            )
        }

        deckContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (currentPanelTab == PanelTab.DECK) View.VISIBLE else View.GONE
            addView(deckStepperRow, vParams(topMargin = 6))
            addView(deckActionRow, vParams(topMargin = 6))
        }

        // ---------- RESULTADO & LOG COMUM ----------
        panelResultView = TextView(context).apply {
            setTextColor(TEXT)
            textSize = 18f
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            setLineSpacing(3.dp().toFloat(), 1f)
        }

        activityView = TextView(context).apply {
            setTextColor(MUTED)
            textSize = 11f
            maxLines = MAX_ACTIVITY_LINES
        }

        val divider = View(context).apply {
            setBackgroundColor(BORDER)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                1,
            ).apply { topMargin = 8.dp() }
        }

        val actionRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(
                actionButton(context, R.string.overlay_action_settings) {
                    onOpenSettings?.invoke()
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            addView(
                actionButton(context, R.string.overlay_action_open_app) {
                    onOpenApp?.invoke()
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            addView(
                actionButton(context, R.string.overlay_action_close) {
                    onCloseOverlay?.invoke()
                }.apply { setTextColor(DANGER) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
        }

        syncChipsWithNotation(notationInput.text.toString())

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(header)
            addView(statusView, vParams(topMargin = 2))
            addView(modeTabsRow, vParams(topMargin = 6))
            addView(systemContainer, vParams(topMargin = 4))
            addView(diceContainer, vParams(topMargin = 4))
            addView(deckContainer, vParams(topMargin = 4))
            addView(buildSaveMacroBox(context), vParams(topMargin = 8))
            addView(panelResultView, vParams(topMargin = 6))
            addView(activityView, vParams(topMargin = 4))
            addView(divider)
            addView(actionRow, vParams(topMargin = 4))
        }
        panelScroll = scrollWrapper(context, body)

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBackground()
            elevation = 12.dp().toFloat()
            setPadding(14.dp(), 12.dp(), 14.dp(), 10.dp())
            layoutParams = FrameLayout.LayoutParams(300.dp(), FrameLayout.LayoutParams.WRAP_CONTENT)
            addView(panelScroll)
        }
    }

    // ---------- rolagens salvas (MACROS) ----------

    private fun buildMacrosPanel(context: Context): LinearLayout {
        macrosTitle = TextView(context).apply {
            setText(R.string.overlay_macros_title)
            setTextColor(TEXT)
            textSize = 15f
            letterSpacing = 0.02f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        macrosOrganizeButton = TextView(context).apply {
            setTextColor(ACCENT_BRIGHT)
            textSize = 13f
            gravity = Gravity.CENTER
            background = rippled(pill(Color.TRANSPARENT))
            setPadding(10.dp(), 8.dp(), 10.dp(), 8.dp())
            setOnClickListener {
                organizingMacros = !organizingMacros
                confirmingDeleteId = null
                renderMacros()
                fitToScreen(macrosScroll)
            }
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(macrosTitle)
            addView(macrosOrganizeButton)
            addView(collapseButton(context))
        }
        macrosList = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(header)
            addView(macrosList, vParams(topMargin = 4))
        }
        macrosScroll = scrollWrapper(context, body)

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBackground()
            elevation = 12.dp().toFloat()
            setPadding(16.dp(), 10.dp(), 16.dp(), 14.dp())
            layoutParams = FrameLayout.LayoutParams(300.dp(), FrameLayout.LayoutParams.WRAP_CONTENT)
            addView(macrosScroll)
        }
    }

    fun showTray(state: TrayState) {
        tray.render(state)
        setMode(Mode.TRAY)
    }

    /** Lista nova do Service: abre o cartao, ou so atualiza se ja aberto. */
    fun showMacros(rows: List<MacroRow>) {
        macroRows = rows
        renderMacros()
        if (mode != Mode.MACROS) setMode(Mode.MACROS) else fitToScreen(macrosScroll)
    }

    private fun renderMacros() {
        val context = macrosList.context
        macrosList.removeAllViews()
        if (macroRows.isEmpty()) organizingMacros = false
        macrosOrganizeButton.visibility = if (macroRows.isEmpty()) View.GONE else View.VISIBLE
        macrosOrganizeButton.setText(
            if (organizingMacros) R.string.overlay_macros_done else R.string.overlay_macros_organize,
        )
        if (macroRows.isEmpty()) {
            macrosList.addView(
                TextView(context).apply {
                    setText(R.string.overlay_macros_empty)
                    setTextColor(MUTED)
                    textSize = 13f
                    setLineSpacing(3.dp().toFloat(), 1f)
                },
            )
            macrosList.addView(
                actionButton(context, R.string.overlay_macros_compose) { onOpenComposer?.invoke() },
                vParams(topMargin = 10),
            )
            return
        }
        macroRows.forEachIndexed { i, row ->
            macrosList.addView(macroRowView(context, row, i), vParams(topMargin = if (i == 0) 2 else 6))
        }
    }

    private fun macroRowView(context: Context, row: MacroRow, index: Int): View {
        val name = TextView(context).apply {
            text = row.macro.name
            setTextColor(if (row.detail == null) MUTED else TEXT)
            textSize = 15f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTypeface(typeface, Typeface.BOLD)
        }
        val detail = TextView(context).apply {
            text = row.detail ?: context.getString(R.string.overlay_macros_unavailable)
            setTextColor(MUTED)
            textSize = 12f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = 52.dp()
            setPadding(12.dp(), 7.dp(), 12.dp(), 7.dp())
            background = rippled(
                GradientDrawable().apply {
                    cornerRadius = 10.dp().toFloat()
                    // Solida pra arrastar: translucida, o texto da linha de
                    // baixo aparecia misturado com o da que passa por cima.
                    setColor(if (organizingMacros) ROW_SOLID else CHIP)
                    setStroke(1.dp(), BORDER)
                },
            )
            val text = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(name)
                addView(detail)
            }
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    if (organizingMacros && macroRows.size > 1) {
                        addView(grip(context, row, index), LinearLayout.LayoutParams(36.dp(), 44.dp()))
                    }
                    if (!row.macro.look.isEmpty) {
                        addView(
                            macroBadge(context, row.macro.look),
                            LinearLayout.LayoutParams(32.dp(), 32.dp()).apply { marginEnd = 10.dp() },
                        )
                    }
                    addView(text, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                },
            )
            if (organizingMacros) {
                addView(macroActions(context, row, index), vParams(topMargin = 6))
            } else if (row.detail != null) {
                contentDescription = "rolar ${row.macro.name}, ${row.detail}"
                setOnClickListener { onRunMacro?.invoke(row.macro) }
                setOnLongClickListener { onEditMacro?.invoke(row.macro); true }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility") // as setas fazem o mesmo sem arrastar
    private fun grip(context: Context, row: MacroRow, index: Int): View =
        ImageView(context).apply {
            setImageResource(R.drawable.ic_grip)
            imageTintList = ColorStateList.valueOf(MUTED)
            setPadding(0, 10.dp(), 12.dp(), 10.dp())
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnTouchListener(
                RowDrag(macrosList, macrosScroll, index) { onMoveMacroTo?.invoke(row.macro.id, it) },
            )
        }

    /** Icone na cor escolhida, sobre a mesma cor bem fraca. */
    private fun macroBadge(context: Context, look: MacroLook): ImageView =
        ImageView(context).apply { paintBadge(this, look) }

    private fun paintBadge(view: ImageView, look: MacroLook) {
        view.setImageResource(look.iconRes)
        view.imageTintList = ColorStateList.valueOf(look.argb)
        val pad = 7.dp()
        view.setPadding(pad, pad, pad, pad)
        view.background = GradientDrawable().apply {
            cornerRadius = 8.dp().toFloat()
            setColor(look.argb and 0x00FFFFFF or 0x33000000)
        }
    }

    private fun macroActions(context: Context, row: MacroRow, index: Int): LinearLayout {
        val id = row.macro.id
        val confirming = confirmingDeleteId == id
        fun arrow(glyph: String, label: String, enabled: Boolean, delta: Int) =
            stepperGlyphButton(context, glyph, "$label ${row.macro.name}") { onMoveMacro?.invoke(id, delta) }
                .apply { isEnabled = enabled; alpha = if (enabled) 1f else 0.35f }
        fun weighted() = LinearLayout.LayoutParams(0, 40.dp(), 1f).apply { marginStart = 6.dp() }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(arrow("↑", "subir", index > 0, -1), LinearLayout.LayoutParams(40.dp(), 40.dp()))
            addView(
                arrow("↓", "descer", index < macroRows.lastIndex, 1),
                LinearLayout.LayoutParams(40.dp(), 40.dp()).apply { marginStart = 6.dp() },
            )
            addView(
                actionButton(context, R.string.overlay_macros_edit) { onEditMacro?.invoke(row.macro) }
                    .apply { isEnabled = row.detail != null; alpha = if (isEnabled) 1f else 0.35f },
                weighted(),
            )
            addView(
                // Dois toques, como o "Limpar" da web: nao ha desfazer.
                actionButton(
                    context,
                    if (confirming) R.string.overlay_macros_delete_confirm else R.string.overlay_macros_delete,
                ) {
                    if (confirming) {
                        confirmingDeleteId = null
                        onDeleteMacro?.invoke(id)
                    } else {
                        confirmingDeleteId = id
                        renderMacros()
                    }
                }.apply { setTextColor(DANGER) },
                weighted(),
            )
        }
    }

    // ---------- salvar o que esta montado ----------

    /** ROLAR com o marcador ao lado: guarda o que esta na tela agora. */
    private fun rollRow(context: Context, button: TextView): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(
                button,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f),
            )
            addView(
                ImageView(context).apply {
                    setImageResource(R.drawable.ic_bookmark)
                    imageTintList = ColorStateList.valueOf(ACCENT_BRIGHT)
                    val pad = 9.dp()
                    setPadding(pad, pad, pad, pad)
                    background = rippled(
                        GradientDrawable().apply {
                            cornerRadius = 10.dp().toFloat()
                            setColor(CHIP)
                            setStroke(1.dp(), BORDER)
                        },
                    )
                    contentDescription = "salvar rolagem"
                    setOnClickListener { toggleSaveMacro() }
                },
                LinearLayout.LayoutParams(46.dp(), 42.dp()).apply { marginStart = 6.dp() },
            )
        }

    private fun buildSaveMacroBox(context: Context): LinearLayout {
        saveMacroName = EditText(context).apply {
            setHintTextColor(MUTED)
            setTextColor(TEXT)
            textSize = 14f
            setSingleLine()
            contentDescription = "nome da rolagem"
            filters = arrayOf(InputFilter.LengthFilter(Macros.MAX_NAME))
            imeOptions = EditorInfo.IME_ACTION_DONE
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            background = GradientDrawable().apply {
                cornerRadius = 8.dp().toFloat()
                setColor(CHIP)
                setStroke(1.dp(), BORDER)
            }
            setPadding(10.dp(), 9.dp(), 10.dp(), 9.dp())
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) saveCurrent(editingMacro?.id)
                actionId == EditorInfo.IME_ACTION_DONE
            }
        }
        saveMacroLookButton = ImageView(context).apply {
            contentDescription = "ícone e cor"
            setOnClickListener {
                saveMacroLookPicker.visibility =
                    if (saveMacroLookPicker.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                fitToScreen(panelScroll)
                revealSaveMacro()
            }
        }
        saveMacroLookPicker = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        saveMacroButton = actionButton(context, R.string.overlay_macro_save) {
            saveCurrent(editingMacro?.id)
        }
        saveMacroNewButton = actionButton(context, R.string.overlay_macro_save_new) { saveCurrent(null) }
        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(
                saveMacroButton,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            addView(
                saveMacroNewButton,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = 6.dp()
                },
            )
        }
        saveMacroBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(saveMacroLookButton, LinearLayout.LayoutParams(40.dp(), 40.dp()))
                    addView(
                        saveMacroName,
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                            .apply { marginStart = 6.dp() },
                    )
                },
            )
            addView(saveMacroLookPicker, vParams(topMargin = 6))
            addView(actions, vParams(topMargin = 6))
        }
        saveMacroMessage = TextView(context).apply {
            setTextColor(ACCENT_BRIGHT)
            textSize = 12f
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(saveMacroBox)
            addView(saveMacroMessage, vParams(topMargin = 4))
        }
    }

    /** Botao e grade de icone/cor, conforme o que esta escolhido agora. */
    private fun renderMacroLook() {
        val context = saveMacroLookPicker.context
        val look = saveMacroLook
        paintBadge(saveMacroLookButton, look)
        if (look.isEmpty) {
            saveMacroLookButton.setImageResource(R.drawable.ic_palette)
            saveMacroLookButton.imageTintList = ColorStateList.valueOf(MUTED)
            saveMacroLookButton.background = lookCell(selected = false)
        }
        // Tocar no que ja esta escolhido desmarca: e o caminho de volta pro
        // "sem icone", sem precisar de um botao a mais.
        fun pick(next: MacroLook) {
            saveMacroLook = next
            renderMacroLook()
        }
        val icons = MacroLook.ICONS.map { icon ->
            val selected = icon.id == look.icon
            ImageView(context).apply {
                setImageResource(icon.res)
                imageTintList = ColorStateList.valueOf(if (selected) look.argb else MUTED)
                setPadding(8.dp(), 8.dp(), 8.dp(), 8.dp())
                background = lookCell(selected)
                contentDescription = icon.label
                isSelected = selected
                setOnClickListener { pick(look.copy(icon = icon.id.takeUnless { selected })) }
            }
        }
        val colors = MacroLook.COLORS.map { tint ->
            val selected = tint.id == look.color
            ImageView(context).apply {
                background = GradientDrawable().apply {
                    cornerRadius = 999f
                    setColor(tint.argb)
                    if (selected) setStroke(3.dp(), Color.WHITE)
                }
                contentDescription = tint.label
                isSelected = selected
                setOnClickListener { pick(look.copy(color = tint.id.takeUnless { selected })) }
            }
        }
        saveMacroLookPicker.removeAllViews()
        for (row in icons.chunked(LOOK_COLUMNS)) addLookRow(row, LOOK_COLUMNS, 36)
        addLookRow(colors, colors.size, 28)
    }

    private fun addLookRow(cells: List<View>, columns: Int, heightDp: Int) {
        val row = LinearLayout(saveMacroLookPicker.context).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = columns.toFloat()
        }
        for (cell in cells) {
            row.addView(
                cell,
                LinearLayout.LayoutParams(0, heightDp.dp(), 1f).apply {
                    marginStart = 2.dp()
                    marginEnd = 2.dp()
                },
            )
        }
        saveMacroLookPicker.addView(row, vParams(topMargin = 4))
    }

    private fun lookCell(selected: Boolean): RippleDrawable =
        rippled(
            GradientDrawable().apply {
                cornerRadius = 8.dp().toFloat()
                setColor(CHIP)
                setStroke(1.dp(), if (selected) saveMacroLook.argb else BORDER)
            },
        )

    /** O que ROLAR rolaria agora, na aba aberta — e o que se salva. */
    private fun currentAction(): LastRoll.Action {
        val system = activeSystemInfo
        if (currentPanelTab == PanelTab.SYSTEM && system != null) {
            return LastRoll.Action.Profile(system.system, currentInputsJson())
        }
        val notation = notationInput.text.toString().trim().ifEmpty { quickNotation.ifEmpty { "1d20" } }
        val overlay = activeOverlayInfo ?: return LastRoll.Action.Notation(notation)
        return LastRoll.Action.Overlay(overlay.system, notation, currentInputsJson())
    }

    private fun toggleSaveMacro() {
        if (saveMacroBox.visibility == View.VISIBLE) {
            closeSaveMacro()
            return
        }
        openSaveMacro("", MacroLook())
        focusMacroName()
    }

    private fun focusMacroName() {
        saveMacroName.requestFocus()
        saveMacroName.selectAll()
        val imm = root.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        if (saveMacroName.hasWindowFocus()) {
            saveMacroName.post { imm.showSoftInput(saveMacroName, 0) }
            return
        }
        // Painel recem-aberto: a janela so vira focavel no proximo layout, e
        // pedir o teclado antes disso e ignorado sem aviso.
        val observer = saveMacroName.viewTreeObserver
        observer.addOnWindowFocusChangeListener(
            object : ViewTreeObserver.OnWindowFocusChangeListener {
                override fun onWindowFocusChanged(hasFocus: Boolean) {
                    if (!hasFocus) return
                    saveMacroName.viewTreeObserver.removeOnWindowFocusChangeListener(this)
                    if (saveMacroBox.visibility != View.VISIBLE) return
                    saveMacroName.post { imm.showSoftInput(saveMacroName, 0) }
                }
            },
        )
    }

    private fun openSaveMacro(name: String, look: MacroLook) {
        saveMacroMessage.visibility = View.GONE
        saveMacroLook = look
        saveMacroLookPicker.visibility = View.GONE
        renderMacroLook()
        saveMacroName.setText(name)
        saveMacroName.setSelection(saveMacroName.text.length)
        saveMacroName.hint = suggestMacroName?.invoke(currentAction()).orEmpty()
        val editing = editingMacro != null
        saveMacroButton.setText(if (editing) R.string.overlay_macro_update else R.string.overlay_macro_save)
        saveMacroNewButton.visibility = if (editing) View.VISIBLE else View.GONE
        saveMacroBox.visibility = View.VISIBLE
        fitToScreen(panelScroll)
        revealSaveMacro()
    }

    private fun closeSaveMacro() {
        editingMacro = null
        if (!::saveMacroBox.isInitialized) return
        saveMacroBox.visibility = View.GONE
        saveMacroMessage.visibility = View.GONE
        hideKeyboard()
    }

    private fun saveCurrent(id: String?) {
        val action = currentAction()
        val name = saveMacroName.text.toString().trim()
            .ifEmpty { suggestMacroName?.invoke(action).orEmpty() }
        val problem = onSaveMacro?.invoke(name, action, saveMacroLook, id)
        if (problem == null) closeSaveMacro()
        saveMacroMessage.text =
            problem ?: root.context.getString(R.string.overlay_macro_saved, name)
        saveMacroMessage.setTextColor(if (problem == null) ACCENT_BRIGHT else FAILURE_TEXT)
        saveMacroMessage.visibility = View.VISIBLE
        revealSaveMacro()
    }

    /** Com o celular deitado o painel ja ocupa a tela toda, e a caixa de nome
     *  (ou o "salva") nascia abaixo da dobra: parecia que nada aconteceu. */
    private fun revealSaveMacro() {
        val area = saveMacroBox.parent as View
        panelScroll.post {
            area.requestRectangleOnScreen(Rect(0, 0, area.width, area.height), false)
        }
    }

    /** Chamado pelo Service DEPOIS do openComposer, com o painel ja montado
     *  pro sistema da rolagem: falta a notacao. */
    fun prefill(action: LastRoll.Action) {
        when (action) {
            is LastRoll.Action.Notation -> {
                setPanelTab(PanelTab.DICE)
                notationInput.setText(action.notation)
            }
            is LastRoll.Action.Overlay -> notationInput.setText(action.notation)
            else -> {}
        }
    }

    /** Preenchido e com a caixa de nome aberta. `naming`: veio so dar nome,
     *  entao o teclado ja abre; editando os dados ele cobriria os campos. */
    fun startEditing(macro: Macro, naming: Boolean = false) {
        prefill(macro.action)
        editingMacro = macro
        openSaveMacro(macro.name, macro.look)
        if (naming) focusMacroName()
    }

    // ---------- cartao de historico (HISTORY) ----------

    private fun buildHistoryPanel(context: Context): LinearLayout {
        historyDragHandle = TextView(context).apply {
            setText(R.string.overlay_history_title)
            setTextColor(TEXT)
            textSize = 15f
            letterSpacing = 0.02f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(historyDragHandle)
            addView(collapseButton(context))
        }

        historyResultView = TextView(context).apply {
            visibility = View.GONE
        }

        historyList = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(header)
            addView(historyList, vParams(topMargin = 8))
        }
        historyScroll = scrollWrapper(context, body)

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBackground()
            elevation = 12.dp().toFloat()
            setPadding(16.dp(), 14.dp(), 16.dp(), 14.dp())
            layoutParams = FrameLayout.LayoutParams(310.dp(), FrameLayout.LayoutParams.WRAP_CONTENT)
            addView(historyScroll)
        }
    }

    /**
     * Painel de sala do overlay: quem esta na mesa, status da conexao e as
     * mesmas acoes da tela de configuracoes.
     *
     * Existe porque saber "quem entrou" e acao de meio-de-jogo — abrir o app
     * inteiro so pra isso tira a pessoa do PDF/ficha que ela esta lendo, que
     * e justamente o que o overlay evita.
     */
    private fun buildRoomPanel(context: Context): LinearLayout {
        val titulo = TextView(context).apply {
            setText(R.string.overlay_room_title)
            setTextColor(TEXT)
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(titulo)
            addView(collapseButton(context))
        }

        roomStatusView = TextView(context).apply {
            setTextColor(MUTED)
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
        }
        roomRosterView = TextView(context).apply {
            setTextColor(TEXT)
            textSize = 13f
            setText(R.string.overlay_room_empty)
        }

        val acoes = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(
                actionButton(context, R.string.overlay_room_join) { onJoinRoom?.invoke() },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            addView(
                actionButton(context, R.string.overlay_room_create) { onCreateRoom?.invoke() },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            addView(
                actionButton(context, R.string.overlay_room_leave) {
                    onLeaveRoom?.invoke()
                }.apply { setTextColor(DANGER) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
        }

        // Linha propria, largura cheia: junto das outras tres (peso 1/4 num
        // painel de 300dp) o rotulo "copiar link" quebrava/cortava.
        val copiarLink = actionButton(context, R.string.overlay_room_copy_link) {
            onCopyRoomLink?.invoke()
        }

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(header)
            addView(roomStatusView, vParams(topMargin = 6))
            addView(roomRosterView, vParams(topMargin = 10))
            addView(acoes, vParams(topMargin = 12))
            addView(copiarLink, vParams(topMargin = 6))
        }
        roomScroll = scrollWrapper(context, body)

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBackground()
            elevation = 12.dp().toFloat()
            setPadding(16.dp(), 14.dp(), 16.dp(), 12.dp())
            layoutParams = FrameLayout.LayoutParams(300.dp(), FrameLayout.LayoutParams.WRAP_CONTENT)
            addView(roomScroll)
        }
    }

    // ---------- campos do sistema ativo (dentro do PANEL) ----------

    private fun systemShortLabel(info: SystemInfo?): String =
        if (info == null) "Sistema" else ProfileFamilies.shortLabelFor(info.system, info.label)

    /**
     * Abre o compositor (chips + notacao) com os campos do sistema ativo
     * visiveis JUNTO, se houver — `info` null (ou sem input) esconde a
     * sub-secao e deixa so os chips normais, como antes de ter sistema
     * nenhum configurado.
     *
     * Antes, CD/modificador so existiam na tela de configuracoes, escritos
     * como JSON cru: mudar a CD de um teste exigia sair do jogo, abrir o
     * app, achar "Rolagem rapida" e digitar. E antes DESTA mudanca, o
     * formulario ocupava um cartao SEPARADO dos chips normais — trocar de
     * sistema fazia o compositor desaparecer por completo, sem jeito de
     * rolar um d6 solto sem sair do sistema configurado.
     */
    fun openComposer(info: SystemInfo?, saved: Map<String, String>) {
        activeOverlayInfo = info?.takeIf { it.isOverlay }
        activeSystemInfo = info?.takeUnless { it.isOverlay }
        closeSaveMacro()
        val isOverlay = info?.isOverlay == true
        val isInfaernum = info?.system?.startsWith("infaernum") == true
        val hasSystem = info != null && (info.needsForm || isInfaernum || isOverlay)

        systemInputViews.clear()

        if (!hasSystem) {
            tabSystemButton.visibility = View.GONE
            systemContainer.visibility = View.GONE
            overlaySystemSection.visibility = View.GONE
            familyTabsRow.visibility = View.GONE
            tabDiceButton.text = tabDiceButton.context.getString(R.string.overlay_tab_dice)
            if (currentPanelTab == PanelTab.SYSTEM) {
                setPanelTab(PanelTab.DICE)
            }
            updateRollButton()
        } else if (isOverlay) {
            // Sistema tipo "overlay" (ex.: Roll Under): os dados e a configuracao
            // ficam JUNTOS na mesma aba de Dados, sem necessidade de alternar abas!
            tabSystemButton.visibility = View.GONE
            systemContainer.visibility = View.GONE
            familyTabsRow.visibility = View.GONE
            tabDiceButton.visibility = View.VISIBLE
            tabDiceButton.text = systemShortLabel(info)

            val context = overlaySystemFields.context
            overlaySystemSection.visibility = View.VISIBLE
            overlaySystemTitle.text = info?.label
            overlaySystemFields.removeAllViews()

            val inputs = info?.formInputs.orEmpty()
            var i = 0
            while (i < inputs.size) {
                val input1 = inputs[i]
                val input2 = if (i + 1 < inputs.size) inputs[i + 1] else null

                if (input2 != null) {
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    val col1 = buildInputFieldColumn(context, input1, saved)
                    val col2 = buildInputFieldColumn(context, input2, saved)
                    row.addView(col1, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    row.addView(col2, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = 8.dp()
                    })
                    overlaySystemFields.addView(row, vParams(topMargin = if (i == 0) 2 else 6))
                    i += 2
                } else {
                    val col = buildInputFieldColumn(context, input1, saved)
                    overlaySystemFields.addView(col, vParams(topMargin = if (i == 0) 2 else 6))
                    i += 1
                }
            }

            if (notationInput.text.isEmpty()) {
                notationInput.setText(quickNotation.ifEmpty { "1d20" })
            }
            setPanelTab(PanelTab.DICE)
            updateRollButton()
        } else {
            // Sistema padrao com rolagem propria (Infaernum, Year Zero, Trophy, PbtA, etc.)
            overlaySystemSection.visibility = View.GONE
            tabSystemButton.visibility = View.VISIBLE
            tabSystemButton.text = if (isInfaernum) "Infaernum" else systemShortLabel(info)
            tabDiceButton.text = tabDiceButton.context.getString(R.string.overlay_tab_dice)
            val context = systemFields.context

            familyTabsRow.removeAllViews()
            if (isInfaernum) {
                familyTabsRow.visibility = View.VISIBLE
                val actions = listOf(
                    Pair("infaernum", "Ação"),
                    Pair("infaernum_sim_ou_nao", "Sim ou Não"),
                    Pair("infaernum_ideias", "Ideias"),
                )
                for ((i, action) in actions.withIndex()) {
                    val (actionSystem, actionLabel) = action
                    val isActive = actionSystem == info?.system
                    familyTabsRow.addView(
                        familyTabButton(context, actionLabel, isActive) {
                            onSelectFamilyMember?.invoke(actionSystem)
                        },
                        LinearLayout.LayoutParams(0, 32.dp(), 1f).apply {
                            marginStart = if (i == 0) 0 else 4.dp()
                        },
                    )
                }
            } else {
                familyTabsRow.visibility = View.GONE
            }

            systemTitle.visibility = View.VISIBLE
            systemTitle.text = info?.label
            systemFields.removeAllViews()

            val inputs = info?.formInputs.orEmpty()
            var i = 0
            while (i < inputs.size) {
                val input1 = inputs[i]
                val input2 = if (i + 1 < inputs.size) inputs[i + 1] else null

                if (input2 != null) {
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    val col1 = buildInputFieldColumn(context, input1, saved)
                    val col2 = buildInputFieldColumn(context, input2, saved)
                    row.addView(col1, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    row.addView(col2, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = 8.dp()
                    })
                    systemFields.addView(row, vParams(topMargin = if (i == 0) 2 else 6))
                    i += 2
                } else {
                    val col = buildInputFieldColumn(context, input1, saved)
                    systemFields.addView(col, vParams(topMargin = if (i == 0) 2 else 6))
                    i += 1
                }
            }

            profileRollButton.visibility = View.VISIBLE
            profileRollButton.text = "ROLAR ${if (isInfaernum) "INFAERNUM" else systemShortLabel(info).uppercase()}"
            pushButton.visibility = View.GONE
            setPanelTab(PanelTab.SYSTEM)
        }
        setMode(Mode.PANEL)
    }

    private fun buildInputFieldColumn(
        context: Context,
        input: ProfileInput,
        saved: Map<String, String>,
    ): LinearLayout {
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val labelRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val labelView = TextView(context).apply {
            text = input.label
            setTextColor(MUTED)
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
        }
        labelRow.addView(
            labelView,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )

        if (input.isSelect) {
            col.addView(labelRow)
            val spinner = Spinner(context).apply {
                adapter = object : ArrayAdapter<String>(
                    context,
                    android.R.layout.simple_spinner_item,
                    input.options.map { it.label },
                ) {
                    override fun getView(
                        position: Int,
                        convertView: View?,
                        parent: ViewGroup,
                    ): View = (super.getView(position, convertView, parent) as TextView)
                        .apply {
                            setTextColor(TEXT)
                            textSize = 13f
                        }

                    override fun getDropDownView(
                        position: Int,
                        convertView: View?,
                        parent: ViewGroup,
                    ): View = (super.getDropDownView(position, convertView, parent) as TextView)
                        .apply {
                            setTextColor(TEXT)
                            setBackgroundColor(PANEL)
                            setPadding(14.dp(), 10.dp(), 14.dp(), 10.dp())
                        }
                }.apply {
                    setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                }
                background = GradientDrawable().apply {
                    cornerRadius = 8.dp().toFloat()
                    setColor(CHIP)
                    setStroke(1.dp(), BORDER)
                }
                setPadding(6.dp(), 6.dp(), 6.dp(), 6.dp())
                setSelection(
                    input.options.indexOfFirst { it.value == saved[input.id] }.coerceAtLeast(0),
                )
            }
            systemInputViews[input.id] = input to spinner
            col.addView(spinner, vParams(topMargin = 3))
        } else {
            val editText = EditText(context).apply {
                inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                    android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
                setTextColor(TEXT)
                textSize = 14f
                gravity = Gravity.CENTER
                setSingleLine()
                background = GradientDrawable().apply {
                    cornerRadius = 8.dp().toFloat()
                    setColor(CHIP)
                    setStroke(1.dp(), BORDER)
                }
                setPadding(2.dp(), 2.dp(), 2.dp(), 2.dp())
                setText(saved[input.id] ?: input.default.orEmpty())
            }
            systemInputViews[input.id] = input to editText

            if (!input.required) {
                val clearBtn = TextView(context).apply {
                    text = "×"
                    contentDescription = "limpar"
                    setTextColor(MUTED)
                    textSize = 13f
                    setTypeface(typeface, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setPadding(4.dp(), 0, 4.dp(), 0)
                    isClickable = true
                    setOnClickListener { editText.setText("") }
                }
                fun refreshClearState() {
                    clearBtn.visibility = if (editText.text.isNotEmpty()) View.VISIBLE else View.INVISIBLE
                }
                editText.addTextChangedListener(
                    object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                        override fun afterTextChanged(s: Editable?) = refreshClearState()
                    },
                )
                refreshClearState()
                labelRow.addView(clearBtn)
            }
            col.addView(labelRow)

            val stepper = numberFieldRow(context, editText)
            col.addView(stepper, vParams(topMargin = 3))
        }
        return col
    }

    /**
     * Mostra ou esconde o FORÇAR. Quem decide e o Service: so faz sentido
     * com uma rolagem PROPRIA e do sistema atual na memoria — "existe
     * sistema Year Zero configurado" nao e a mesma coisa que "tem rolagem
     * pra forcar" (AGENTS.md, a armadilha de sempre).
     */
    fun setPushAvailable(available: Boolean) {
        if (!::pushButton.isInitialized) return
        pushButton.visibility = if (available) View.VISIBLE else View.GONE
    }

    /**
     * Repõe os campos com os valores que o Forçar acabou de usar (pool
     * recalculado, sucesso garantido). Sem isto o formulario continuaria
     * mostrando o pool ANTES do push — o jogador rolaria de novo com o
     * numero velho achando que era o novo.
     */
    fun updateSystemInputs(values: Map<String, String>) {
        for ((id, par) in systemInputViews) {
            val (input, view) = par
            val value = values[id] ?: continue
            when (view) {
                is EditText -> if (view.text.toString() != value) view.setText(value)
                is Spinner -> {
                    val index = input.options.indexOfFirst { it.value == value }
                    if (index >= 0) view.setSelection(index)
                }
            }
        }
    }

    private fun currentInputsJson(): String {
        val valores = systemInputViews.mapValues { (_, par) ->
            val (input, view) = par
            when (view) {
                is EditText -> view.text.toString()
                is Spinner -> input.options.getOrNull(view.selectedItemPosition)?.value.orEmpty()
                else -> ""
            }
        }
        return ProfileForm.toJson(valores, systemInputViews.values.map { it.first })
    }

    private fun renderRoom() {
        roomStatusView.text = statusView.text
        roomRosterView.text = if (roster.isEmpty()) {
            roomRosterView.context.getString(R.string.overlay_room_empty)
        } else {
            roster.joinToString("\n") { "• $it" }
        }
    }

    private fun renderHistory() {
        val context = historyList.context
        historyList.removeAllViews()
        if (history.isEmpty()) {
            historyList.addView(historyText(context, context.getString(R.string.overlay_history_empty)))
            return
        }
        for (entry in history.toList().reversed().take(HISTORY_CARD_LINES)) {
            historyList.addView(historyRow(context, entry), vParams(topMargin = 2))
        }
    }

    private fun historyText(context: Context, line: CharSequence): TextView =
        TextView(context).apply {
            text = line
            setTextColor(TEXT)
            textSize = 12.5f
            setLineSpacing(4.dp().toFloat(), 1.0f)
            setPadding(0, 7.dp(), 0, 7.dp())
        }

    /** Linha do historico; a que da pra repetir tem o marcador de salvar. */
    private fun historyRow(context: Context, entry: HistoryEntry): View {
        val line = historyText(context, ResultSpans.ofLine(entry.line))
        val action = entry.action ?: return line
        val saved = entry.saved
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(line, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(
                ImageView(context).apply {
                    setImageResource(R.drawable.ic_bookmark)
                    imageTintList = ColorStateList.valueOf(if (saved == null) MUTED else ACCENT_BRIGHT)
                    setPadding(11.dp(), 11.dp(), 11.dp(), 11.dp())
                    background = rippled(pill(Color.TRANSPARENT), pill(Color.WHITE))
                    contentDescription = "salvar esta rolagem"
                    isEnabled = saved == null
                    setOnClickListener {
                        // Um aviso por vez: o da linha anterior ja foi lido.
                        history.forEach { it.saved = null }
                        entry.saved = onQuickSave?.invoke(action)
                        renderHistory()
                        fitToScreen(historyScroll)
                    }
                },
                LinearLayout.LayoutParams(40.dp(), 40.dp()),
            )
        }
        if (saved == null) return row
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(row)
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(
                        TextView(context).apply {
                            text = saved.message
                            setTextColor(ACCENT_BRIGHT)
                            textSize = 12f
                        },
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
                    )
                    saved.macro?.let { macro ->
                        addView(
                            actionButton(context, R.string.overlay_macro_rename) {
                                onNameMacro?.invoke(macro)
                            }.apply { setPadding(14.dp(), 9.dp(), 14.dp(), 9.dp()) },
                        )
                    }
                },
            )
        }
    }

    // ---------- pecas compartilhadas ----------

    private fun vParams(topMargin: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { this.topMargin = topMargin.dp() }

    /**
     * Fundo dos tres cartoes do overlay (compor, historico, sala).
     *
     * Mesmo verde escuro das mini-bolhas, com aro verde: em cinza neutro os
     * cartoes nao pareciam do mesmo app que a bolha, e sobre wallpaper
     * escuro a borda sumia. Um ponto so — os tres painies chamam daqui.
     */
    private fun cardBackground(): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = 20.dp().toFloat()
            setColor(FAN_BG)
            setStroke(1.dp(), CARD_STROKE)
        }

    private fun circle(color: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setStroke(1.dp(), Color.argb(0x33, 0xFF, 0xFF, 0xFF))
        }

    private fun collapseButton(context: Context): TextView =
        TextView(context).apply {
            text = "—"
            setTextColor(MUTED)
            textSize = 16f
            gravity = Gravity.CENTER
            background = rippled(pill(Color.TRANSPARENT))
            setPadding(10.dp(), 2.dp(), 10.dp(), 2.dp())
            contentDescription = "recolher"
            setOnClickListener { setMode(Mode.COLLAPSED) }
        }

    private fun chipRow(context: Context, keys: List<String>): LinearLayout {
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val density = context.resources.displayMetrics.density
        for (key in keys) {
            val label = if (key == "C") "carta" else if (key == "F") "dF" else "d$key"
            val chip = TextView(context).apply {
                text = label
                setTextColor(TEXT)
                textSize = if (key == "C" || key == "100") 13.5f else 15f
                maxLines = 1
                setTypeface(Typeface.DEFAULT_BOLD)
                gravity = Gravity.CENTER
                background = chipBackground(active = false)
                setPadding(0, 7.dp(), 0, 7.dp())
                val iconDrawable = DieIconDrawable(key, MUTED, density)
                setCompoundDrawablesWithIntrinsicBounds(null, iconDrawable, null, null)
                compoundDrawablePadding = 4.dp()
                setOnClickListener { addDie(key) }
                setOnLongClickListener { removeDie(key); true }
            }
            chips[key] = chip
            row.addView(
                chip,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = if (key == keys.first()) 0 else 4.dp()
                },
            )
        }
        return row
    }

    private fun chipBackground(active: Boolean): RippleDrawable =
        rippled(
            GradientDrawable().apply {
                cornerRadius = 8.dp().toFloat()
                setColor(CHIP)
                setStroke(1.dp(), if (active) ACCENT else BORDER)
            },
        )

    /** Campo numerico de sistema com +/- compacto (espelha StepperInput da web). */
    private fun numberFieldRow(context: Context, editText: EditText): LinearLayout {
        fun step(delta: Int) {
            val current = editText.text.toString().toIntOrNull() ?: 0
            editText.setText((current + delta).toString())
        }
        val minus = stepperGlyphButton(context, "−", "diminuir") { step(-1) }
        val plus = stepperGlyphButton(context, "+", "aumentar") { step(1) }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(minus, LinearLayout.LayoutParams(28.dp(), 30.dp()))
            addView(
                editText,
                LinearLayout.LayoutParams(0, 30.dp(), 1f).apply {
                    marginStart = 4.dp()
                    marginEnd = 4.dp()
                },
            )
            addView(plus, LinearLayout.LayoutParams(28.dp(), 30.dp()))
        }
    }

    private fun stepperGlyphButton(context: Context, glyph: String, label: String, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = glyph
            contentDescription = label
            setTextColor(TEXT)
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = rippled(
                GradientDrawable().apply {
                    cornerRadius = 8.dp().toFloat()
                    setColor(CHIP)
                    setStroke(1.dp(), BORDER)
                },
            )
            isClickable = true
            setOnClickListener { onClick() }
        }

    /**
     * Ripple COM mascara. Sem o terceiro argumento o efeito e ilimitado e,
     * sobre fundo transparente, some — os botoes "limpar/config/abrir app"
     * pareciam texto morto: o toque nao dava sinal nenhum.
     */
    private fun rippled(content: GradientDrawable, mask: GradientDrawable? = null): RippleDrawable =
        RippleDrawable(ColorStateList.valueOf(RIPPLE), content, mask ?: content)

    /** Aba de modo dentro da caixa (espelha `.family-tab`/`.is-active` da
     *  web) — ativa vem preenchida de ACCENT, inativa so com contorno. */
    private fun familyTabButton(context: Context, label: String, active: Boolean, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = label
            setTextColor(if (active) Color.WHITE else MUTED)
            isAllCaps = true
            letterSpacing = 0.03f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setSingleLine()
            maxLines = 1
            setAutoSizeTextTypeUniformWithConfiguration(7, 11, 1, TypedValue.COMPLEX_UNIT_SP)
            background = rippled(
                GradientDrawable().apply {
                    cornerRadius = 8.dp().toFloat()
                    setColor(if (active) ACCENT else Color.TRANSPARENT)
                    setStroke(1.dp(), if (active) ACCENT else BORDER)
                },
            )
            setPadding(4.dp(), 0, 4.dp(), 0)
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun actionButton(context: Context, resId: Int, onClick: () -> Unit): TextView =
        TextView(context).apply {
            setText(resId)
            // Texto claro sobre superficie propria: em MUTED e fundo
            // transparente nao parecia clicavel.
            setTextColor(TEXT)
            textSize = 12f
            gravity = Gravity.CENTER
            background = rippled(
                pill(SURFACE).apply { setStroke(1.dp(), BORDER) },
            )
            setPadding(4.dp(), 10.dp(), 4.dp(), 10.dp())
            isClickable = true
            setOnClickListener { onClick() }
        }

    /** Envolve o conteudo de um cartao num MaxHeightScrollView — ver
     *  fitToScreen pra quem ajusta o teto de altura em runtime. */
    private fun scrollWrapper(context: Context, body: View): MaxHeightScrollView =
        MaxHeightScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(body)
        }

    private fun pill(color: Int): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = 999f
            setColor(color)
        }

    // ---------- compositor de pool ----------

    private fun addDie(key: String) {
        val current = notationInput.text.toString()
        val next = NotationComposer.addDie(current, key)
        notationInput.setText(next)
        notationInput.setSelection(next.length)
        syncChipsWithNotation(next)
    }

    /** Tira um dado do tipo; o termo some do pool ao zerar. Ligado ao long-press do chip. */
    private fun removeDie(key: String) {
        val current = notationInput.text.toString()
        val next = NotationComposer.removeDie(current, key)
        notationInput.setText(next)
        notationInput.setSelection(next.length)
        syncChipsWithNotation(next)
    }

    private fun clearPool() {
        notationInput.setText("")
        notationInput.setSelection(0)
        syncChipsWithNotation("")
    }

    private fun syncChipsWithNotation(notation: String) {
        val density = root.context.resources.displayMetrics.density
        val contagens = NotationComposer.countsByKey(notation, chips.keys.toList())
        for ((key, chip) in chips) {
            val count = contagens[key] ?: 0
            val label = if (key == "C") "carta" else if (key == "F") "dF" else "d$key"
            chip.text = if (count > 0) {
                if (key == "C") "${count}c" else "${count}$label"
            } else {
                label
            }
            val active = count > 0
            chip.setTextColor(if (active) ACCENT_BRIGHT else TEXT)
            val iconColor = if (active) ACCENT_BRIGHT else MUTED
            val iconDrawable = DieIconDrawable(key, iconColor, density)
            chip.setCompoundDrawablesWithIntrinsicBounds(null, iconDrawable, null, null)
            chip.background = chipBackground(active = active)
        }
    }

    private fun updateRollButton() {
        val typed = notationInput.text.toString().trim()
        val overlay = activeOverlayInfo
        rollButton.text = when {
            overlay != null && typed.isNotEmpty() -> "ROLAR $typed"
            overlay != null -> "ROLAR ${systemShortLabel(overlay).uppercase()}"
            typed.isNotEmpty() -> "ROLAR $typed"
            quickNotation.isNotEmpty() -> "ROLAR $quickNotation"
            else -> rollButton.context.getString(R.string.roll_button)
        }
    }

    /**
     * Rola o que esta no campo; vazio = rolagem rapida das configuracoes.
     *
     * Sistema "overlay" ativo (roll_under): usa a notacao do campo ou
     * o fallback (quickNotation / 1d20) aplicando a regra do profile
     * com o valor testado.
     */
    private fun rollCurrent() {
        hideKeyboard()
        val notation = notationInput.text.toString().trim()
        val overlay = activeOverlayInfo
        if (overlay != null) {
            val not = notation.ifEmpty { quickNotation.ifEmpty { "1d20" } }
            onRollOverlay?.invoke(not, currentInputsJson())
            return
        }
        if (notation.isEmpty()) onRollClicked?.invoke() else onRollNotation?.invoke(notation)
    }

    private fun hideKeyboard() {
        val imm = root.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(root.windowToken, 0)
    }

    // ---------- API usada pelo OverlayService ----------

    /** Notacao da rolagem rapida — rotulo do ROLAR com o campo vazio. */
    fun setQuickNotation(notation: String) {
        quickNotation = notation.trim()
        if (::rollButton.isInitialized) updateRollButton()
    }

    /** Compatibilidade com a API antiga: true = painel, false = recolhido. */
    fun setExpanded(expanded: Boolean) {
        setMode(if (expanded) Mode.PANEL else Mode.COLLAPSED)
    }

    /** Alterna entre as abas Sistema, Dados e Baralho no painel do overlay. */
    fun setPanelTab(tab: PanelTab) {
        currentPanelTab = tab
        // Outra aba = outra rolagem: o nome digitado era pra anterior.
        closeSaveMacro()
        if (!::systemContainer.isInitialized || !::diceContainer.isInitialized || !::deckContainer.isInitialized) return
        systemContainer.visibility = if (tab == PanelTab.SYSTEM) View.VISIBLE else View.GONE
        diceContainer.visibility = if (tab == PanelTab.DICE) View.VISIBLE else View.GONE
        deckContainer.visibility = if (tab == PanelTab.DECK) View.VISIBLE else View.GONE
        if (::tabSystemButton.isInitialized) styleTabChip(tabSystemButton, tab == PanelTab.SYSTEM)
        if (::tabDiceButton.isInitialized) styleTabChip(tabDiceButton, tab == PanelTab.DICE)
        if (::tabDeckButton.isInitialized) styleTabChip(tabDeckButton, tab == PanelTab.DECK)
    }

    /** Atualiza o contador de cartas restantes no monte do baralho. */
    fun setDeckRemaining(remaining: Int) {
        if (!::deckRemainingView.isInitialized) return
        deckRemainingView.text = root.context.getString(R.string.overlay_deck_remaining, remaining)
        deckRemainingView.visibility = View.VISIBLE
    }

    /** Mesmo visual de familyTabButton (ativo preenchido, inativo so
     *  contorno), reaplicavel depois de criado — familyTabButton so pinta
     *  uma vez, na criacao. */
    private fun styleTabChip(chip: TextView, active: Boolean) {
        chip.setTextColor(if (active) Color.WHITE else MUTED)
        chip.background = rippled(
            GradientDrawable().apply {
                cornerRadius = 8.dp().toFloat()
                setColor(if (active) ACCENT else Color.TRANSPARENT)
                setStroke(1.dp(), if (active) ACCENT else BORDER)
            },
        )
    }

    private val hideResultRunnable = Runnable {
        if (mode == Mode.RESULT) setMode(Mode.COLLAPSED)
    }

    /** Recomeca a contagem do resultado na tela (mexeram nos botoes dele). */
    fun holdResult() {
        if (mode != Mode.RESULT) return
        root.removeCallbacks(hideResultRunnable)
        root.postDelayed(hideResultRunnable, RESULT_FLASH_MS)
    }

    private fun setMode(newMode: Mode) {
        // Fechando o painel (nao rolando): adota o que foi composto (ver
        // onComposedNotation). SO em COLLAPSED — nao em RESULT: toda rolagem
        // (profile ou composer) passa por PANEL->RESULT, e cada uma ja seta
        // seu proprio lastRollAction no caminho certo (rollWithInputs,
        // rollOverlayNow, rollNotation). Adotar aqui TAMBEM sobrescrevia esse
        // valor certo com o texto que sobrou no campo de notacao — a
        // rolagem do SISTEMA acontecia, mas a mini-bolha "repetir" virava
        // sempre a notacao solta, ignorando o profile.
        if (mode == Mode.PANEL && newMode == Mode.COLLAPSED) {
            val composto = notationInput.text.toString().trim()
            if (composto.isNotEmpty() && composto != quickNotation) {
                onComposedNotation?.invoke(composto)
            }
            // Digitar um valor novo (CD, dificuldade, modificador...) e so
            // minimizar SEM apertar Rolar nao salvava nada — o campo ficava
            // certo na TELA, mas o proximo toque em "rolar" de fora repetia
            // o `lastRollAction` de uma rolagem anterior, com o valor ANTIGO.
            // Fechar o painel com o sistema aberto agora conta como "eu
            // configurei isto", igual a tela de configuracoes ja faz a cada
            // toque.
            if (activeOverlayInfo != null || (::systemContainer.isInitialized && systemContainer.visibility == View.VISIBLE)) {
                val overlayNotation = if (activeOverlayInfo != null) composto else null
                onPersistSystemInputs?.invoke(currentInputsJson(), overlayNotation)
            }
        }
        if (newMode != Mode.PANEL) closeSaveMacro()
        rememberOrRestoreBubble(from = mode, to = newMode)
        mode = newMode
        bubble.visibility =
            if (
                newMode == Mode.PANEL || newMode == Mode.HISTORY ||
                newMode == Mode.ROOM || newMode == Mode.MACROS || newMode == Mode.TRAY
            ) {
                View.GONE
            } else {
                View.VISIBLE
            }
        fan.visibility = if (newMode == Mode.FAN) View.VISIBLE else View.GONE
        panel.visibility = if (newMode == Mode.PANEL) View.VISIBLE else View.GONE
        historyPanel.visibility = if (newMode == Mode.HISTORY) View.VISIBLE else View.GONE
        roomPanel.visibility = if (newMode == Mode.ROOM) View.VISIBLE else View.GONE
        macrosPanel.visibility = if (newMode == Mode.MACROS) View.VISIBLE else View.GONE
        tray.view.visibility = if (newMode == Mode.TRAY) View.VISIBLE else View.GONE
        resultFlash.visibility = if (newMode == Mode.RESULT) View.VISIBLE else View.GONE
        alignBubble(besideResult = newMode == Mode.RESULT)
        when (newMode) {
            Mode.PANEL -> fitToScreen(panelScroll)
            Mode.HISTORY -> fitToScreen(historyScroll)
            Mode.ROOM -> fitToScreen(roomScroll)
            Mode.MACROS -> fitToScreen(macrosScroll)
            Mode.TRAY -> fitToScreen(tray.scroll)
            Mode.FAN -> {
                spaceFan()
                root.post { keepOnScreen(clampX = false) }
            }
            else -> {}
        }
        root.removeCallbacks(hideResultRunnable)
        if (newMode == Mode.RESULT) holdResult() else onResultGone?.invoke()
        // Campo de texto = janela focavel. PANEL agora cobre tanto o
        // compositor quanto os campos do sistema (CD, modificador...),
        // mesclados na mesma janela — nao ha mais Mode.SYSTEM separado.
        val comTeclado = newMode == Mode.PANEL
        onWindowFocusMode?.invoke(comTeclado)
        if (!comTeclado) hideKeyboard()
        if (newMode == Mode.HISTORY) renderHistory()
        if (newMode == Mode.ROOM) renderRoom()
    }

    /** Roster da sala, vindo do RoomClient via OverlayService. */
    fun setRoster(names: List<String>) {
        roster = names
        if (mode == Mode.ROOM) renderRoom()
    }

    fun setStatus(text: String) {
        statusView.text = text
        if (mode == Mode.ROOM) renderRoom()
        val connected = text.contains("conectado", ignoreCase = true) &&
            !text.contains("desconectado", ignoreCase = true)
        statusDot.setTextColor(if (connected) ACCENT_BRIGHT else MUTED)
    }

    fun showResult(text: CharSequence, tone: OutcomeTone = OutcomeTone.NEUTRAL) {
        val formatted = if (text is String && text.startsWith("{") && text.contains("\"groups\"")) {
            ResultSpans.ofResult(text)
        } else if (text is String) {
            val cor = when (tone) {
                OutcomeTone.FAILURE -> FAILURE_TEXT
                OutcomeTone.PARTIAL -> PARTIAL_TEXT
                else -> TEXT
            }
            panelResultView.setTextColor(cor)
            historyResultView.setTextColor(cor)
            resultFlash.setTextColor(cor)
            ResultSpans.ofLine(text)
        } else {
            text
        }
        panelResultView.text = formatted
        historyResultView.text = formatted
        resultFlash.text = formatted
        // Com o painel aberto (rolagem por chips/digitada), o resultado
        // aparece nele mesmo. Pelo atalho do fan: flash compacto que some
        // sozinho — NAO abre cartao nenhum.
        if (mode != Mode.PANEL) setMode(Mode.RESULT)
    }

    /** Anexa uma linha de atividade da sala (rolagens, nossas e dos outros).
     *  `action` = o que rolar de novo, se der pra salvar a partir dali. */
    fun addActivityLine(line: String, action: LastRoll.Action? = null) {
        history.addLast(HistoryEntry(line, action))
        while (history.size > MAX_HISTORY) history.removeFirst()
        val recent = history.toList().takeLast(MAX_ACTIVITY_LINES)
        val ssb = SpannableStringBuilder()
        for (i in recent.indices) {
            ssb.append(ResultSpans.ofLine(recent[i].line))
            if (i < recent.size - 1) ssb.append("\n")
        }
        activityView.text = ssb
        if (mode == Mode.HISTORY) renderHistory()
    }

    // Guardados aqui pra fitToScreen poder reposicionar a janela ao abrir um
    // cartao alto — a mesma referencia que bindDrag recebe do OverlayService.
    private var windowManager: WindowManager? = null
    private var windowParams: WindowManager.LayoutParams? = null

    /** Arrasto da bolha e dos cabecalhos, com snap na borda ao soltar. */
    @SuppressLint("ClickableViewAccessibility")
    fun bindDrag(windowManager: WindowManager, params: WindowManager.LayoutParams) {
        this.windowManager = windowManager
        this.windowParams = params
        val listener = DragTouchListener(windowManager, params)
        // So a bolha fecha no X e abre as configuracoes ao segurar: cabecalho
        // de cartao aberto e arrastado pra ler o que esta embaixo.
        bubble.setOnTouchListener(DragTouchListener(windowManager, params, isBubble = true))
        dragHandle.setOnTouchListener(listener)
        historyDragHandle.setOnTouchListener(listener)
        macrosTitle.setOnTouchListener(listener)
        tray.dragHandle.setOnTouchListener(listener)
    }

    /**
     * Teto de altura do cartao (deixando uma margem) + reposiciona a
     * janela pra caber inteira na tela ATUAL.
     *
     * Sem isto, um cartao WRAP_CONTENT que cabia sobrando em retrato passa
     * da borda em paisagem (tela bem mais baixa) — e como a janela e
     * ancorada TOP|START num x/y que nao muda sozinho, o que passasse da
     * borda ficava cortado, sem rolar e sem reposicionar.
     *
     * `root.post`: a nova visibilidade/maxHeightPx so refletem em
     * `root.height` depois do proximo layout, que ainda nao rodou no
     * ponto em que setMode chama isto.
     */
    private fun fitToScreen(scroll: MaxHeightScrollView) {
        val metrics = root.resources.displayMetrics
        val margin = 32.dp()
        scroll.maxHeightPx = (metrics.heightPixels - margin).coerceAtLeast(120.dp())
        root.post { keepOnScreen(clampX = true) }
    }

    /** O resultado e mais largo que a bolha e estica a janela. Com ela na
     *  borda direita, a bolha (alinhada ao inicio) pulava pra esquerda
     *  enquanto o resultado aparecia, e voltava sozinha depois. */
    private fun alignBubble(besideResult: Boolean) {
        val params = windowParams ?: return
        val onRight = params.x > root.resources.displayMetrics.widthPixels / 2
        val side = if (besideResult && onRight) Gravity.END else Gravity.START
        bubble.layoutParams = (bubble.layoutParams as FrameLayout.LayoutParams).apply {
            gravity = Gravity.TOP or side
        }
    }

    /** Celular deitado: cinco mini-bolhas com o respiro normal passam da
     *  altura das telas mais baixas, e a ultima saia cortada. */
    private fun spaceFan() {
        val metrics = root.resources.displayMetrics
        val gap = (if (metrics.heightPixels / metrics.density < SHORT_SCREEN_DP) 2 else 5).dp()
        for (i in 0 until fan.childCount) {
            val child = fan.getChildAt(i)
            (child.layoutParams as LinearLayout.LayoutParams).apply {
                topMargin = gap
                bottomMargin = gap
            }
        }
        fan.requestLayout()
    }

    /** Traz a janela pra dentro da tela com o tamanho que ela tem AGORA.
     *  O fan passa `clampX = false`: ele tem a largura da bolha, e mexer no
     *  X dela so a faria pular da borda. */
    private fun keepOnScreen(clampX: Boolean) {
        val wm = windowManager ?: return
        val params = windowParams ?: return
        val metrics = root.resources.displayMetrics
        val width = root.width
        val height = root.height
        if (width <= 0 || height <= 0) return
        val maxX = (metrics.widthPixels - width).coerceAtLeast(0)
        val maxY = (metrics.heightPixels - height).coerceAtLeast(0)
        val clampedX = if (clampX) params.x.coerceIn(0, maxX) else params.x
        val clampedY = params.y.coerceIn(0, maxY)
        if (clampedX != params.x || clampedY != params.y) {
            params.x = clampedX
            params.y = clampedY
            wm.updateViewLayout(root, params)
        }
    }

    /**
     * Abrir um cartao pode empurrar a janela pra ele caber (keepOnScreen).
     * Sem guardar de onde ela saiu, a bolha recolhida ficava onde o CARTAO
     * coube: encostada na direita ou embaixo, a cada abrir e fechar ela
     * aparecia mais pro meio da tela, por cima do que a pessoa esta lendo.
     */
    private var bubbleHome: Pair<Int, Int>? = null

    private fun rememberOrRestoreBubble(from: Mode, to: Mode) {
        val wm = windowManager ?: return
        val params = windowParams ?: return
        fun small(m: Mode) = m == Mode.COLLAPSED || m == Mode.RESULT
        if (small(from) && !small(to)) {
            bubbleHome = params.x to params.y
        } else if (small(to)) {
            val (x, y) = bubbleHome ?: return
            bubbleHome = null
            if (x != params.x || y != params.y) {
                params.x = x
                params.y = y
                wm.updateViewLayout(root, params)
            }
        }
    }

    private val closeTarget = CloseTarget(context)

    /** A bolha vai sair da tela: nada agendado pode mexer nela depois, e o X
     *  nao pode ficar pra tras se ela sair no meio do arrasto. */
    fun dispose() {
        root.removeCallbacks(hideResultRunnable)
        closeTarget.hide()
    }

    private inner class DragTouchListener(
        private val windowManager: WindowManager,
        private val params: WindowManager.LayoutParams,
        private val isBubble: Boolean = false,
    ) : View.OnTouchListener {
        private var startX = 0
        private var startY = 0
        private var touchX = 0f
        private var touchY = 0f
        private var moved = false
        private var longPressed = false
        private var overClose = false
        private val longPress = Runnable {
            longPressed = true
            bubble.performLongClick()
        }

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    longPressed = false
                    overClose = false
                    if (isBubble) {
                        view.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                    }
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (longPressed) return true
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (!moved && (abs(dx) > TOUCH_SLOP_DP.dp() || abs(dy) > TOUCH_SLOP_DP.dp())) {
                        moved = true
                        view.removeCallbacks(longPress)
                        if (isBubble) closeTarget.show(windowManager)
                    }
                    if (moved) {
                        overClose = closeTarget.track(event.rawX, event.rawY)
                        params.x = startX + dx
                        params.y = startY + dy
                        windowManager.updateViewLayout(root, params)
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val released = event.actionMasked == MotionEvent.ACTION_UP
                    view.removeCallbacks(longPress)
                    closeTarget.hide()
                    when {
                        longPressed -> {}
                        moved && overClose && released -> onDroppedOnClose?.invoke()
                        moved -> snapToEdge()
                        released -> view.performClick()
                    }
                    return true
                }
            }
            return false
        }

        // Ancora na borda mais proxima (spec: "ancoravel na borda").
        private fun snapToEdge() {
            val screenWidth = root.resources.displayMetrics.widthPixels
            val bolha = 56.dp() + root.paddingLeft + root.paddingRight
            // Com o resultado ao lado, a janela e mais larga que a bolha: por
            // ela, a bolha pararia longe da borda quando o resultado sumisse.
            val width = if (isBubble || root.width == 0) bolha else root.width
            params.x = if (params.x + width / 2 < screenWidth / 2) 0 else screenWidth - width
            windowManager.updateViewLayout(root, params)
            // Arrastou com um cartao aberto: a bolha volta pra borda que a
            // pessoa escolheu agora, nao pra de antes de abrir.
            if (bubbleHome != null) {
                bubbleHome = (if (params.x == 0) 0 else screenWidth - bolha) to params.y
            }
        }
    }

    companion object {
        /** Espaco pra sombra do elevation desenhar sem ser cortada. */
        const val SHADOW_PAD_DP = 12

        /** Abaixo disto o fan aperta o respiro entre as mini-bolhas. */
        private const val SHORT_SCREEN_DP = 480
        private const val MAX_ACTIVITY_LINES = 3
        private const val HISTORY_CARD_LINES = 20
        private const val MAX_HISTORY = 40

        /** Tempo do resultado na tela antes de sumir sozinho. O mesmo da
         *  placa do palco (STREAM_RESULT_MS no apps/web): um sumindo antes do
         *  outro parecia defeito. */
        private const val RESULT_FLASH_MS = 8_000L

        private const val LOOK_COLUMNS = 7
        private const val TRAY_WIDTH_DP = 316

        // Rotulos de dado dos chips ("F" = dado Fate/Fudge, "C" = Carta de baralho).
        private val DICE_KEYS = listOf("2", "3", "4", "6", "8", "10", "12", "20", "66", "100", "F", "C")
        private const val TOUCH_SLOP_DP = 8

        // Teto do stepper de cartas — o baralho padrao tem 52 (+2 curinga).
        private const val DECK_MAX_COUNT = 20
    }
}
