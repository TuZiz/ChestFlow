package ym.chestFlow.storage

import org.bukkit.configuration.file.YamlConfiguration
import ym.chestFlow.model.PaymentType
import ym.chestFlow.model.ShopKey
import ym.chestFlow.model.ShopRecord
import ym.chestFlow.model.TradeType
import ym.chestFlow.platform.AsyncDispatcher
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class ShopRepository(
    private val file: java.nio.file.Path,
    private val dispatcher: AsyncDispatcher,
) {
    private val shops = ConcurrentHashMap<ShopKey, ShopRecord>()

    fun load() {
        if (!Files.exists(file)) return
        val yaml = YamlConfiguration.loadConfiguration(file.toFile())
        val section = yaml.getConfigurationSection("shops") ?: return
        section.getKeys(false).forEach { encodedKey ->
            val path = "shops.$encodedKey"
            runCatching {
                val key = requireNotNull(ShopKey.parse(encodedKey))
                ShopRecord(
                    key = key,
                    ownerId = UUID.fromString(requireNotNull(yaml.getString("$path.owner-id"))),
                    ownerName = requireNotNull(yaml.getString("$path.owner-name")),
                    productData = requireNotNull(yaml.getString("$path.product-data")),
                    productMaterial = requireNotNull(yaml.getString("$path.product-material")),
                    quantity = yaml.getInt("$path.quantity"),
                    tradeType = TradeType.valueOf(requireNotNull(yaml.getString("$path.trade-type"))),
                    paymentType = PaymentType.valueOf(requireNotNull(yaml.getString("$path.payment-type"))),
                    unitPrice = yaml.getDouble("$path.unit-price"),
                    totalPrice = yaml.getDouble("$path.total-price"),
                    exchangeData = yaml.getString("$path.exchange-data"),
                    exchangeMaterial = yaml.getString("$path.exchange-material"),
                    exchangeQuantity = yaml.getInt("$path.exchange-quantity"),
                    createdAt = yaml.getLong("$path.created-at"),
                )
            }.onSuccess { shops[it.key] = it }
        }
    }

    fun find(key: ShopKey): ShopRecord? = shops[key]

    fun all(): List<ShopRecord> = shops.values.toList()

    fun create(record: ShopRecord, callback: (Result<Unit>) -> Unit) {
        if (!dispatcher.execute {
                val result = runCatching {
                    check(shops.putIfAbsent(record.key, record) == null) { "shop already exists" }
                    try {
                        saveSnapshot()
                    } catch (failure: Throwable) {
                        shops.remove(record.key, record)
                        throw failure
                    }
                }
                callback(result)
            }
        ) callback(Result.failure(IllegalStateException("plugin is shutting down")))
    }

    fun update(previous: ShopRecord, replacement: ShopRecord, callback: (Result<Unit>) -> Unit) {
        if (!shops.replace(previous.key, previous, replacement)) {
            callback(Result.failure(IllegalStateException("shop changed or no longer exists")))
            return
        }
        if (!dispatcher.execute {
                val result = runCatching { saveSnapshot() }
                if (result.isFailure) shops.replace(replacement.key, replacement, previous)
                callback(result)
            }
        ) {
            shops.replace(replacement.key, replacement, previous)
            callback(Result.failure(IllegalStateException("plugin is shutting down")))
        }
    }

    fun remove(record: ShopRecord, callback: (Result<Unit>) -> Unit = {}) {
        if (!shops.remove(record.key, record)) {
            callback(Result.failure(IllegalStateException("shop changed or no longer exists")))
            return
        }
        if (!dispatcher.execute {
                val result = runCatching { saveSnapshot() }
                if (result.isFailure) shops.putIfAbsent(record.key, record)
                callback(result)
            }
        ) {
            shops.putIfAbsent(record.key, record)
            callback(Result.failure(IllegalStateException("plugin is shutting down")))
        }
    }

    private fun saveSnapshot() {
        Files.createDirectories(file.parent)
        val yaml = YamlConfiguration()
        shops.values.sortedBy { it.key.storageKey() }.forEach { record ->
            val path = "shops.${record.key.storageKey()}"
            yaml.set("$path.owner-id", record.ownerId.toString())
            yaml.set("$path.owner-name", record.ownerName)
            yaml.set("$path.product-data", record.productData)
            yaml.set("$path.product-material", record.productMaterial)
            yaml.set("$path.quantity", record.quantity)
            yaml.set("$path.trade-type", record.tradeType.name)
            yaml.set("$path.payment-type", record.paymentType.name)
            yaml.set("$path.unit-price", record.unitPrice)
            yaml.set("$path.total-price", record.totalPrice)
            yaml.set("$path.exchange-data", record.exchangeData)
            yaml.set("$path.exchange-material", record.exchangeMaterial)
            yaml.set("$path.exchange-quantity", record.exchangeQuantity)
            yaml.set("$path.created-at", record.createdAt)
        }
        val temporary = file.resolveSibling("${file.fileName}.tmp")
        Files.writeString(
            temporary,
            yaml.saveToString(),
            StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING,
            StandardOpenOption.WRITE,
        )
        try {
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
