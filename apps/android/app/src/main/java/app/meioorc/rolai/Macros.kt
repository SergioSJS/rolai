package app.meioorc.rolai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Rolagem salva ("macro") — specs/13-rolagens-salvas.md.
 *
 * O conteudo e a MESMA descricao que a mini-bolha de repetir usa
 * ([LastRoll.Action]): rolar uma salva e repetir uma acao, pelo mesmo
 * caminho, sem segundo lugar traduzindo descricao em chamada do motor.
 * `DeckDraw` nao entra — o formato e compartilhado com a web, que nao tem.
 */
data class Macro(
    val id: String,
    val name: String,
    val action: LastRoll.Action,
    val look: MacroLook = MacroLook(),
)

/**
 * Regras da lista e do formato, puras (sem Context) pra teste JVM.
 *
 * O JSON e o mesmo de `apps/web/src/macros.ts`: e o que deixa copiar as
 * rolagens de um lado e colar no outro. Mudou aqui, muda la.
 */
object Macros {
    const val MAX_MACROS = 60
    const val MAX_NAME = 32
    private const val MAX_NOTATION = 200
    private const val FORMAT_VERSION = 1

    private fun newId(): String = UUID.randomUUID().toString()

    fun cleanName(name: String): String =
        name.trim().replace(Regex("\\s+"), " ").take(MAX_NAME).trim()

    // ---------- formato ----------

    /** Texto -> rolagens. null = nao e uma lista; item invalido so some ele. */
    fun parse(text: String): List<Macro>? {
        val list = runCatching { JSONObject(text.trim()).optJSONArray("macros") }
            .getOrNull() ?: return null
        val seen = HashSet<String>()
        return (0 until list.length())
            .mapNotNull { i -> list.optJSONObject(i)?.let(::parseMacro) }
            // Id repetido faria apagar uma apagar as duas.
            .map { if (seen.add(it.id)) it else it.copy(id = newId()).also { m -> seen.add(m.id) } }
            .take(MAX_MACROS)
    }

    private fun parseMacro(json: JSONObject): Macro? {
        val name = cleanName(json.optString("name"))
        if (name.isEmpty()) return null
        val id = json.optString("id").ifEmpty { newId() }
        val system = json.optString("system")
        val notation = json.optString("notation").trim().take(MAX_NOTATION)
        val inputs = cleanInputs(json.optJSONObject("inputs"))
        val action = when (json.optString("kind")) {
            "notation" -> LastRoll.Action.Notation(notation).takeIf { notation.isNotEmpty() }
            "profile" -> LastRoll.Action.Profile(system, inputs).takeIf { system.isNotEmpty() }
            "overlay" -> LastRoll.Action.Overlay(system, notation, inputs)
                .takeIf { system.isNotEmpty() && notation.isNotEmpty() }
            else -> null
        } ?: return null
        val look = MacroLook.clean(json.optString("icon"), json.optString("color"))
        return Macro(id, name, action, look)
    }

    /**
     * Tira os campos `push_*`: sao a escrituracao do Forçar, descrevem a
     * rolagem ANTERIOR. Numa rolagem salva, fariam aparecer dano travado de
     * uma rolagem que nem existiu.
     */
    private fun cleanInputs(json: JSONObject?): String {
        val clean = JSONObject()
        json?.keys()?.forEach { key ->
            val value = json.opt(key)
            if (!key.startsWith("push_") && (value is String || value is Number)) {
                clean.put(key, value)
            }
        }
        return clean.toString()
    }

    private fun toJson(macro: Macro, withId: Boolean): JSONObject? {
        val json = JSONObject()
        if (withId) json.put("id", macro.id)
        json.put("name", macro.name)
        macro.look.icon?.let { json.put("icon", it) }
        macro.look.color?.let { json.put("color", it) }
        when (val action = macro.action) {
            is LastRoll.Action.Notation ->
                json.put("kind", "notation").put("notation", action.notation)
            is LastRoll.Action.Profile ->
                json.put("kind", "profile")
                    .put("system", action.system)
                    .put("inputs", inputsObject(action.inputsJson))
            is LastRoll.Action.Overlay ->
                json.put("kind", "overlay")
                    .put("system", action.system)
                    .put("notation", action.notation)
                    .put("inputs", inputsObject(action.inputsJson))
            is LastRoll.Action.DeckDraw -> return null
        }
        return json
    }

    private fun inputsObject(json: String): JSONObject =
        JSONObject(cleanInputs(runCatching { JSONObject(json) }.getOrNull()))

    /** Pro armazenamento deste aparelho. */
    fun serialize(macros: List<Macro>): String =
        JSONObject()
            .put("v", FORMAT_VERSION)
            .put("macros", JSONArray(macros.mapNotNull { toJson(it, withId = true) }))
            .toString()

