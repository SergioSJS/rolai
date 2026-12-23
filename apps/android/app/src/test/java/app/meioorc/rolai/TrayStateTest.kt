package app.meioorc.rolai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrayStateTest {
    private val systems = listOf(
        SystemInfo("d20", "d20 — teste contra CD", emptyList(), "simple"),
    ).associateBy { it.system }
    private val padrao = LastRoll.Action.Notation("2d6")
    private val ataque = LastRoll.Action.Notation("1d20+5")

    @Test
    fun `antes de rolar oferece a configurada, e nao ha o que ajustar`() {
        val state = TrayState.of(null, null, padrao, emptyList(), systems)
        assertEquals("2d6", state.repeatTitle)
        assertEquals("rolagem padrão", state.repeatDetail)
        assertNull(state.last)
    }

    @Test
    fun `ultima rolagem aparece com o resultado e o nome da salva`() {
        val macros = Macros.add(emptyList(), "Ataque", ataque)!!
        val state = TrayState.of(ataque, "1d20 [12] + 5 = 17", padrao, macros, systems)
        assertEquals("Ataque", state.repeatTitle)
        assertEquals("1d20 [12] + 5 = 17", state.repeatDetail)
        // Sem resultado dela na memoria (processo novo): diz o que rola.
        assertEquals("1d20+5", TrayState.of(ataque, null, padrao, macros, systems).repeatDetail)
    }

    @Test
    fun `carta puxada tambem se repete`() {
        assertEquals("puxar 3 cartas", TrayState.of(LastRoll.Action.DeckDraw(3), null, padrao, emptyList(), systems).repeatTitle)
    }

    @Test
    fun `mostra seis salvas que rolam aqui e conta o resto`() {
        var macros = Macros.add(emptyList(), "futuro", LastRoll.Action.Profile("nao_existe", "{}"))!!
        repeat(8) { macros = Macros.add(macros, "m$it", LastRoll.Action.Notation("${it + 1}d6"))!! }
        val state = TrayState.of(null, null, padrao, macros, systems)
        assertEquals(listOf("m0", "m1", "m2", "m3", "m4", "m5"), state.macros.map { it.name })
        assertEquals(3, state.hiddenMacros)
    }
}
