package ym.chestFlow.config

import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.InputStreamReader

class PriceResourceContractTest {
    @Test
    fun `keeps only sell prices from Ymshop in an independent resource`() {
        val prices = load("prices.yml")
        val config = load("config.yml")
        val section = requireNotNull(prices.getConfigurationSection("recommended-prices"))

        assertEquals(1, prices.getInt("Schema-Version"))
        assertEquals(1.0, prices.getDouble("fallback-unit-price"))
        assertEquals(76, section.getKeys(false).size)
        assertEquals(22.0, prices.getDouble("recommended-prices.DIAMOND"))
        assertEquals(18.0, prices.getDouble("recommended-prices.EMERALD"))
        assertEquals(1.0, prices.getDouble("recommended-prices.OAK_LOG"))
        assertEquals(700.0, prices.getDouble("recommended-prices.NETHER_STAR"))
        assertFalse(config.contains("pricing"))
        assertTrue(section.getKeys(false).none { it.contains("buy", ignoreCase = true) })
    }

    private fun load(path: String): YamlConfiguration {
        val stream = requireNotNull(javaClass.classLoader.getResourceAsStream(path))
        return stream.use { YamlConfiguration.loadConfiguration(InputStreamReader(it, Charsets.UTF_8)) }
    }
}
