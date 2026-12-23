package app.meioorc.rolai

import android.Manifest
import android.app.Activity
import android.content.res.ColorStateList
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat

/**
 * Tela de configuracoes nativa e launcher do app. E aqui — e SO aqui —
 * que a permissao SYSTEM_ALERT_WINDOW e solicitada, quando o usuario liga
 * o toggle do overlay explicitamente (docs/security.md).
 *
 * Launcher nativo (e nao a TWA) de proposito: a TWA renderiza conteudo
 * web e nao teria como expor o fluxo de permissao do overlay.
 */
class SettingsActivity : Activity() {

    private lateinit var switchOverlay: Switch
    private lateinit var editRoomCode: EditText
    private lateinit var editName: EditText
    private lateinit var editNotation: EditText
    private lateinit var spinnerSystem: Spinner
    private lateinit var spinnerDice: Spinner
    private lateinit var inputsForm: LinearLayout
    private lateinit var editServer: EditText
    private lateinit var editWeb: EditText
    private lateinit var seekScale: android.widget.SeekBar
    private lateinit var txtScaleLabel: TextView
    private lateinit var txtRoomStatus: TextView
    private lateinit var spinnerQuality: Spinner
    private lateinit var spinnerTexture: Spinner
    private lateinit var spinnerMaterial: Spinner
    private lateinit var switchHarmony: Switch
    private lateinit var switchDeckJokers: Switch
    private lateinit var switchDeckRemoval: Switch
    private lateinit var switchDeckAuto: Switch
    /** Alvo da paleta: qual das tres cores do dado ela esta mudando. */
    private enum class ColorTarget { BODY, NUMBER, OUTLINE }

    private var colorTarget = ColorTarget.BODY

    private var activeDiceSlot = "1"

    /** Sala, sistema e campos como esta tela os viu por ultimo no prefs: a
     *  bolha tambem os muda, com esta tela aberta na frente ou atras. */
    private var known: Triple<String, String, String>? = null
    private var adopting = false
    private var slot1Style = RolaiSettings.PRESET_STYLES["esmeralda"]!!
    private var slot2Style = RolaiSettings.PRESET_STYLES["sangue"]!!
    private var slot3Style = RolaiSettings.PRESET_STYLES["gelo"]!!

    // Cores escolhidas nas paletas (hex "#rrggbb").
    private var colorBody = RolaiSettings.DEFAULT_BODY
    private var colorNumber = RolaiSettings.DEFAULT_NUMBER
    private var colorOutline = RolaiSettings.DEFAULT_OUTLINE

    // Ids de sistema na ordem do spinner; indice 0 = notacao livre ("").
    // Numa posicao de familia (Infaernum), o valor muda em runtime pro
    // member escolhido no spinner "Modo" — ver renderInputsForm.
    private var systemIds = mutableListOf("")
    /** Container dos campos do member ativo — ver renderInputsForm. */
    private var memberFields: LinearLayout? = null
    private lateinit var headerValues: View

    // Spec dos inputs de cada sistema (indice 0 = notacao livre, sem input).
    private var systemInfos = mutableListOf<SystemInfo?>(null)
    // Todo SystemInfo do systems.json, por id — usado pra resolver qual
    // member de uma familia esta ativo (o spinner principal so guarda o
    // info do PRIMEIRO member; os outros vem daqui).
    private var systemInfoById = mapOf<String, SystemInfo>()
    // Posicao no spinner principal -> familia, so pras posicoes que sao
    // familia (Infaernum). As demais nao entram no mapa.
    private var familyAtPosition = mutableMapOf<Int, ProfileFamily>()
    // Views do formulario gerado, por id de input — lidas no saveFromViews.
    private val inputViews = mutableMapOf<String, View>()

