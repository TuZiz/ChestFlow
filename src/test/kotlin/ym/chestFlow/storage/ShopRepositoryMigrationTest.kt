package ym.chestFlow.storage

import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ym.chestFlow.config.StorageSettings
import ym.chestFlow.model.ShopKey
import ym.chestFlow.platform.AsyncDispatcher
import java.lang.reflect.Proxy
import java.nio.file.Path
import java.util.UUID

class ShopRepositoryMigrationTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `legacy yaml is imported once and renamed as a backup`() {
        val legacy = directory.resolve("shops.yml")
        val key = ShopKey(UUID.fromString("00000000-0000-0000-0000-000000000001"), 1, 64, 2)
        writeLegacyShop(legacy, key)
        val dispatcher = AsyncDispatcher(fakePlugin())
        try {
            val storage = JdbcShopStorage.create(directory, StorageSettings.Sqlite("shops.db"))
            val repository = ShopRepository(storage, legacy, dispatcher)
            val report = repository.load()

            assertEquals(1, report.count)
            assertEquals(1, report.migratedFromYaml)
            assertNotNull(report.legacyBackup)
            assertFalse(legacy.toFile().exists())
            assertTrue(report.legacyBackup!!.toFile().isFile)
            assertEquals("owner", repository.find(key)?.ownerName)

            val reloaded = ShopRepository(storage, legacy, dispatcher).load()
            assertEquals(1, reloaded.count)
            assertEquals(0, reloaded.migratedFromYaml)
        } finally {
            dispatcher.close()
        }
    }

    private fun writeLegacyShop(file: Path, key: ShopKey) {
        val yaml = YamlConfiguration()
        val path = "shops.${key.storageKey()}"
        yaml.set("$path.owner-id", "10000000-0000-0000-0000-000000000001")
        yaml.set("$path.owner-name", "owner")
        yaml.set("$path.product-data", "base64")
        yaml.set("$path.product-material", "DIAMOND")
        yaml.set("$path.quantity", 1)
        yaml.set("$path.trade-type", "SELL")
        yaml.set("$path.payment-type", "VAULT")
        yaml.set("$path.unit-price", 10.0)
        yaml.set("$path.total-price", 10.0)
        yaml.set("$path.exchange-quantity", 0)
        yaml.set("$path.created-at", 1000L)
        yaml.save(file.toFile())
    }

    private fun fakePlugin(): Plugin = Proxy.newProxyInstance(
        Plugin::class.java.classLoader,
        arrayOf(Plugin::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "getName" -> "ChestFlowTest"
            "isEnabled" -> true
            else -> null
        }
    } as Plugin
}
