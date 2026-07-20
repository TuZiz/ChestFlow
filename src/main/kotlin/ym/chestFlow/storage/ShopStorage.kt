package ym.chestFlow.storage

import ym.chestFlow.model.ShopKey
import ym.chestFlow.model.ShopRecord

interface ShopStorage {
    val description: String

    fun initialize()

    fun loadAll(): List<ShopRecord>

    fun insert(record: ShopRecord)

    fun update(record: ShopRecord)

    fun delete(key: ShopKey)

    fun replaceAll(records: Collection<ShopRecord>)
}
