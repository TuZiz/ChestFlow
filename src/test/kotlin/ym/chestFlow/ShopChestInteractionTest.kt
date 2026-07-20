package ym.chestFlow

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ShopChestInteractionTest {
    @Test
    fun `regular customer click opens trade gui instead of executing immediately`() {
        assertEquals(ShopChestInteraction.OPEN_TRADE_GUI, shopChestInteraction(sneaking = false, owner = false))
        assertEquals(ShopChestInteraction.BLOCK, shopChestInteraction(sneaking = true, owner = false))
        assertEquals(ShopChestInteraction.OPEN_CONTAINER, shopChestInteraction(sneaking = false, owner = true))
        assertEquals(ShopChestInteraction.OPEN_CONTAINER, shopChestInteraction(sneaking = true, owner = true))
    }
}
