package ym.chestFlow.model

import org.bukkit.Location
import org.bukkit.block.Chest
import org.bukkit.block.DoubleChest
import java.util.UUID

enum class TradeType { SELL, BUY }

enum class PaymentType { VAULT, BARTER }

data class ShopKey(
    val worldId: UUID,
    val x: Int,
    val y: Int,
    val z: Int,
) {
    fun storageKey(): String = "$worldId;$x;$y;$z"

    companion object {
        fun from(location: Location): ShopKey = ShopKey(
            worldId = requireNotNull(location.world).uid,
            x = location.blockX,
            y = location.blockY,
            z = location.blockZ,
        )

        fun fromChest(chest: Chest): ShopKey {
            val holder = chest.inventory.holder
            if (holder !is DoubleChest) return from(chest.location)
            val locations = listOfNotNull(
                (holder.leftSide as? Chest)?.location,
                (holder.rightSide as? Chest)?.location,
            )
            val canonical = locations.minWithOrNull(compareBy<Location>({ it.blockX }, { it.blockY }, { it.blockZ }))
            return from(canonical ?: chest.location)
        }

        fun parse(value: String): ShopKey? {
            val parts = value.split(';')
            if (parts.size != 4) return null
            return runCatching {
                ShopKey(UUID.fromString(parts[0]), parts[1].toInt(), parts[2].toInt(), parts[3].toInt())
            }.getOrNull()
        }
    }
}

data class ShopRecord(
    val key: ShopKey,
    val ownerId: UUID,
    val ownerName: String,
    val productData: String,
    val productMaterial: String,
    val quantity: Int,
    val tradeType: TradeType,
    val paymentType: PaymentType,
    val unitPrice: Double,
    val totalPrice: Double,
    val exchangeData: String?,
    val exchangeMaterial: String?,
    val exchangeQuantity: Int,
    val createdAt: Long,
)
