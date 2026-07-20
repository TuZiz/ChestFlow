package ym.chestFlow.storage

import ym.chestFlow.model.ShopKey
import ym.chestFlow.model.ShopRecord
import ym.chestFlow.platform.AsyncDispatcher
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

data class ShopLoadReport(
    val count: Int,
    val migratedFromYaml: Int,
    val legacyBackup: Path?,
    val legacyBackupFailure: Throwable?,
)

class ShopRepository(
    private val storage: ShopStorage,
    private val legacyYaml: Path,
    private val dispatcher: AsyncDispatcher,
) {
    private val shops = ConcurrentHashMap<ShopKey, ShopRecord>()

    val storageDescription: String get() = storage.description

    fun load(): ShopLoadReport {
        storage.initialize()
        var records = storage.loadAll()
        var migrated = 0
        var backup: Path? = null
        var backupFailure: Throwable? = null

        if (Files.exists(legacyYaml)) {
            if (records.isEmpty()) {
                records = LegacyYamlShopLoader.load(legacyYaml)
                storage.replaceAll(records)
                migrated = records.size
            }
            runCatching { backupLegacyYaml() }
                .onSuccess { backup = it }
                .onFailure { backupFailure = it }
        }

        shops.clear()
        records.forEach { record -> shops[record.key] = record }
        return ShopLoadReport(records.size, migrated, backup, backupFailure)
    }

    fun find(key: ShopKey): ShopRecord? = shops[key]

    fun all(): List<ShopRecord> = shops.values.toList()

    fun create(record: ShopRecord, callback: (Result<Unit>) -> Unit) {
        if (!dispatcher.execute {
                val result = runCatching {
                    check(shops.putIfAbsent(record.key, record) == null) { "shop already exists" }
                    try {
                        storage.insert(record)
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
                val result = runCatching { storage.update(replacement) }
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
                val result = runCatching { storage.delete(record.key) }
                if (result.isFailure) shops.putIfAbsent(record.key, record)
                callback(result)
            }
        ) {
            shops.putIfAbsent(record.key, record)
            callback(Result.failure(IllegalStateException("plugin is shutting down")))
        }
    }

    private fun backupLegacyYaml(): Path {
        val baseName = "${legacyYaml.fileName}.legacy-backup"
        var target = legacyYaml.resolveSibling(baseName)
        if (Files.exists(target)) {
            target = legacyYaml.resolveSibling("$baseName.${System.currentTimeMillis()}")
        }
        return Files.move(legacyYaml, target)
    }
}
