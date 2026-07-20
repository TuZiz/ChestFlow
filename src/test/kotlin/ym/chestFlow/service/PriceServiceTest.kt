package ym.chestFlow.service

import org.bukkit.Material
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PriceServiceTest {
    private val service = PriceService(
        defaultUnitPrice = 1.0,
        prices = mapOf(Material.DIAMOND to 100.0, Material.EMERALD to 80.0),
    )

    @Test
    fun `calculates configured and fallback prices`() {
        assertEquals(800.0, service.totalPrice(Material.DIAMOND, 8))
        assertEquals(8.0, service.totalPrice(Material.DIRT, 8))
    }

    @Test
    fun `calculates a normalized unit price`() {
        assertEquals(25.13, service.unitPrice(201.0, 8))
    }

    @Test
    fun `exposes only configured recommended prices`() {
        assertEquals(100.0, service.recommendedPrice(Material.DIAMOND))
        assertEquals(null, service.recommendedPrice(Material.DIRT))
    }
}
