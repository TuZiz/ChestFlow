package ym.chestFlow

import org.bukkit.event.block.Action
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShopSignInteractionTest {
    @Test
    fun `both block click buttons open a managed shop sign`() {
        assertTrue(isShopSignInteraction(Action.LEFT_CLICK_BLOCK, sneaking = false))
        assertTrue(isShopSignInteraction(Action.RIGHT_CLICK_BLOCK, sneaking = false))
        assertFalse(isShopSignInteraction(Action.PHYSICAL, sneaking = false))
        assertFalse(isShopSignInteraction(Action.LEFT_CLICK_BLOCK, sneaking = true))
        assertFalse(isShopSignInteraction(Action.RIGHT_CLICK_BLOCK, sneaking = true))
    }

    @Test
    fun `only owner right click on sign enables edit entry`() {
        assertTrue(isShopSignEditEntry(Action.RIGHT_CLICK_BLOCK, sneaking = false, owner = true))
        assertFalse(isShopSignEditEntry(Action.LEFT_CLICK_BLOCK, sneaking = false, owner = true))
        assertFalse(isShopSignEditEntry(Action.RIGHT_CLICK_BLOCK, sneaking = false, owner = false))
        assertFalse(isShopSignEditEntry(Action.RIGHT_CLICK_BLOCK, sneaking = true, owner = true))
    }
}
