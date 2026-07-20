package ym.chestFlow

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ChestFlowCommandTest {
    @Test
    fun `help subcommand completes without exposing unrelated entries`() {
        assertEquals(listOf("help"), chestFlowCommandSuggestions(arrayOf("")))
        assertEquals(listOf("help"), chestFlowCommandSuggestions(arrayOf("he")))
        assertEquals(emptyList<String>(), chestFlowCommandSuggestions(arrayOf("x")))
        assertEquals(emptyList<String>(), chestFlowCommandSuggestions(arrayOf("help", "extra")))
    }
}
