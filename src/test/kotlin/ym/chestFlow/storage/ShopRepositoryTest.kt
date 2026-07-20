package ym.chestFlow.storage

import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ym.chestFlow.model.PaymentType
import ym.chestFlow.model.ShopKey
import ym.chestFlow.model.ShopRecord
import ym.chestFlow.model.TradeType
import ym.chestFlow.platform.AsyncDispatcher
import java.lang.reflect.Proxy
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class ShopRepositoryTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `sql failures roll the in-memory record back`() {
        val storage = FakeShopStorage()
        val dispatcher = AsyncDispatcher(fakePlugin())
        val repository = ShopRepository(storage, directory.resolve("shops.yml"), dispatcher)
        val original = record()
        try {
            repository.load()
            assertTrue(await { repository.create(original, it) }.isSuccess)
            assertEquals(original, repository.find(original.key))

            storage.failNext = true
            val replacement = original.copy(ownerName = "changed")
            assertTrue(await { repository.update(original, replacement, it) }.isFailure)
            assertEquals(original, repository.find(original.key))

            storage.failNext = true
            assertTrue(await { repository.remove(original, it) }.isFailure)
            assertEquals(original, repository.find(original.key))

            assertTrue(await { repository.update(original, replacement, it) }.isSuccess)
            assertEquals(replacement, repository.find(original.key))
            assertTrue(await { repository.remove(replacement, it) }.isSuccess)
            assertNull(repository.find(original.key))
        } finally {
            dispatcher.close()
        }
    }

    private fun await(operation: ((Result<Unit>) -> Unit) -> Unit): Result<Unit> {
        val latch = CountDownLatch(1)
        val result = AtomicReference<Result<Unit>>()
        operation {
            result.set(it)
            latch.countDown()
        }
        assertTrue(latch.await(5, TimeUnit.SECONDS))
        return result.get()
    }

    private fun record(): ShopRecord = ShopRecord(
        key = ShopKey(UUID.fromString("00000000-0000-0000-0000-000000000001"), 1, 64, 2),
        ownerId = UUID.fromString("10000000-0000-0000-0000-000000000001"),
        ownerName = "owner",
        productData = "base64",
        productMaterial = "DIAMOND",
        quantity = 1,
        tradeType = TradeType.SELL,
        paymentType = PaymentType.VAULT,
        unitPrice = 10.0,
        totalPrice = 10.0,
        exchangeData = null,
        exchangeMaterial = null,
        exchangeQuantity = 0,
        createdAt = 1000L,
    )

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

    private class FakeShopStorage : ShopStorage {
        private val records = LinkedHashMap<ShopKey, ShopRecord>()
        var failNext: Boolean = false
        override val description: String = "fake"

        override fun initialize() = Unit

        override fun loadAll(): List<ShopRecord> = records.values.toList()

        override fun insert(record: ShopRecord) {
            failIfRequested()
            check(records.putIfAbsent(record.key, record) == null)
        }

        override fun update(record: ShopRecord) {
            failIfRequested()
            check(records.replace(record.key, record) != null)
        }

        override fun delete(key: ShopKey) {
            failIfRequested()
            check(records.remove(key) != null)
        }

        override fun replaceAll(records: Collection<ShopRecord>) {
            this.records.clear()
            records.forEach { this.records[it.key] = it }
        }

        private fun failIfRequested() {
            if (!failNext) return
            failNext = false
            error("simulated SQL failure")
        }
    }
}
