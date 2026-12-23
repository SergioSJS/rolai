package app.meioorc.rolai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** O estilo mostrado na tela tem que descrever o dado, nao o ultimo atalho. */
class MatchingPresetTest {

    @Test
    fun `estilo intacto e reconhecido`() {
        for ((id, estilo) in RolaiSettings.PRESET_STYLES) {
            assertEquals(id, RolaiSettings.matchingPreset(estilo))
        }
    }

    @Test
    fun `cor ou textura mudada a mao nao e mais o preset`() {
        val gelo = RolaiSettings.PRESET_STYLES.getValue("gelo")
        assertEquals("gelo", RolaiSettings.matchingPreset(gelo.copy(body = gelo.body.uppercase())))
        // O id salvo continua "gelo"; quem decide e a aparencia.
        assertNull(RolaiSettings.matchingPreset(gelo.copy(body = "#b83227")))
        assertNull(RolaiSettings.matchingPreset(gelo.copy(texture = "wood")))
    }
}
