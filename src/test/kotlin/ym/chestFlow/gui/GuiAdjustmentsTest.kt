package ym.chestFlow.gui

import org.bukkit.event.inventory.ClickType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GuiAdjustmentsTest {
    @Test
    fun `quantity buttons support accelerated clicks and boundaries`() {
        assertEquals(2, adjustQuantity(1, 64, increase = true, ClickType.LEFT))
        assertEquals(11, adjustQuantity(1, 64, increase = true, ClickType.RIGHT))
        assertEquals(64, adjustQuantity(1, 64, increase = true, ClickType.SHIFT_LEFT))
        assertEquals(64, adjustQuantity(12, 64, increase = true, ClickType.SHIFT_RIGHT))

        assertEquals(63, adjustQuantity(64, 64, increase = false, ClickType.LEFT))
        assertEquals(54, adjustQuantity(64, 64, increase = false, ClickType.RIGHT))
        assertEquals(1, adjustQuantity(64, 64, increase = false, ClickType.SHIFT_LEFT))
        assertEquals(1, adjustQuantity(42, 64, increase = false, ClickType.SHIFT_RIGHT))
    }

    @Test
    fun `price buttons support accelerated clicks reset and maximum`() {
        assertEquals(51.5, adjustPrice(50.5, increase = true, ClickType.LEFT))
        assertEquals(60.5, adjustPrice(50.5, increase = true, ClickType.RIGHT))
        assertEquals(150.5, adjustPrice(50.5, increase = true, ClickType.SHIFT_LEFT))
        assertEquals(1050.5, adjustPrice(50.5, increase = true, ClickType.SHIFT_RIGHT))
        assertEquals(MAX_CONFIGURABLE_PRICE, adjustPrice(999_999_500.0, increase = true, ClickType.SHIFT_RIGHT))

        assertEquals(49.5, adjustPrice(50.5, increase = false, ClickType.LEFT))
        assertEquals(40.5, adjustPrice(50.5, increase = false, ClickType.RIGHT))
        assertEquals(0.01, adjustPrice(50.5, increase = false, ClickType.SHIFT_LEFT))
        assertEquals(1.0, adjustPrice(50.5, increase = false, ClickType.SHIFT_RIGHT))
    }
}