    /** Pra levar a outro aparelho: sem id, que so vale onde foi criado. */
    fun export(macros: List<Macro>): String =
        JSONObject()
            .put("rolai", "macros")
            .put("v", FORMAT_VERSION)
            .put("macros", JSONArray(macros.mapNotNull { toJson(it, withId = false) }))
            .toString()

    /** @param left novas que nao couberam (MAX_MACROS). */
    data class Imported(val macros: List<Macro>, val left: Int)

    /** Soma as coladas as atuais, pulando as identicas. null = texto invalido. */
    fun import(current: List<Macro>, text: String): Imported? {
        val incoming = parse(text)
        if (incoming.isNullOrEmpty()) return null
        val known = current.mapTo(HashSet(), ::contentKey)
        val result = current.toMutableList()
        var left = 0
        for (macro in incoming) {
            if (!known.add(contentKey(macro))) continue
            if (result.size >= MAX_MACROS) left++ else result.add(macro.copy(id = newId()))
        }
        return Imported(result, left)
    }

    // Icone e cor ficam de fora: colar a mesma rolagem repintada nao e outra.
    private fun contentKey(macro: Macro): String =
        "${macro.name.lowercase()}|${actionKey(macro.action)}"

    /** A rolagem salva que rola isto, se houver — o nome nao importa. */
    fun find(macros: List<Macro>, action: LastRoll.Action): Macro? =
        actionKey(action).let { key -> macros.firstOrNull { actionKey(it.action) == key } }

    /**
     * Da pra guardar? Puxada de carta nao tem formato na web, e rolagem
     * FORÇADA so existe em cima da anterior: salva, viraria
     * outra rolagem com cara de ser a mesma.
     */
    fun savable(action: LastRoll.Action): Boolean = when (action) {
        is LastRoll.Action.Notation, is LastRoll.Action.Overlay -> true
        is LastRoll.Action.Profile ->
            !action.forced && ProfileForm.fromJson(action.inputsJson).keys.none { it.startsWith("push_") }
        is LastRoll.Action.DeckDraw -> false
    }

    private fun actionKey(action: LastRoll.Action): String {
        fun inputs(json: String) = ProfileForm.fromJson(json).filterValues { it.isNotEmpty() }.toSortedMap()
        return when (val a = action) {
            is LastRoll.Action.Notation -> "notation|${a.notation}"
            is LastRoll.Action.Profile -> "profile|${a.system}|${inputs(a.inputsJson)}"
            is LastRoll.Action.Overlay -> "overlay|${a.system}|${a.notation}|${inputs(a.inputsJson)}"
            is LastRoll.Action.DeckDraw -> "deck|${a.count}"
        }
    }

    // ---------- operacoes ----------

    /** null = lista cheia, nada foi salvo. */
    fun add(
        macros: List<Macro>,
        name: String,
        action: LastRoll.Action,
        look: MacroLook = MacroLook(),
    ): List<Macro>? =
        if (macros.size >= MAX_MACROS) null
        else macros + Macro(newId(), cleanName(name), action, look)

    /** Troca nome, icone, cor e conteudo mantendo a posicao na lista. */
    fun update(
        macros: List<Macro>,
        id: String,
        name: String,
        action: LastRoll.Action,
        look: MacroLook = MacroLook(),
    ): List<Macro> =
        macros.map { if (it.id == id) Macro(id, cleanName(name), action, look) else it }

    fun remove(macros: List<Macro>, id: String): List<Macro> = macros.filterNot { it.id == id }

    /** Sobe (-1) ou desce (+1); nas pontas nao faz nada. */
    fun move(macros: List<Macro>, id: String, delta: Int): List<Macro> =
        moveTo(macros, id, macros.indexOfFirst { it.id == id } + delta)

    /** Leva pra uma posicao (arrastar). Fora da lista, nao faz nada. */
    fun moveTo(macros: List<Macro>, id: String, to: Int): List<Macro> {
        val from = macros.indexOfFirst { it.id == id }
        if (from == -1 || to == from || to !in macros.indices) return macros
        return macros.toMutableList().apply { add(to, removeAt(from)) }
    }

    // ---------- rolar e mostrar ----------

    /**
     * A acao pronta pro motor. Rolagem colada da web traz numero como TEXTO,
     * e as `outcome_rules` comparam numero (ver [ProfileForm.toJson]); campo
     * que o sistema ganhou depois de salva entra com o padrao dele, menos o
     * OPCIONAL: ali vazio e resposta ("sem dificuldade, so contar"), e
     * [ProfileForm.toJson] nao grava campo vazio.
     * null = o sistema nao existe nesta versao do app.
     */
    fun runnable(action: LastRoll.Action, systems: Map<String, SystemInfo>): LastRoll.Action? =
        when (action) {
            is LastRoll.Action.Profile ->
                systems[action.system]?.let { action.copy(inputsJson = normalized(action.inputsJson, it)) }
            is LastRoll.Action.Overlay ->
                systems[action.system]?.let { action.copy(inputsJson = normalized(action.inputsJson, it)) }
            else -> action
        }

