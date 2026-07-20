package ym.chestFlow.storage

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ym.chestFlow.config.StorageSettings
import ym.chestFlow.model.PaymentType
import ym.chestFlow.model.ShopKey
import ym.chestFlow.model.ShopRecord
import ym.chestFlow.model.TradeType
import java.nio.file.Path
import java.util.UUID

class JdbcShopStorageTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `sqlite persists the complete shop lifecycle`() {
        val storage = JdbcShopStorage.create(directory, StorageSettings.Sqlite("data/shops.db"))
        val first = record(1)
        val second = record(2)

        storage.initialize()
        assertTrue(storage.loadAll().isEmpty())
        storage.insert(first)
        assertEquals(listOf(first), storage.loadAll())

        val updated = first.copy(ownerName = "updated", unitPrice = 25.5, totalPrice = 25.5)
        storage.update(updated)
        assertEquals(listOf(updated), storage.loadAll())

        storage.replaceAll(listOf(first, second))
        assertEquals(setOf(first, second), storage.loadAll().toSet())
        storage.delete(first.key)
        assertEquals(listOf(second), storage.loadAll())
        assertTrue(directory.resolve("data/shops.db").toFile().isFile)
    }

    @Test
    fun `connection specs keep mysql credentials out of urls and descriptions`() {
        val mysql = StorageSettings.Mysql(
            host = "127.0.0.1",
            port = 3306,
            database = "chestflow",
            username = "user",
            password = "very-secret",
            useSsl = false,
            allowPublicKeyRetrieval = false,
            timeoutMillis = 5000,
        )
        val spec = jdbcConnectionSpec(directory, mysql)

        assertEquals(JdbcDialect.MYSQL, spec.dialect)
        assertEquals("com.mysql.cj.jdbc.Driver", spec.driverClass)
        assertFalse("very-secret" in spec.url)
        assertFalse("very-secret" in spec.description)
        assertEquals("very-secret", spec.properties.getProperty("password"))
        Class.forName(spec.driverClass)
    }

    @Test
    fun `sqlite path cannot escape the plugin directory`() {
        assertThrows(IllegalArgumentException::class.java) {
            jdbcConnectionSpec(directory, StorageSettings.Sqlite("../outside.db"))
        }
    }

    private fun record(offset: Int): ShopRecord = ShopRecord(
        key = ShopKey(UUID.fromString("00000000-0000-0000-0000-00000000000$offset"), offset, 64, offset),
        ownerId = UUID.fromString("10000000-0000-0000-0000-00000000000$offset"),
        ownerName = "owner$offset",
        productData = "base64-$offset",
        productMaterial = "DIAMOND",
        quantity = 1,
        tradeType = if (offset % 2 == 0) TradeType.BUY else TradeType.SELL,
        paymentType = PaymentType.VAULT,
        unitPrice = 12.5 + offset,
        totalPrice = 12.5 + offset,
        exchangeData = null,
        exchangeMaterial = null,
        exchangeQuantity = 0,
        createdAt = 1_000L + offset,
    )
}
