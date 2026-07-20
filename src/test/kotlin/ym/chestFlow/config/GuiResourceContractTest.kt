package ym.chestFlow.config

import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.Material
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.InputStreamReader

class GuiResourceContractTest {
    @Test
    fun `gui owns its exclusive text and keeps a valid shape`() {
        val gui = load("gui/main.yml")
        val shopGui = load("gui/shop.yml")
        val language = load("lang/zh_cn.yml")
        val config = load("config.yml")
        val plugin = load("plugin.yml")
        val shape = gui.getStringList("Shape")
        val used = shape.flatMap(String::toList).filterNot { it == ' ' }.toSet()
        val defined = requireNotNull(gui.getConfigurationSection("Elements")).getKeys(false).map { it.single() }.toSet()

        assertTrue(shape.size in 1..6)
        assertTrue(shape.all { it.length == 9 })
        assertEquals(10, gui.getInt("Schema-Version"))
        assertTrue("#   C X #" in shape)
        assertEquals(used, defined)
        assertFalse('I' in used)
        assertFalse('P' in used)
        assertFalse('Q' in used)
        assertTrue('T' in used)
        assertTrue('L' in used)
        assertTrue('A' in used)
        assertTrue('M' in used)
        assertEquals("NONE", gui.getString("Elements.T.action"))
        setOf("<item>", "<recommended_price>", "<price>").forEach { placeholder ->
            assertTrue(gui.getStringList("Elements.T.lore").any { placeholder in it })
        }
        assertEquals("PRICE_DECREASE", gui.getString("Elements.L.action"))
        assertEquals("PRICE_INCREASE", gui.getString("Elements.A.action"))
        assertTrue(gui.getStringList("Elements.L.lore").any { "<price>" in it })
        assertTrue(gui.getStringList("Elements.A.lore").any { "<price>" in it })
        assertTrue(gui.getStringList("Elements.A.lore").any { "Shift+\u53f3\u952e" in it && "+1000" in it })
        assertEquals("TOGGLE_TRADE_TYPE", gui.getString("Elements.M.action"))
        assertTrue(
            gui.getString("Elements.M.name").orEmpty().contains("<trade_type>") ||
                gui.getStringList("Elements.M.lore").any { "<trade_type>" in it },
        )
        val sellMaterial = gui.getString("Elements.M.sell-material")
        val buyMaterial = gui.getString("Elements.M.buy-material")
        assertNotEquals(sellMaterial, buyMaterial)
        assertNotNull(Material.matchMaterial(sellMaterial.orEmpty()))
        assertNotNull(Material.matchMaterial(buyMaterial.orEmpty()))
        assertEquals("CONFIRM", gui.getString("Elements.C.action"))
        assertEquals("DELETE_SHOP", gui.getString("Elements.D.action"))
        assertNotNull(gui.getString("Elements.D.pending-name"))
        val shopShape = shopGui.getStringList("Shape")
        val shopUsed = shopShape.flatMap(String::toList).filterNot { it == ' ' }.toSet()
        val shopDefined = requireNotNull(shopGui.getConfigurationSection("Elements")).getKeys(false).map { it.single() }.toSet()
        assertEquals(8, shopGui.getInt("Schema-Version"))
        assertTrue(shopGui.getString("Title").orEmpty().contains("<trade_type>"))
        assertTrue(shopGui.getString("Title").orEmpty().contains("<item>"))
        assertTrue(shopGui.getString("Title").orEmpty().contains("<unit_payment>"))
        assertTrue(shopShape.all { it.length == 9 })
        assertEquals(shopUsed, shopDefined)
        assertTrue("####I###E" in shopShape)
        assertTrue("# D   A #" in shopShape)
        assertFalse('Q' in shopUsed)
        assertEquals("PURCHASE_CONFIRM", shopGui.getString("Elements.C.action"))
        assertEquals("PURCHASE_CANCEL", shopGui.getString("Elements.X.action"))
        assertEquals("PURCHASE_DECREASE", shopGui.getString("Elements.D.action"))
        assertEquals("PURCHASE_INCREASE", shopGui.getString("Elements.A.action"))
        assertTrue(shopGui.getStringList("Elements.D.lore").any { "<payment>" in it })
        assertTrue(shopGui.getStringList("Elements.A.lore").any { "<payment>" in it })
        assertTrue(shopGui.getStringList("Elements.D.lore").any { "Shift" in it && "右键" in it })
        assertTrue(shopGui.getStringList("Elements.A.lore").any { "Shift" in it && "右键" in it })
        assertEquals("OPEN_EDIT", shopGui.getString("Elements.E.action"))
        assertTrue(shopGui.getStringList("Elements.I.lore").any { "<quantity>" in it })
        assertTrue(shopGui.getStringList("Elements.I.lore").any { "<unit_payment>" in it })
        assertNotNull(gui.getString("Title"))
        assertTrue(gui.getString("Title").orEmpty().contains("<mode>"))
        assertTrue(gui.getString("Title").orEmpty().contains("<trade_type>"))
        assertTrue(gui.getString("Title").orEmpty().contains("<price>"))
        assertTrue(gui.getString("Elements.C.name").orEmpty().contains("<mode>"))
        setOf("sell", "buy", "no-product", "create-mode", "edit-mode", "unavailable").forEach {
            assertNotNull(gui.getString("States.$it"))
        }
        defined.forEach { symbol ->
            val path = "Elements.$symbol"
            assertNotNull(gui.getString("$path.name"))
            gui.getStringList("$path.lore").forEach { line -> assertFalse(line.startsWith("gui.")) }
        }
        assertFalse(language.contains("gui"))
        assertNotNull(language.getString("payment.vault"))
        assertFalse(language.contains("payment.barter"))
        assertNotNull(language.getString("sign.owner"))
        assertNotNull(language.getString("sign.sell-unit"))
        assertNotNull(language.getString("sign.buy-unit"))
        assertNotNull(language.getString("sign.unit-price"))
        assertNotNull(language.getString("hologram.title"))
        assertNotNull(language.getString("hologram.sell-unit"))
        assertNotNull(language.getString("hologram.buy-unit"))
        assertNotNull(language.getString("shop.created-unit"))
        assertNotNull(language.getString("shop.updated-unit"))
        assertNotNull(language.getString("shop.remove-failed"))
        assertNotNull(language.getString("permission.remove"))
        val sellSuccess = language.getString("shop.transaction-success-sell").orEmpty()
        assertTrue("出售" in sellSuccess)
        setOf("<quantity>", "<item>", "<amount>", "<balance>").forEach { placeholder ->
            assertTrue(placeholder in sellSuccess)
        }
        assertFalse(language.contains("shop.price-input-unit"))
        assertFalse(language.contains("shop.price-timeout"))
        assertTrue(language.getString("shop.sneak-to-break").orEmpty().startsWith("<#"))
        assertTrue(config.getBoolean("hologram.enabled"))
        assertTrue(config.getDouble("hologram.view-distance") in 8.0..64.0)
        assertTrue(config.getLong("hologram.refresh-ticks") in 5L..200L)
        assertTrue(config.getDouble("hologram.item-height") in 0.05..1.5)
        assertTrue(config.getBoolean("hologram.animation.enabled"))
        assertEquals("sqlite", config.getString("storage.type"))
        assertEquals("shops.db", config.getString("storage.sqlite.file"))
        assertNotNull(config.getString("storage.mysql.host"))
        assertNotNull(config.getString("storage.mysql.database"))
        assertFalse(config.contains("quantities"))
        assertFalse(config.contains("hologram.animation.interval-ticks"))
        assertFalse(config.contains("hologram.animation.bob-height"))
        assertFalse(config.contains("hologram.animation.rotation-step-degrees"))
        assertTrue("ProtocolLib" in plugin.getStringList("depend"))
        assertNotNull(plugin.getConfigurationSection("commands.chestflow"))
        assertTrue("cf" in plugin.getStringList("commands.chestflow.aliases"))
        assertEquals(true, plugin.getBoolean("permissions.chestflow.use.default"))
        assertFalse(plugin.contains("permissions.chestflow.trade"))
        assertNotNull(language.getString("command.status"))
        assertNotNull(language.getString("command.help-create"))
        assertNotNull(language.getString("command.help-trade"))
        assertTrue(language.getString("command.unknown").orEmpty().contains("<label>"))
    }

    private fun load(path: String): YamlConfiguration {
        val stream = requireNotNull(javaClass.classLoader.getResourceAsStream(path))
        return stream.use { YamlConfiguration.loadConfiguration(InputStreamReader(it, Charsets.UTF_8)) }
    }
}
