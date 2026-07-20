package ym.chestFlow.storage

import org.bukkit.configuration.file.YamlConfiguration
import ym.chestFlow.model.PaymentType
import ym.chestFlow.model.ShopKey
import ym.chestFlow.model.ShopRecord
import ym.chestFlow.model.TradeType
import java.nio.file.Path
import java.util.UUID

object LegacyYamlShopLoader {
    fun load(file: Path): List<ShopRecord> {
        val yaml = YamlConfiguration.loadConfiguration(file.toFile())
        val section = yaml.getConfigurationSection("shops") ?: return emptyList()
        return section.getKeys(false).map { encodedKey ->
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
            }.getOrElse { failure ->
                throw IllegalArgumentException("旧版 shops.yml 中的商店 '$encodedKey' 无法解析", failure)
            }
        }
    }
}
