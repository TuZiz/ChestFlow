package ym.chestFlow

import org.bukkit.Material
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShopChestInteractionTest {
    @Test
    fun `item frames always keep vanilla placement`() {
        assertTrue(isNativeFramePlacement(Material.ITEM_FRAME))
        assertTrue(isNativeFramePlacement(Material.GLOW_ITEM_FRAME))
        assertFalse(isNativeFramePlacement(Material.DIAMOND))
    }

    @Test
    fun `empty hand keeps vanilla chest interaction`() {
        assertFalse(shouldStartShopCreation(sneaking = true, holdingProduct = false))
        assertTrue(shouldStartShopCreation(sneaking = true, holdingProduct = true))
        assertFalse(shouldStartShopCreation(sneaking = false, holdingProduct = true))
    }

    @Test
    fun `regular customer click opens trade gui instead of executing immediately`() {
        assertEquals(ShopChestInteraction.OPEN_TRADE_GUI, shopChestInteraction(sneaking = false, owner = false))
        assertEquals(ShopChestInteraction.BLOCK, shopChestInteraction(sneaking = true, owner = false))
        assertEquals(ShopChestInteraction.OPEN_CONTAINER, shopChestInteraction(sneaking = false, owner = true))
        assertEquals(ShopChestInteraction.OPEN_CONTAINER, shopChestInteraction(sneaking = true, owner = true))
    }
}