    // Guarda contra o listener do switch disparar em setChecked programatico.
    private var updatingSwitch = false
    // Idem pro spinner de preset: so aplica preset quando veio de toque.
    private var presetTocado = false
    // O usuario ligou o toggle e foi mandado pra tela de permissao do
    // sistema; ao voltar (onResume) com a permissao concedida, ativa.
    private var pendingOverlayEnable = false

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        // Edge-to-edge e forcado a partir do targetSdk 35: a janela nao
        // redimensiona mais sozinha pro teclado (o adjustResize do manifest
        // vira inset, nao resize). Sem isto o teclado cobre o campo sendo
        // editado. Tem que ser MARGEM (padding so cria espaco morto no fim
        // do scroll — o viewport continua atras do teclado); a margem muda
        // o tamanho de verdade, e o onSizeChanged do ScrollView rola o
        // campo focado pra cima do teclado.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(
            findViewById(R.id.settings_scroller),
        ) { view, insets ->
            val ime = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime())
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, 0)
            val lp = view.layoutParams as android.view.ViewGroup.MarginLayoutParams
            lp.bottomMargin = maxOf(ime.bottom, bars.bottom)
            view.layoutParams = lp
            insets
        }

        switchOverlay = findViewById(R.id.switch_overlay)
        editRoomCode = findViewById(R.id.edit_room_code)
        findViewById<Button>(R.id.button_create_room).setOnClickListener(::createRoom)
        findViewById<Button>(R.id.button_join_room).setOnClickListener { joinRoom() }
        findViewById<Button>(R.id.button_copy_room_link).setOnClickListener { copyRoomLink(obs = false) }
        findViewById<Button>(R.id.button_copy_obs_link).setOnClickListener { copyRoomLink(obs = true) }
        editName = findViewById(R.id.edit_name)
        editNotation = findViewById(R.id.edit_notation)
        spinnerSystem = findViewById(R.id.spinner_system)

        for ((slot, id) in SLOT_BUTTONS) {
            findViewById<View>(id).setOnClickListener { switchSlot(slot) }
        }
        for ((target, id) in COLOR_BUTTONS) {
            findViewById<View>(id).setOnClickListener {
                colorTarget = target
                buildPalette()
            }
        }

        spinnerDice = findViewById<Spinner>(R.id.spinner_dice).apply {
            adapter = ArrayAdapter(
                this@SettingsActivity,
                android.R.layout.simple_spinner_dropdown_item,
                RolaiSettings.DICE_PRESET_LABELS + getString(R.string.preset_custom),
            )
        }
        txtScaleLabel = findViewById(R.id.txt_scale_label)
        txtRoomStatus = findViewById(R.id.txt_room_status)
        seekScale = findViewById<android.widget.SeekBar>(R.id.seek_scale).apply {
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    bar: android.widget.SeekBar?,
                    value: Int,
                    fromUser: Boolean,
                ) = updateScaleLabel(value)

                override fun onStartTrackingTouch(bar: android.widget.SeekBar?) = Unit

                // Salvar ao SOLTAR (nao a cada pixel): arrastar nao gravava
                // nada, entao mudar o tamanho so tinha efeito depois de
                // religar o botao flutuante. O servico ja tem debounce.
                override fun onStopTrackingTouch(bar: android.widget.SeekBar?) = saveFromViews()
            })
        }
        spinnerTexture = findViewById<Spinner>(R.id.spinner_texture).apply {
            adapter = ArrayAdapter(
                this@SettingsActivity,
                android.R.layout.simple_spinner_dropdown_item,
                RolaiSettings.TEXTURE_LABELS,
            )
        }
        spinnerMaterial = findViewById<Spinner>(R.id.spinner_material).apply {
            adapter = ArrayAdapter(
                this@SettingsActivity,
                android.R.layout.simple_spinner_dropdown_item,
                RolaiSettings.MATERIAL_LABELS,
            )
        }
        switchHarmony = findViewById<Switch>(R.id.switch_harmony).apply {
            setOnCheckedChangeListener { _, checked ->
                if (!checked) return@setOnCheckedChangeListener
                colorNumber = DiceHarmony.numberFor(colorBody)
                colorOutline = DiceHarmony.outlineFor(colorBody)
                saveFromViews()
                buildPalette()
            }
        }
        spinnerQuality = findViewById<Spinner>(R.id.spinner_quality).apply {
            adapter = ArrayAdapter(
                this@SettingsActivity,
                android.R.layout.simple_spinner_dropdown_item,
                RolaiSettings.QUALITY_LABELS,
            )
        }
        switchDeckJokers = findViewById<Switch>(R.id.switch_deck_jokers).apply {
            setOnCheckedChangeListener { _, _ -> saveFromViews() }
        }
        switchDeckRemoval = findViewById<Switch>(R.id.switch_deck_removal).apply {
            setOnCheckedChangeListener { _, _ -> saveFromViews() }
        }
        switchDeckAuto = findViewById<Switch>(R.id.switch_deck_auto).apply {
            setOnCheckedChangeListener { _, _ -> saveFromViews() }
        }
        inputsForm = findViewById(R.id.inputs_form)
        memberFields = findViewById(R.id.group_values)
        headerValues = findViewById(R.id.header_values)
        editServer = findViewById(R.id.edit_server)
        editWeb = findViewById(R.id.edit_web)

        findViewById<Button>(R.id.btn_open_twa).setOnClickListener {
            startActivity(TwaActivity.intentFor(this))
        }

        setupCollapsibleSections()
        showVersion()

        // Girar a tela volta sempre pro dado 1, mas o Android devolvia a estes
        // seletores a escolha do dado 2 ou 3, que era salva em cima da do 1.
        for (spinner in listOf(spinnerDice, spinnerTexture, spinnerMaterial)) {
            spinner.isSaveEnabled = false
        }
        loadSystemsFromAssets()
        loadIntoViews(RolaiSettings.load(this))

        findViewById<Switch>(R.id.switch_tray).apply {
            isChecked = RolaiSettings.isTrayEnabled(this@SettingsActivity)
            setOnCheckedChangeListener { _, checked ->
                RolaiSettings.setTrayEnabled(this@SettingsActivity, checked)
            }
        }
        switchOverlay.setOnCheckedChangeListener { _, isChecked ->
            if (updatingSwitch) return@setOnCheckedChangeListener
            if (isChecked) enableOverlay() else disableOverlay()
        }
        val saveOnChange = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) =
                saveFromViews()

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        spinnerTexture.onItemSelectedListener = saveOnChange
        spinnerMaterial.onItemSelectedListener = saveOnChange
        // Faltava: trocar a qualidade do 3D so valia depois de sair da tela.
        spinnerQuality.onItemSelectedListener = saveOnChange

        // Campo de texto salva ao PERDER O FOCO. Antes so o onPause salvava,
        // entao digitar o codigo da sala (ou apelido, notacao, servidor) e
        // continuar na tela nao aplicava nada — a mesma classe de bug do
        // slider de tamanho. Por toque em vez de por tecla: o servico tem
        // debounce, mas nao ha motivo de gravar a cada letra.
        val saveOnBlur = View.OnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) saveFromViews()
        }
        for (campo in listOf(editRoomCode, editName, editNotation, editServer, editWeb)) {
            campo.onFocusChangeListener = saveOnBlur
        }
        // O AdapterView dispara onItemSelected sozinho depois do primeiro
        // layout, INCLUSIVE pra selecao feita em codigo — e o disparo roda
        // depois do listener ja estar instalado, entao atribuir o listener
        // "depois do setSelection" nao protege nada. Mesma familia do
        // updatingSwitch aqui em cima.
        //
        // Nos outros spinners isso so re-salvava o mesmo valor. Neste nao: o
        // listener APLICA UM PRESET, e preset sobrescreve as tres cores. O
        // efeito era a cor escolhida a mao ser apagada toda vez que a tela
        // abria, voltando pra do preset salvo — quase sempre o esmeralda,
        // dai "escolho claro e sai escuro".
        //
        // So conta como escolha o que veio de TOQUE.
        spinnerDice.setOnTouchListener { _, _ ->
            presetTocado = true
            false // nao consome: o spinner continua abrindo normalmente
        }
        spinnerDice.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (!presetTocado) return
                presetTocado = false
                // "Personalizado" descreve, nao aplica nada.
                if (pos >= RolaiSettings.DICE_PRESET_IDS.size) return
                // Trocar de preset reescreve as cores (o preset E um atalho).
                applyPreset(RolaiSettings.DICE_PRESET_IDS[pos])
                saveFromViews()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        spinnerSystem.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                // Trocar de sistema remonta os campos (a CD do d20 nao
                // existe no PbtA). Os valores salvos do sistema anterior
                // ficam no prefs ate a proxima gravacao.
                renderInputsForm(position, RolaiSettings.load(this@SettingsActivity).inputsJson)
                saveFromViews()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private val statusHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val statusTicker = object : Runnable {
        override fun run() {
            adoptBubbleChanges()
            renderRoomStatus()
            // A bolha se desliga sozinha (X, ou "fechar" no painel) com esta
            // tela na frente ou atras: a chave ficava dizendo "ligado".
            val ligado = RolaiSettings.isOverlayEnabled(this@SettingsActivity)
            if (!pendingOverlayEnable && switchOverlay.isChecked != ligado) setSwitchChecked(ligado)
            statusHandler.postDelayed(this, 1500)
        }
    }

    /**
     * Estado da conexao em texto. Quem sabe de verdade e o servico (ele tem o
     * WebSocket), entao a tela so reflete o que ele publicou. Sem overlay
     * ligado nao ha conexao nenhuma — e importante dizer isso em vez de
     * deixar em branco, que era o que fazia o "Criar sala" parecer quebrado.
     */
    private fun renderRoomStatus() {
        // A decisao mora em RoomStatusChip (pura, testada); aqui fica so
        // traduzir tom em cor e pintar.
        val chip = RoomStatusChip.de(
            overlayLigado = RolaiSettings.isOverlayEnabled(this),
            codigo = editRoomCode.text.toString().trim(),
            estado = OverlayService.roomState,
            statusDoServico = OverlayService.roomStatus,
        )
        val cor = when (chip.tom) {
            RoomStatusChip.Tom.NEUTRO -> 0xFF9AA6B2.toInt()
            RoomStatusChip.Tom.ESPERA -> 0xFFE5C07B.toInt()
            RoomStatusChip.Tom.CONECTADO -> 0xFF25C48F.toInt()
            RoomStatusChip.Tom.PROBLEMA -> 0xFFE06C75.toInt()
        }
        val texto = android.text.SpannableString("${chip.rotulo} · ${chip.detalhe}")
        val fim = chip.rotulo.length
        val flag = android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        texto.setSpan(android.text.style.ForegroundColorSpan(cor), 0, fim, flag)
        texto.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, fim, flag)
        // O ticker chama isto a cada 1,5s; so repinta quando muda, senao o
        // leitor de tela anuncia o mesmo texto sem parar.
        if (txtRoomStatus.text.toString() != texto.toString()) txtRoomStatus.text = texto
    }

    override fun onResume() {
        super.onResume()
        adoptBubbleChanges()
        renderSummaries()
        statusHandler.post(statusTicker)
        checkForUpdate()
        if (pendingOverlayEnable && Settings.canDrawOverlays(this)) {
            pendingOverlayEnable = false
            enableOverlay()
        } else if (pendingOverlayEnable) {
            // Voltou sem conceder: desiste e reflete isso no toggle.
            pendingOverlayEnable = false
            setSwitchChecked(false)
        }
        // Permissao revogada por fora com o overlay ligado: desliga.
        if (RolaiSettings.isOverlayEnabled(this) && !Settings.canDrawOverlays(this)) {
            RolaiSettings.setOverlayEnabled(this, false)
            setSwitchChecked(false)
        } else if (RolaiSettings.isOverlayEnabled(this) && Settings.canDrawOverlays(this)) {
            enableOverlay()
        }
    }

    override fun onPause() {
        super.onPause()
        statusHandler.removeCallbacks(statusTicker)
        saveFromViews()
    }

    // ---------- overlay ----------

    /**
     * Versao instalada na tela. Nao muda enquanto o app estiver aberto, entao
     * basta uma vez, no onCreate.
     */
    private fun showVersion() {
        findViewById<TextView>(R.id.txt_version).text =
            getString(R.string.version_installed, BuildConfig.VERSION_NAME)
        findViewById<TextView>(R.id.txt_changelog).text = Changelog.formatted()
    }

    /**
     * Consulta se ha versao nova, a CADA vez que esta tela aparece.
     *
     * Ficava so no onCreate, e voltar pra tela com a Activity ainda viva nao
     * reconsultava nada: era preciso fechar o app e abrir de novo pra
     * descobrir que tinha versao nova. Esta tela e o launcher — e aqui que a
     * pessoa passa, entao e aqui que se pergunta.
     *
     * O UpdateCheck entrega o resultado em cache na hora e so vai a rede
     * respeitando o proprio intervalo minimo (a API publica do GitHub limita
     * por IP, e IP de celular costuma ser compartilhado com muita gente pela
     * operadora — insistir nao ajudaria ninguem).
     */
    private fun checkForUpdate() {
        val aviso = findViewById<TextView>(R.id.txt_update)
        UpdateCheck.check { release ->
            if (isFinishing || isDestroyed) return@check
            aviso.text = getString(R.string.version_update_available, release.version)
            aviso.visibility = View.VISIBLE
            aviso.setOnClickListener {
                // Abre a pagina da Release; quem baixa e instala e a pessoa.
                // Baixar o APK aqui exigiria REQUEST_INSTALL_PACKAGES.
                runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.pageUrl)))
                }.onFailure {
                    Toast.makeText(this, R.string.version_update_available, Toast.LENGTH_SHORT)
                        .show()
                }
            }
        }
    }

    private fun enableOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            // UNICO ponto do app que pede SYSTEM_ALERT_WINDOW — acao
            // explicita do usuario no toggle (docs/security.md).
            pendingOverlayEnable = true
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName"),
                ),
            )
            return
        }
        // Notificacao persistente do foreground service precisa de
        // POST_NOTIFICATIONS em runtime na API 33+ (sem ela o service
        // sobe, mas a notificacao nao aparece na gaveta).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        }
        renderSummaries()
        saveFromViews()
        RolaiSettings.setOverlayEnabled(this, true)
        setSwitchChecked(true)
        ContextCompat.startForegroundService(
            this,
            Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_START),
        )
    }

    private fun disableOverlay() {
        RolaiSettings.setOverlayEnabled(this, false)
        stopService(Intent(this, OverlayService::class.java))
    }

    private fun setSwitchChecked(checked: Boolean) {
        updatingSwitch = true
        switchOverlay.isChecked = checked
        updatingSwitch = false
    }

    // ---------- preferencias ----------

    /**
     * Posicao do sistema salvo no spinner principal, aplicando a troca de
     * member ativo quando o salvo e um modo de familia.
     *
     * A decisao mora em SystemSpinner (pura, testada); aqui fica so a
     * mutacao das listas do spinner, que e o que exige a Activity.
     */
    private fun resolveSystemIndex(system: String): Int {
        val r = SystemSpinner.resolve(system, systemIds, familyAtPosition, systemInfoById)
        val member = r.activeMember
        if (member != null) {
            // `systemIds`/`systemInfos` sao mutaveis de proposito: o spinner
            // "Modo" le dali qual member marcar.
            systemIds[r.position] = member.system
            systemInfos[r.position] = member
        }
        return r.position
    }

    private fun getActiveSlotStyle(): DiceSlotStyle = when (activeDiceSlot) {
        "2" -> slot2Style
        "3" -> slot3Style
        else -> slot1Style
    }

    private fun setActiveSlotStyle(style: DiceSlotStyle) {
        when (activeDiceSlot) {
            "2" -> slot2Style = style
            "3" -> slot3Style = style
            else -> slot1Style = style
        }
    }

    private fun saveCurrentSlotFromControls() {
        // Em "Personalizado" fica o id anterior: o formato salvo so conhece
        // presets, e quem pinta o dado sao as cores, nao o id.
        val preset = RolaiSettings.DICE_PRESET_IDS.getOrNull(spinnerDice.selectedItemPosition)
            ?: getActiveSlotStyle().preset
        val texture = RolaiSettings.TEXTURE_IDS[
            spinnerTexture.selectedItemPosition.coerceIn(0, RolaiSettings.TEXTURE_IDS.size - 1)
        ]
        val material = RolaiSettings.MATERIAL_IDS[
            spinnerMaterial.selectedItemPosition.coerceIn(0, RolaiSettings.MATERIAL_IDS.size - 1)
        ]
        val style = DiceSlotStyle(
            body = colorBody,
            number = colorNumber,
            outline = colorOutline,
            texture = texture,
            material = material,
            preset = preset,
        )
        setActiveSlotStyle(style)
    }

    private fun loadSlotIntoControls(style: DiceSlotStyle) {
        colorBody = style.body
        colorNumber = style.number
        colorOutline = style.outline
        // Selecao feita em codigo tambem dispara o listener: sem baixar esta
        // guarda, trocar de dado depois de escolher um estilo reaplicava o
        // preset por cima das cores escolhidas a mao naquele dado.
        presetTocado = false
        spinnerTexture.setSelection(
            RolaiSettings.TEXTURE_IDS.indexOf(style.texture).coerceAtLeast(0)
        )
        spinnerMaterial.setSelection(
            RolaiSettings.MATERIAL_IDS.indexOf(style.material).coerceAtLeast(0)
        )
        buildPalette()
        renderDice()
        syncPresetSpinner()
    }

    /** O estilo diz o que o dado E: cor mudada a mao vira "Personalizado". */
    private fun syncPresetSpinner() {
        val id = RolaiSettings.matchingPreset(getActiveSlotStyle())
        val posicao = if (id == null) RolaiSettings.DICE_PRESET_IDS.size
        else RolaiSettings.DICE_PRESET_IDS.indexOf(id)
        if (spinnerDice.selectedItemPosition != posicao) spinnerDice.setSelection(posicao)
    }

    private fun switchSlot(slot: String) {
        if (activeDiceSlot == slot) return
        saveCurrentSlotFromControls()
        activeDiceSlot = slot
        loadSlotIntoControls(getActiveSlotStyle())
        saveFromViews()
    }

    private fun sharedWithBubble(s: RolaiSettings) = Triple(s.roomCode, s.system, s.inputsJson)

    /** A bolha mudou o sistema ou saiu da sala: a tela acompanha, senao o
     *  proximo salvar daqui desfaria o que foi feito la. */
    private fun adoptBubbleChanges() {
        val settings = RolaiSettings.load(this)
        val now = sharedWithBubble(settings)
        val before = known
        if (now == before) return
        known = now
        adopting = true
        if (now.first != before?.first) editRoomCode.setText(now.first)
        if (now.second != before?.second || now.third != before.third) {
            val index = resolveSystemIndex(settings.system)
            spinnerSystem.setSelection(index)
            renderInputsForm(index, settings.inputsJson)
        }
        adopting = false
        renderSummaries()
    }

    private fun loadIntoViews(settings: RolaiSettings) {
        known = sharedWithBubble(settings)
        editRoomCode.setText(settings.roomCode)
        editName.setText(settings.playerName)
        editNotation.setText(settings.notation)
        editServer.setText(settings.wsBaseUrl)
        editWeb.setText(settings.webBaseUrl)
        val systemIndex = resolveSystemIndex(settings.system)
        spinnerSystem.setSelection(systemIndex)
        renderInputsForm(systemIndex, settings.inputsJson)

        slot1Style = settings.slotStyle("1")
        slot2Style = settings.slotStyle("2")
        slot3Style = settings.slotStyle("3")
        activeDiceSlot = "1"
        loadSlotIntoControls(slot1Style)

        seekScale.progress = settings.diceScalePercent
        updateScaleLabel(settings.diceScalePercent)
        spinnerQuality.setSelection(
            RolaiSettings.QUALITY_IDS.indexOf(settings.quality).coerceAtLeast(0),
        )
        switchDeckJokers.isChecked = settings.deckIncludeJokers
        switchDeckRemoval.isChecked = settings.deckRemovalMode == "returns"
        switchDeckAuto.isChecked = settings.deckAutoReshuffle
        setSwitchChecked(RolaiSettings.isOverlayEnabled(this))
    }

    /**
     * Cria a sala no backend e joga o codigo no campo. Sem isto o app so
     * conseguia ENTRAR numa sala criada na web — comecar uma mesa exigia um
     * navegador aberto.
     */
    /**
     * Entra na sala digitada. Espelha o "Entrar" da web, com a diferenca que
     * aqui quem mantem a conexao e o OverlayService — sem o botao flutuante
     * ligado nao ha o que conectar, e dizer isso e melhor que fingir que
     * conectou.
     */
    /**
     * Le o campo de sala e resolve link colado (o "Copiar link"/"Copiar
     * link pro OBS" da web copia a URL inteira, nao so o codigo) pro codigo
     * puro — reescreve o campo pra pessoa VER que simplificou, nao so
     * aceitar por baixo dos panos.
     */
    private fun resolveRoomCodeInput(): String {
        val raw = editRoomCode.text.toString()
        val resolved = RolaiSettings.extractRoomCode(raw)
        if (resolved != raw.trim()) editRoomCode.setText(resolved)
        return resolved
    }

    /**
     * Copia o link da sala (normal ou pra Browser Source do OBS) pra area
     * de transferencia — mesmo par de botoes que a web tem em Sala
     * (RoomPanel.tsx). Sem isto o unico jeito de levar a sala do celular
     * pra outro aparelho era ditar o codigo em voz alta.
     */
    private fun copyRoomLink(obs: Boolean) {
        val codigo = resolveRoomCodeInput()
        if (!RolaiSettings.isValidRoomCode(codigo)) {
            toast(getString(R.string.copy_link_needs_room))
            return
        }
        val webBase = editWeb.text.toString().trim().ifEmpty { RolaiSettings.DEFAULT_WEB_BASE_URL }
        val link = if (obs) {
            RolaiSettings.roomObsShareUrl(webBase, codigo, seekScale.progress)
        } else {
            RolaiSettings.roomShareUrl(webBase, codigo)
        }
        val clipboard =
            getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("rolai room link", link))
        toast(getString(R.string.copy_link_done))
    }

    private fun joinRoom() {
        val codigo = resolveRoomCodeInput()
        val problema = RolaiSettings.customCodeIssue(codigo)
        // Codigo curto pode ser sala EXISTENTE criada pelo backend (8 chars
        // do CSPRNG): so barra o que nem como codigo serve.
        if (!RolaiSettings.isValidRoomCode(codigo)) {
            toast(problema ?: "código de sala inválido")
            return
        }
        saveFromViews()
        if (!RolaiSettings.isOverlayEnabled(this)) {
            toast(getString(R.string.room_needs_overlay))
            renderRoomStatus()
            return
        }
        // Codigo abaixo do piso so funciona se a sala JA existir: o backend
        // se recusa a cria-la (docs/security.md). Avisar antes evita o
        // "tentei e nao deu nada" — a pessoa entende o que esperar.
        if (problema != null) {
            toast(getString(R.string.room_joining_weak, codigo, problema))
        } else {
            toast(getString(R.string.room_joining, codigo))
        }
        // Forca a reconexao: o RELOAD normal so age quando algo mudou, entao
        // tentar de novo na MESMA sala (depois de uma falha, por exemplo) nao
        // faria nada.
        OverlayService.requestReconnect(this)
        renderRoomStatus()
    }

    private fun toast(mensagem: String) {
        Toast.makeText(this, mensagem, Toast.LENGTH_LONG).show()
    }

    /**
     * Liga o clique de cada cabecalho de secao ao grupo logo abaixo dele —
     * a tela cresceu campo a campo ao longo de varias specs e virou rolagem
     * longa demais pra quem so quer entrar numa sala. Estado (expandido ou
     * nao) sobrevive a reabertura da tela, guardado por chave propria.
     *
     * "Botao flutuante" fica de fora de proposito: e o interruptor mestre,
     * nao tem cabecalho clicavel nem grupo (ver activity_settings.xml) —
     * sempre visivel.
     */
    private fun setupCollapsibleSections() {
        findViewById<View>(R.id.button_macros_copy).setOnClickListener { copyMacros() }
        findViewById<View>(R.id.button_macros_paste).setOnClickListener { pasteMacros() }
        val prefs = getSharedPreferences(COLLAPSE_PREFS_NAME, MODE_PRIVATE)
        setupCollapsible(
            prefs, "quickroll", R.id.header_quickroll, R.id.chevron_quickroll, R.id.group_quickroll,
        )
        setupCollapsible(
            prefs, "macros", R.id.header_macros, R.id.chevron_macros, R.id.group_macros,
        )
        setupCollapsible(
            prefs, "deck", R.id.header_deck, R.id.chevron_deck, R.id.group_deck,
        )
        setupCollapsible(
            prefs, "appearance", R.id.header_appearance, R.id.chevron_appearance, R.id.group_appearance,
        )
        setupCollapsible(
            prefs, "quality", R.id.header_quality, R.id.chevron_quality, R.id.group_quality,
        )
        setupCollapsible(prefs, "room", R.id.header_room, R.id.chevron_room, R.id.group_room)
        setupCollapsible(prefs, "about", R.id.header_about, R.id.chevron_about, R.id.group_about)
        setupCollapsible(
            prefs, "advanced", R.id.header_advanced, R.id.chevron_advanced, R.id.group_advanced,
        )
        // Valores do sistema: nasce recolhido como todo mundo, e quem rola
        // de dentro de outro app nem precisa abrir (o painel flutuante tem
        // os mesmos campos, editando o MESMO inputsJson).
        setupCollapsible(
            prefs, "values", R.id.header_values, R.id.chevron_values, R.id.group_values,
        )
    }

    private fun setupCollapsible(
        prefs: android.content.SharedPreferences,
        key: String,
        headerId: Int,
        chevronId: Int,
        groupId: Int,
    ) {
        val header = findViewById<View>(headerId)
        val chevron = findViewById<View>(chevronId)
        val group = findViewById<View>(groupId)
        fun render(expanded: Boolean) {
            group.visibility = if (expanded) View.VISIBLE else View.GONE
            chevron.animate().rotation(if (expanded) 180f else 0f).setDuration(150).start()
            header.stateDescription(getString(if (expanded) R.string.section_open else R.string.section_closed))
        }
        // Default COLAPSADO em todo mundo: a tela nasce enxuta, so os
        // cabecalhos (mais o interruptor mestre, que nao colapsa).
        render(prefs.getBoolean(key, false))
        header.setOnClickListener {
            val expandindo = group.visibility != View.VISIBLE
            prefs.edit().putBoolean(key, expandindo).apply()
            render(expandindo)
        }
    }

    private fun View.stateDescription(texto: String) =
        androidx.core.view.ViewCompat.setStateDescription(this, texto)

    // ---------- resumo de cada secao ----------

    /**
     * Valor atual embaixo do titulo de cada cartao: responde "como esta
     * configurado?" sem abrir nada. Chamado depois de qualquer gravacao.
     */
    private fun renderSummaries() {
        fun resumo(id: Int, texto: String) {
            findViewById<TextView>(id).text = texto
        }
        val sistema = systemInfos.getOrNull(spinnerSystem.selectedItemPosition)?.label
            ?: getString(R.string.system_none)
        resumo(R.id.summary_quickroll, sistema)
        val estilo = RolaiSettings.matchingPreset(slot1Style)
            ?.let { RolaiSettings.DICE_PRESET_LABELS[RolaiSettings.DICE_PRESET_IDS.indexOf(it)] }
            ?: getString(R.string.preset_custom)
        resumo(R.id.summary_appearance, getString(R.string.summary_appearance, estilo, seekScale.progress))
        resumo(
            R.id.summary_deck,
            getString(
                if (switchDeckJokers.isChecked) R.string.summary_deck_jokers
                else R.string.summary_deck_plain,
            ) + getString(
                if (switchDeckRemoval.isChecked) R.string.summary_deck_returns
                else R.string.summary_deck_permanent,
            ),
        )
        resumo(R.id.summary_quality, spinnerQuality.selectedItem?.toString().orEmpty())
        resumo(R.id.summary_advanced, getString(R.string.summary_advanced))
        // A explicacao da permissao so interessa a quem ainda nao a deu.
        resumo(
            R.id.txt_overlay_hint,
            getString(
                if (Settings.canDrawOverlays(this)) R.string.overlay_hint_ready
                else R.string.overlay_permission_explain,
            ),
        )
        renderMacrosCount()
    }

    // ---------- rolagens salvas (specs/13-rolagens-salvas.md) ----------

    private fun renderMacrosCount() {
        val total = MacroStore.load(this).size
        findViewById<TextView>(R.id.text_macros_count).text =
            if (total == 0) getString(R.string.macros_none)
            else resources.getQuantityString(R.plurals.macros_count, total, total)
    }

    private fun copyMacros() {
        val macros = MacroStore.load(this)
        if (macros.isEmpty()) {
            toast(getString(R.string.macros_none))
            return
        }
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(
            android.content.ClipData.newPlainText("rolai macros", Macros.export(macros)),
        )
        toast(getString(R.string.macros_copied))
    }

    private fun pasteMacros() {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val texto = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        val atuais = MacroStore.load(this)
        val novas = Macros.import(atuais, texto)
        if (novas == null) {
            toast(getString(R.string.macros_paste_invalid))
            return
        }
        val entraram = novas.macros.size - atuais.size
        if (entraram == 0 && novas.left == 0) {
            toast(getString(R.string.macros_paste_nothing_new))
            return
        }
        MacroStore.save(this, novas.macros)
        renderMacrosCount()
        val importadas = resources.getQuantityString(R.plurals.macros_imported, entraram, entraram)
        toast(
            if (novas.left == 0) importadas
            else importadas + "\n" + getString(R.string.macros_paste_full, novas.left, Macros.MAX_MACROS),
        )
    }

    private fun createRoom(button: android.view.View) {
        val escolhido = resolveRoomCodeInput()
        // Campo preenchido = a sala QUE VOCE ESCOLHEU (mesmo comportamento da
        // web): o backend cria ao entrar num codigo valido inexistente, entao
        // aqui e so validar e conectar. Vazio = codigo aleatorio via REST.
        if (escolhido.isNotEmpty()) {
            val problema = RolaiSettings.customCodeIssue(escolhido)
            if (problema != null) {
                toast(problema)
                return
            }
            joinRoom()
            return
        }
        val server = editServer.text.toString().trim()
        val wsBase = if (RolaiSettings.isValidWsBaseUrl(server)) server
        else RolaiSettings.DEFAULT_WS_BASE_URL
        button.isEnabled = false
        Toast.makeText(this, R.string.create_room_working, Toast.LENGTH_SHORT).show()
        RoomCreator.create(
            wsBase,
            onSuccess = { code ->
                button.isEnabled = true
                editRoomCode.setText(code)
                saveFromViews()
                renderRoomStatus()
            },
            onError = { message ->
                button.isEnabled = true
                toast(getString(R.string.create_room_failed, message))
            },
        )
    }

    private fun saveFromViews() {
        // Trocar os campos tira o foco do que estava em edicao, e perder o
        // foco salva: no meio da troca, gravaria metade de cada.
        if (adopting) return
        adoptBubbleChanges()
        saveCurrentSlotFromControls()
        val position = spinnerSystem.selectedItemPosition.coerceIn(0, systemIds.size - 1)
        val server = editServer.text.toString().trim()
        RolaiSettings.save(
            this,
            RolaiSettings(
                roomCode = editRoomCode.text.toString(),
                playerName = editName.text.toString(),
                notation = editNotation.text.toString().ifEmpty { RolaiSettings.DEFAULT_NOTATION },
                system = systemIds[position],
                inputsJson = inputsFromForm(position),
                wsBaseUrl = if (RolaiSettings.isValidWsBaseUrl(server)) server
                else RolaiSettings.DEFAULT_WS_BASE_URL,
                webBaseUrl = editWeb.text.toString().trim()
                    .ifEmpty { RolaiSettings.DEFAULT_WEB_BASE_URL },
                // Slot 1
                dicePreset = slot1Style.preset,
                diceBody = slot1Style.body,
                diceNumber = slot1Style.number,
                diceOutline = slot1Style.outline,
                diceTexture = slot1Style.texture,
                diceMaterial = slot1Style.material,
                // Slot 2
                dice2Preset = slot2Style.preset,
                dice2Body = slot2Style.body,
                dice2Number = slot2Style.number,
                dice2Outline = slot2Style.outline,
                dice2Texture = slot2Style.texture,
                dice2Material = slot2Style.material,
                // Slot 3
                dice3Preset = slot3Style.preset,
                dice3Body = slot3Style.body,
                dice3Number = slot3Style.number,
                dice3Outline = slot3Style.outline,
                dice3Texture = slot3Style.texture,
                dice3Material = slot3Style.material,
                // Geral
                diceScalePercent = seekScale.progress,
                quality = RolaiSettings.QUALITY_IDS[
                    spinnerQuality.selectedItemPosition
                        .coerceIn(0, RolaiSettings.QUALITY_IDS.size - 1)
                ],
                deckIncludeJokers = switchDeckJokers.isChecked,
                deckRemovalMode = if (switchDeckRemoval.isChecked) "returns" else "permanent",
                deckAutoReshuffle = switchDeckAuto.isChecked,
            ),
        )
        syncPresetSpinner()
        renderDice()
        renderSummaries()
        // Toda mudanca vale na hora: sem isto so tinha efeito depois de
        // desligar e religar o botao flutuante, porque a URL do palco e o
        // handshake da sala sao montados no start do servico.
        OverlayService.notifySettingsChanged(this)
    }

    // ---------- seletor de sistema ----------

    /**
     * Le assets/headless/systems.json — gerado pelo build do bundle
     * headless (apps/web) a partir dos YAMLs versionados do rules-engine,
     * entao o seletor nunca diverge do que a WebView sabe calcular.
     */
    private fun loadSystemsFromAssets() {
        val labels = mutableListOf(getString(R.string.system_none))
        try {
            val json = assets.open("headless/systems.json").bufferedReader().use { it.readText() }
            val allInfos = ProfileForm.parseSystems(json)
            systemInfoById = allInfos.associateBy { it.system }

            data class SystemOption(
                val id: String,
                val label: String,
                val info: SystemInfo,
                val family: ProfileFamily? = null,
            )

            val options = mutableListOf<SystemOption>()
            // Sistemas soltos primeiro
            for (info in allInfos) {
                if (info.system in ProfileFamilies.memberSystemIds) continue
                options.add(SystemOption(info.system, info.label, info, null))
            }
            // Famílias de sistemas
            for (family in ProfileFamilies.ALL) {
                val first = systemInfoById[family.members.first().system] ?: continue
                options.add(SystemOption(first.system, family.label, first, family))
            }

            val collator = java.text.Collator.getInstance(java.util.Locale("pt", "BR"))
            options.sortWith { a, b -> collator.compare(a.label, b.label) }

            for (opt in options) {
                if (opt.family != null) {
                    familyAtPosition[systemIds.size] = opt.family
                }
                systemIds.add(opt.id)
                labels.add(opt.label)
                systemInfos.add(opt.info)
            }
        } catch (e: Exception) {
            // systems.json ausente/corrompido: fica so a notacao livre —
            // o overlay continua funcional pro caso mais comum.
        }
        spinnerSystem.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            labels,
        )
    }

    /** Cor que a paleta esta mudando agora. */
    private fun targetColor(): String = when (colorTarget) {
        ColorTarget.BODY -> colorBody
        ColorTarget.NUMBER -> colorNumber
        ColorTarget.OUTLINE -> colorOutline
    }

    private fun pickColor(hex: String) {
        when (colorTarget) {
            ColorTarget.BODY -> {
                colorBody = hex
                // Harmonia ligada: numero e contorno saem do corpo (ver
                // DiceHarmony) — evita o dado ilegivel de tres cores soltas.
                if (switchHarmony.isChecked) {
                    colorNumber = DiceHarmony.numberFor(hex)
                    colorOutline = DiceHarmony.outlineFor(hex)
                }
            }
            ColorTarget.NUMBER -> {
                colorNumber = hex
                switchHarmony.isChecked = false
            }
            ColorTarget.OUTLINE -> {
                colorOutline = hex
                switchHarmony.isChecked = false
            }
        }
        saveFromViews()
        buildPalette()
    }

    /**
     * Paleta sem dependencia externa: roda de cores + RolaiSettings.PALETTE em
     * grade, todas a vista. Remontada a cada escolha — e o que faz o aro de
     * "selecionada" migrar.
     */
    private fun buildPalette() {
        for ((target, id) in COLOR_BUTTONS) {
            findViewById<View>(id).isSelected = target == colorTarget
        }
        val titulo = getString(
            when (colorTarget) {
                ColorTarget.BODY -> R.string.label_color_body
                ColorTarget.NUMBER -> R.string.label_color_number
                ColorTarget.OUTLINE -> R.string.label_color_outline
            },
        )
        val roda = colorCell(
            ContextCompat.getDrawable(this, R.drawable.ic_color_wheel),
            getString(R.string.color_wheel),
            selecionada = false,
        ) { ColorWheelDialog.show(this, titulo, targetColor(), ::pickColor) }
        val cores = RolaiSettings.PALETTE.map { hex ->
            // Sem marcar a escolhida, so dava pra saber olhando a previa.
            val selecionada = hex.equals(targetColor(), ignoreCase = true)
            val bola = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(android.graphics.Color.parseColor(hex))
                setStroke(
                    (if (selecionada) 3 else 1).dpToPx(),
                    if (selecionada) android.graphics.Color.WHITE
                    else android.graphics.Color.argb(0x55, 0xFF, 0xFF, 0xFF),
                )
            }
            colorCell(bola, hex, selecionada) { pickColor(hex) }
        }

        val paleta = findViewById<LinearLayout>(R.id.palette)
        paleta.removeAllViews()
        for (linha in (listOf(roda) + cores).chunked(PALETTE_COLUMNS)) {
            val row = LinearLayout(this)
            linha.forEach { row.addView(it) }
            // Completa a ultima linha pra manter as colunas alinhadas.
            repeat(PALETTE_COLUMNS - linha.size) {
                row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            }
            paleta.addView(row)
        }
    }

    /** Bolinha de 34dp num alvo de toque maior (a celula inteira). */
    private fun colorCell(
        desenho: android.graphics.drawable.Drawable?,
        descricao: String,
        selecionada: Boolean,
        onClick: () -> Unit,
    ): View = android.widget.FrameLayout(this).apply {
        layoutParams = LinearLayout.LayoutParams(0, 46.dpToPx(), 1f)
        contentDescription = descricao
        isSelected = selecionada
        setOnClickListener { onClick() }
        val lado = 34.dpToPx()
        addView(
            View(context).apply { background = desenho },
            android.widget.FrameLayout.LayoutParams(lado, lado, android.view.Gravity.CENTER),
        )
    }

    /** Os tres dados com as cores de cada um; o ativo fica aceso. */
    private fun renderDice() {
        val estilos = mapOf("1" to slot1Style, "2" to slot2Style, "3" to slot3Style)
        for ((slot, id) in SLOT_DICE) {
            val estilo = estilos.getValue(slot)
            findViewById<TextView>(id).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 13f * resources.displayMetrics.density
                    setColor(android.graphics.Color.parseColor(estilo.body))
                    setStroke(1.dpToPx(), android.graphics.Color.argb(0x33, 0xFF, 0xFF, 0xFF))
                }
                setTextColor(android.graphics.Color.parseColor(estilo.number))
                setShadowLayer(3f, 0f, 0f, android.graphics.Color.parseColor(estilo.outline))
            }
        }
        for ((slot, id) in SLOT_BUTTONS) {
            findViewById<View>(id).isSelected = slot == activeDiceSlot
        }
    }

    private fun updateScaleLabel(percent: Int) {
        txtScaleLabel.text = getString(R.string.label_dice_scale) + " — $percent%"
    }

    /**
     * Monta os campos do sistema escolhido (CD, modificador, vantagem...).
     *
     * Antes daqui saia um EditText onde se digitava o JSON dos inputs. Alem
     * de hostil, era facil errar em silencio: JSON invalido virava "sem
     * inputs" e a CD deixava de valer sem aviso nenhum.
     *
     * Notacao livre (posicao 0) nao tem input — o formulario some inteiro.
     */
    private fun renderInputsForm(position: Int, inputsJson: String) {
        inputsForm.removeAllViews()
        inputViews.clear()
        inputsForm.visibility = View.VISIBLE
        // Os VALORES vao pra secao recolhida propria (group_values); o
        // `inputs_form` fica so com o seletor de Modo. Alem de tirar os
        // campos da frente, isso separa o que `setSelection` remonta:
        // trocar de modo dispara `onItemSelected`, e sem um container so
        // dos campos a remontagem EMPILHAVA um segundo formulario embaixo
        // do primeiro (invisivel enquanto a unica familia era o Infaernum,
        // cujos modos nao tem input; o Year Zero mostrou na hora dois
        // "Dados no pool" na tela).

        val family = familyAtPosition[position]
        if (family != null) {
            // Infaernum: um segundo spinner escolhe o MODO (Acao/Sim ou
            // Nao/Ideias) sem precisar de 3 linhas soltas no spinner
            // principal. Trocar de modo muda systemIds/systemInfos NESTA
            // posicao (mutavel) e remonta so os campos do member escolhido.
            val currentId = systemIds.getOrNull(position)
            val startIndex = family.members.indexOfFirst { it.system == currentId }.coerceAtLeast(0)
            inputsForm.addView(fieldLabel("Modo"))
            inputsForm.addView(
                Spinner(this).apply {
                    adapter = ArrayAdapter(
                        this@SettingsActivity,
                        android.R.layout.simple_spinner_dropdown_item,
                        family.members.map { it.subLabel },
                    )
                    setSelection(startIndex)
                    onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(
                            parent: AdapterView<*>?,
                            view: View?,
                            pos: Int,
                            id: Long,
                        ) {
                            val member = family.members[pos]
                            val memberInfo = systemInfoById[member.system] ?: return
                            systemIds[position] = member.system
                            systemInfos[position] = memberInfo
                            renderMemberFields(memberInfo, RolaiSettings.load(this@SettingsActivity).inputsJson)
                            saveFromViews()
                        }

                        override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                    }
                },
            )
            val info = systemInfos.getOrNull(position) ?: return
            renderMemberFields(info, inputsJson)
            return
        }

        val info = systemInfos.getOrNull(position)
        if (info == null || !info.needsForm) {
            inputsForm.visibility = View.GONE
            setValuesSectionVisible(false)
            return
        }
        renderMemberFields(info, inputsJson)
    }

    /** Campos (CD, modificador, vantagem...) de UM sistema — sem se
     *  preocupar se ele veio solto ou escolhido dentro de uma familia. */
    /** Cabecalho + conteudo da secao "Valores padrão" (o conteudo so
     *  reaparece se a secao estiver expandida — quem manda nisso e o
     *  setupCollapsible). */
    private fun setValuesSectionVisible(visible: Boolean) {
        headerValues.visibility = if (visible) View.VISIBLE else View.GONE
        if (!visible) memberFields?.visibility = View.GONE
        else if (getSharedPreferences(COLLAPSE_PREFS_NAME, MODE_PRIVATE).getBoolean("values", false)) {
            memberFields?.visibility = View.VISIBLE
        }
    }

    private fun renderMemberFields(info: SystemInfo, inputsJson: String) {
        val container = memberFields ?: inputsForm
        // Sistema sem campo nenhum (notacao livre, oraculos do Infaernum):
        // nem o cabecalho aparece — secao vazia so ocupa espaco e faz o
        // jogador tocar pra descobrir que nao ha nada dentro.
        setValuesSectionVisible(info.needsForm)
        // Trocar de modo remonta ESTES campos, e so eles (o spinner "Modo"
        // esta fora do container). Sem limpar, o formulario do modo anterior
        // continuava na tela embaixo do novo.
        container.removeAllViews()
        inputViews.clear()
        if (!info.needsForm) return
        val salvos = ProfileForm.fromJson(inputsJson)
        for (input in info.formInputs) {
            container.addView(fieldLabel(input.label))
            val view = if (input.isSelect) selectField(input, salvos[input.id])
            else numberField(input, salvos[input.id])
            inputViews[input.id] = view
            container.addView(view)
        }
    }

    private fun fieldLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(0xFF9AA6B2.toInt())
        textSize = 13f
        setPadding(0, 12.dpToPx(), 0, 6.dpToPx())
    }

    private fun numberField(input: ProfileInput, valor: String?): EditText = EditText(this).apply {
        // numberSigned: modificador negativo (-1) e comum, e o teclado
        // numerico puro nao tem o sinal.
        inputType = android.text.InputType.TYPE_CLASS_NUMBER or
            android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
        setTextColor(0xFFE8ECF0.toInt())
        setText(valor.orEmpty())
        hint = input.label
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        onFocusChangeListener = View.OnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) saveFromViews()
        }
    }

    private fun selectField(input: ProfileInput, valor: String?): Spinner = Spinner(this).apply {
        adapter = ArrayAdapter(
            this@SettingsActivity,
            android.R.layout.simple_spinner_dropdown_item,
            input.options.map { it.label },
        )
        val index = input.options.indexOfFirst { it.value == valor }.coerceAtLeast(0)
        setSelection(index)
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) =
                saveFromViews()

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    /** Le o formulario e devolve o JSON que vai pro motor. */
    private fun inputsFromForm(position: Int): String {
        val info = systemInfos.getOrNull(position) ?: return ""
        if (!info.needsForm) return ""
        val valores = mutableMapOf<String, String>()
        for (input in info.formInputs) {
            valores[input.id] = when (val view = inputViews[input.id]) {
                is EditText -> view.text.toString()
                is Spinner -> input.options.getOrNull(view.selectedItemPosition)?.value.orEmpty()
                else -> ""
            }
        }
        return ProfileForm.toJson(valores, info.formInputs)
    }

    private fun Int.dpToPx(): Int = (this * resources.displayMetrics.density).toInt()

    /**
     * Aplica um preset nas cores/textura/material. Os valores espelham
     * DICE_PRESETS de apps/web/src/settings.ts — fonte unica la; aqui e o
     * atalho pra quem nao quer escolher cor a cor.
     */
    private fun applyPreset(id: String) {
        val preset = RolaiSettings.PRESET_STYLES[id] ?: return
        colorBody = preset.body
        colorNumber = preset.number
        colorOutline = preset.outline
        spinnerTexture.setSelection(RolaiSettings.TEXTURE_IDS.indexOf(preset.texture).coerceAtLeast(0))
        spinnerMaterial.setSelection(RolaiSettings.MATERIAL_IDS.indexOf(preset.material).coerceAtLeast(0))
        saveCurrentSlotFromControls()
        buildPalette()
    }

    companion object {
        private const val REQUEST_NOTIFICATIONS = 1

        /** 7 por linha: roda + 18 cores em 3 linhas, com alvo de ~46dp. */
        private const val PALETTE_COLUMNS = 7

        private val SLOT_BUTTONS =
            mapOf("1" to R.id.btn_slot_1, "2" to R.id.btn_slot_2, "3" to R.id.btn_slot_3)
        private val SLOT_DICE =
            mapOf("1" to R.id.die_slot_1, "2" to R.id.die_slot_2, "3" to R.id.die_slot_3)
        private val COLOR_BUTTONS = mapOf(
            ColorTarget.BODY to R.id.btn_color_body,
            ColorTarget.NUMBER to R.id.btn_color_number,
            ColorTarget.OUTLINE to R.id.btn_color_outline,
        )

        // Estado expandido/colapsado de cada secao. Prefs PROPRIA (nao
        // RolaiSettings.PREFS_NAME): e preferencia de INTERFACE, nao uma
        // configuracao que afeta o comportamento do app — misturar as duas
        // inflaria RolaiSettings (e todo teste que instancia ela) por algo
        // que nao tem nada a ver com rolagem.
        private const val COLLAPSE_PREFS_NAME = "rolai_settings_ui"
    }
}
