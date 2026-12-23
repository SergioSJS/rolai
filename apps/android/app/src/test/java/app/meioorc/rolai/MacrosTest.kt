package app.meioorc.rolai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MacrosTest {
    private val mod = ProfileInput("mod", "Modificador", "number", emptyList(), "0", true)
    private val dc = ProfileInput("dc", "CD", "number", emptyList(), null, true)
    private val mode = ProfileInput(
        "mode", "Modo", "select",
        listOf(ProfileOption("", "Normal"), ProfileOption("adv", "Vantagem")), null, true,
    )
    private val systems = listOf(
        SystemInfo("d20", "d20 — teste contra CD", listOf(mode, dc, mod), "simple"),
        SystemInfo("yze_alien", "YZ — Alien", emptyList(), "simple"),
        SystemInfo("roll_under", "Genérico — Roll Under", listOf(dc.copy(id = "target", required = false)), "overlay"),
    ).associateBy { it.system }

    private val ataque = LastRoll.Action.Notation("1d20+5")
    private fun lista(vararg nomes: String) =
        nomes.fold(emptyList<Macro>()) { acc, n -> Macros.add(acc, n, ataque)!! }
    private fun List<Macro>.nomes() = joinToString("") { it.name }

    @Test
    fun `salva e le de volta os tres formatos`() {
        var macros = Macros.add(emptyList(), "Ataque", ataque)!!
        macros = Macros.add(macros, "Teste", LastRoll.Action.Profile("d20", """{"dc":15}"""))!!
        macros = Macros.add(macros, "Furtividade", LastRoll.Action.Overlay("roll_under", "1d100", """{"target":45}"""))!!
        assertEquals(macros, Macros.parse(Macros.serialize(macros)))
    }

    @Test
    fun `texto que nao e lista nao importa, item invalido so some ele`() {
        assertNull(Macros.import(emptyList(), "oi"))
        assertNull(Macros.import(emptyList(), "[]"))
        assertNull(Macros.import(emptyList(), """{"macros":[]}"""))
        val misto = """{"macros":[{"name":"boa","kind":"notation","notation":"2d6"},
            {"name":"sem notacao","kind":"notation"},{"name":"futuro","kind":"tabela"},7]}"""
        assertEquals("boa", Macros.parse(misto)!!.nomes())
    }

    /** O texto exato que apps/web/src/macros.ts copia: input como TEXTO. */
    @Test
    fun `rolagem colada da web vira numero pro motor`() {
        val web = """{"rolai":"macros","v":1,"macros":[{"name":"Teste","kind":"profile",
            "system":"d20","inputs":{"mode":"adv","dc":"15","mod":"3"}}]}"""
        val macro = Macros.import(emptyList(), web)!!.macros.single()
        val pronta = Macros.runnable(macro.action, systems) as LastRoll.Action.Profile
        val json = JSONObject(pronta.inputsJson)
        assertEquals(15, json.get("dc"))
        assertEquals(3, json.get("mod"))
        assertEquals("adv", json.get("mode"))
    }

    @Test
    fun `campo ausente entra com o padrao do sistema, sistema desconhecido nao rola`() {
        val pronta = Macros.runnable(LastRoll.Action.Profile("d20", """{"dc":10}"""), systems)
        assertEquals(0, JSONObject((pronta as LastRoll.Action.Profile).inputsJson).get("mod"))
        val some = LastRoll.Action.Profile("sumiu", "{}")
        assertNull(Macros.runnable(some, systems))
        assertNull(Macros.describe(some, systems))
    }

    @Test
    fun `colar duas vezes nao duplica, e numero ou texto da no mesmo`() {
        val origem = Macros.add(emptyList(), "Teste", LastRoll.Action.Profile("d20", """{"dc":15}"""))!!
        assertEquals(1, Macros.import(origem, Macros.export(origem))!!.macros.size)
        val comoTexto = """{"macros":[{"name":"Teste","kind":"profile","system":"d20","inputs":{"dc":"15"}}]}"""
        assertEquals(1, Macros.import(origem, comoTexto)!!.macros.size)
    }

    @Test
    fun `nao guarda a escrituracao do Forçar`() {
        val macros = Macros.add(
            emptyList(), "FBL", LastRoll.Action.Profile("yze_fbl", """{"base":4,"push_banes_base":2}"""),
        )!!
        assertFalse(Macros.serialize(macros).contains("push_"))
    }

    @Test
    fun `move uma posicao e para nas pontas`() {
        val abc = lista("a", "b", "c")
        assertEquals("bac", Macros.move(abc, abc[0].id, 1).nomes())
        assertEquals("acb", Macros.move(abc, abc[2].id, -1).nomes())
        assertEquals("abc", Macros.move(abc, abc[0].id, -1).nomes())
        assertEquals("abc", Macros.move(abc, abc[2].id, 1).nomes())
    }

    @Test
    fun `atualizar mantem id e posicao, apagar leva so uma`() {
        val abc = lista("a", "b", "c")
        val nova = Macros.update(abc, abc[1].id, "B", LastRoll.Action.Notation("2d6"))
        assertEquals("aBc", nova.nomes())
        assertEquals(abc[1].id, nova[1].id)
        assertEquals("ac", Macros.remove(abc, abc[1].id).nomes())
    }

    @Test
    fun `teto da lista recusa em vez de engolir calado`() {
        var macros = emptyList<Macro>()
        repeat(Macros.MAX_MACROS) { macros = Macros.add(macros, "m$it", ataque)!! }
        assertNull(Macros.add(macros, "a mais", ataque))
    }

    @Test
    fun `descreve sem citar campo zerado, e avisa do obrigatorio vazio`() {
        assertEquals("1d20+5", Macros.describe(ataque, systems))
        val teste = LastRoll.Action.Profile("d20", """{"mode":"adv","dc":15,"mod":0}""")
        assertEquals("d20, Vantagem, CD 15", Macros.describe(teste, systems))
        assertNull(Macros.missingInput(teste, systems))
        assertEquals("CD", Macros.missingInput(LastRoll.Action.Profile("d20", """{"mod":1}"""), systems))
        assertNull(Macros.missingInput(LastRoll.Action.Overlay("roll_under", "1d100", "{}"), systems))
    }

    @Test
    fun `nome sugerido guarda o que diferencia numa familia`() {
        assertEquals("d20", Macros.suggestName(LastRoll.Action.Profile("d20", "{}"), systems))
        assertEquals("YZ Alien", Macros.suggestName(LastRoll.Action.Profile("yze_alien", "{}"), systems))
    }

    @Test
    fun `icone e cor vao e voltam, e id desconhecido some sem levar a rolagem`() {
        val look = MacroLook("espada", "vermelho")
        val macros = Macros.add(emptyList(), "Ataque", ataque, look)!!
        assertEquals(look, Macros.parse(Macros.serialize(macros))!!.single().look)
        assertEquals(look, Macros.import(emptyList(), Macros.export(macros))!!.macros.single().look)
        val futuro = """{"macros":[{"name":"X","kind":"notation","notation":"1d6","icon":"nave","color":7}]}"""
        assertEquals(MacroLook(), Macros.parse(futuro)!!.single().look)
        // Repintada continua sendo a mesma: colar de volta nao duplica.
        val repintada = Macros.update(macros, macros[0].id, "Ataque", ataque, MacroLook(color = "azul"))
        assertEquals(1, Macros.import(macros, Macros.export(repintada))!!.macros.size)
    }

    @Test
    fun `forcada nao se salva, mesmo quando os campos nao dizem`() {
        val campos = """{"base":2,"sucessos_anteriores":1}"""
        assertTrue(Macros.savable(LastRoll.Action.Profile("yze_alien", campos)))
        assertFalse(Macros.savable(LastRoll.Action.Profile("yze_alien", campos, forced = true)))
        // Repetir passa por runnable: a marca tem que sobreviver.
        val pronta = Macros.runnable(LastRoll.Action.Profile("yze_alien", campos, forced = true), systems)
        assertFalse(Macros.savable(pronta!!))
    }

    @Test
    fun `campo opcional limpo continua vazio ao rolar e ao editar`() {
        val sistemas = ProfileForm.parseSystems(
            java.io.File("src/main/assets/headless/systems.json").readText(),
        ).associateBy { it.system }
        val yze = sistemas.getValue("yze")
        val opcional = yze.formInputs.first { !it.required && !it.default.isNullOrEmpty() }
        val pronta = Macros.runnable(LastRoll.Action.Profile("yze", "{}"), sistemas)
        val json = (pronta as LastRoll.Action.Profile).inputsJson
        assertFalse(JSONObject(json).has(opcional.id))
        assertEquals("", Macros.formValues(yze, json)[opcional.id])
    }

    @Test
    fun `importar conta o que nao coube, e notacao longa e recusada`() {
        var cheia = emptyList<Macro>()
        repeat(Macros.MAX_MACROS - 1) { cheia = Macros.add(cheia, "m$it", ataque)!! }
        val importadas = Macros.import(cheia, Macros.export(lista("x", "y", "z")))!!
        assertEquals(Macros.MAX_MACROS, importadas.macros.size)
        assertEquals(2, importadas.left)
        assertTrue(Macros.tooLong(LastRoll.Action.Notation(List(80) { "1d6" }.joinToString("+"))))
        assertFalse(Macros.tooLong(ataque))
    }

    /** A lista vive em apps/web/src/macroIcons.json e aqui; tem que bater. */
    @Test
    fun `icones e cores sao os mesmos da web`() {
        val web = java.io.File("../../web/src")
        val icons = org.json.JSONArray(web.resolve("macroIcons.json").readText())
        assertEquals(
            (0 until icons.length()).map { icons.getJSONObject(it).getString("id") },
            MacroLook.ICONS.map { it.id },
        )
        val cores = Regex("""\{ id: "(\w+)", label: "[^"]+", hex: "#(\w{6})" }""")
            .findAll(web.resolve("macroLook.ts").readText())
            .map { it.groupValues[1] to it.groupValues[2].uppercase() }.toList()
        assertEquals(cores, MacroLook.COLORS.map { it.id to "%06X".format(it.argb and 0xFFFFFF) })
    }

    @Test
    fun `arrastar leva pra posicao pedida, fora da lista nao mexe`() {
        val abcd = lista("A", "B", "C", "D")
        assertEquals("BCAD", Macros.moveTo(abcd, abcd[0].id, 2).nomes())
        assertEquals("DABC", Macros.moveTo(abcd, abcd[3].id, 0).nomes())
        assertEquals("ABCD", Macros.moveTo(abcd, abcd[1].id, 9).nomes())
        val linhas = listOf(0 to 40, 50 to 40, 100 to 40)
        assertEquals(0, dropIndex(linhas, 0, 49f))
        assertEquals(1, dropIndex(linhas, 0, 51f))
        assertEquals(0, dropIndex(linhas, 2, -500f))
    }

    @Test
    fun `carta e rolagem forcada nao se salvam, e a ja salva e reconhecida`() {
        assertFalse(Macros.savable(LastRoll.Action.DeckDraw(1)))
        assertFalse(Macros.savable(LastRoll.Action.Profile("yze_alien", """{"base":3,"push_dano":1}""")))
        assertEquals(true, Macros.savable(LastRoll.Action.Profile("yze_alien", """{"base":3}""")))
        val macros = Macros.add(emptyList(), "Teste", LastRoll.Action.Profile("d20", """{"dc":"15"}"""))!!
        assertEquals("Teste", Macros.find(macros, LastRoll.Action.Profile("d20", """{"dc":15}"""))?.name)
        assertNull(Macros.find(macros, LastRoll.Action.Profile("d20", """{"dc":16}""")))
    }
}
