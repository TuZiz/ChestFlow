package ym.chestFlow.gui

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CreationGuiVisibilityTest {
    @Test
    fun `edit mode shows delete but hides create cancellation`() {
        assertTrue(isConfigurationElementVisible(GuiAction.DELETE_SHOP, editing = true))
        assertFalse(isConfigurationElementVisible(GuiAction.CANCEL, editing = true))
        assertFalse(isConfigurationElementVisible(GuiAction.DELETE_SHOP, editing = false))
        assertTrue(isConfigurationElementVisible(GuiAction.CANCEL, editing = false))
        assertTrue(isConfigurationElementVisible(GuiAction.CONFIRM, editing = true))
    }
}