    private fun normalized(inputsJson: String, info: SystemInfo): String {
        val saved = ProfileForm.fromJson(inputsJson)
        val values = info.formInputs.associate { input ->
            val fallback = input.options.firstOrNull()?.value
                ?: if (input.required) input.default.orEmpty() else ""
            input.id to (saved[input.id] ?: fallback)
        }
        return ProfileForm.toJson(values, info.formInputs)
    }

    /** Os campos pra preencher a tela: o que ficou vazio aparece vazio. Sem a
     *  chave, o formulario poria o padrao no lugar. */
    fun formValues(info: SystemInfo?, inputsJson: String): Map<String, String> {
        val saved = ProfileForm.fromJson(inputsJson)
        return info?.formInputs.orEmpty().associate { it.id to "" } + saved
    }

    /** Ler de volta corta em MAX_NOTATION: guardar mais mudaria a rolagem. */
    fun tooLong(action: LastRoll.Action): Boolean = when (action) {
        is LastRoll.Action.Notation -> action.notation.length > MAX_NOTATION
        is LastRoll.Action.Overlay -> action.notation.length > MAX_NOTATION
        else -> false
    }

    /** Campo obrigatorio vazio: rolaria so pra dar erro. Devolve o rotulo. */
    fun missingInput(action: LastRoll.Action, systems: Map<String, SystemInfo>): String? {
        val (system, inputsJson) = when (action) {
            is LastRoll.Action.Profile -> action.system to action.inputsJson
            is LastRoll.Action.Overlay -> action.system to action.inputsJson
            else -> return null
        }
        val values = ProfileForm.fromJson(inputsJson)
        return systems[system]?.formInputs
            ?.firstOrNull { it.required && !it.isSelect && values[it.id].isNullOrEmpty() }
            ?.label
    }

    /**
     * "Ironsworn — Ação" -> "Ironsworn". Numa familia, o modo e o que
     * diferencia: "YZ Alien", "Infaernum Sim ou Não".
     */
    private fun systemLabel(info: SystemInfo): String {
        val family = ProfileFamilies.familyFor(info.system)
        val member = family?.members?.firstOrNull { it.system == info.system }
        return if (family != null && member != null) "${family.shortLabel} ${member.subLabel}"
        else info.label.substringBefore(" — ").trim()
    }

    /** Nome usado quando a pessoa salva sem digitar nenhum. */
    fun suggestName(action: LastRoll.Action, systems: Map<String, SystemInfo>): String =
        cleanName(
            when (action) {
                is LastRoll.Action.Notation -> action.notation
                is LastRoll.Action.Profile -> systems[action.system]?.let(::systemLabel) ?: action.system
                is LastRoll.Action.Overlay -> systems[action.system]?.let(::systemLabel) ?: action.system
                is LastRoll.Action.DeckDraw -> "cartas"
            },
        )

    /** Segunda linha do botao: o que essa rolagem faz. null = nao rola aqui. */
    fun describe(action: LastRoll.Action, systems: Map<String, SystemInfo>): String? {
        val (system, inputsJson) = when (action) {
            is LastRoll.Action.Notation -> return action.notation
            is LastRoll.Action.DeckDraw -> return null
            is LastRoll.Action.Profile -> action.system to action.inputsJson
            is LastRoll.Action.Overlay -> action.system to action.inputsJson
        }
        val info = systems[system] ?: return null
        val values = ProfileForm.fromJson(inputsJson)
        val filled = info.formInputs.mapNotNull { input ->
            val value = values[input.id].orEmpty()
            when {
                // So zero e vazio somem. "Igual ao padrao" nao basta: Base 1
                // num pool e o padrao e e tambem o dado que vai rolar.
                value.isEmpty() || value == "0" -> null
                // Primeira opcao e o "normal" do sistema: citar so polui.
                input.isSelect -> input.options.drop(1).firstOrNull { it.value == value }?.label
                else -> "${input.label} $value"
            }
        }
        val head = if (action is LastRoll.Action.Overlay) action.notation else systemLabel(info)
        return (listOf(head) + filled).joinToString(", ")
    }
}

/** Onde as rolagens salvas moram neste aparelho. */
object MacroStore {
    private const val KEY = "macros"

    private fun prefs(context: Context) =
        context.getSharedPreferences(RolaiSettings.PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): List<Macro> =
        prefs(context).getString(KEY, null)?.let(Macros::parse).orEmpty()

    fun save(context: Context, macros: List<Macro>) {
        prefs(context).edit().putString(KEY, Macros.serialize(macros)).apply()
    }
}
