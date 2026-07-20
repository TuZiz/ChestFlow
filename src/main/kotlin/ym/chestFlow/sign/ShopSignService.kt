package ym.chestFlow.sign

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.block.Container
import org.bukkit.block.Sign
import org.bukkit.block.data.Directional
import org.bukkit.block.sign.Side
import org.bukkit.NamespacedKey
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin
import ym.chestFlow.message.MessageService
import ym.chestFlow.model.ShopKey
import ym.chestFlow.model.ShopRecord
import ym.chestFlow.model.TradeType
import ym.chestFlow.model.PaymentType
import ym.chestFlow.service.TradeQuoteCalculator
import ym.chestFlow.storage.ShopRepository
import java.util.Base64

class ShopSignService(
    private val plugin: Plugin,
    private val repository: ShopRepository,
    private val messages: MessageService,
) {
    private val signKey = NamespacedKey(plugin, "shop-sign")

    fun start() {
        repository.all().filter { it.paymentType == PaymentType.VAULT }.forEach { ensure(it) }
    }

    fun ensureChunk(worldId: java.util.UUID, chunkX: Int, chunkZ: Int) {
        repository.all()
            .filter {
                it.paymentType == PaymentType.VAULT && it.key.worldId == worldId &&
                    (it.key.x shr 4) == chunkX && (it.key.z shr 4) == chunkZ
            }
            .forEach { ensure(it) }
    }

    @Suppress("DEPRECATION")
    fun ensure(record: ShopRecord, preferredYaw: Float? = null) {
        if (record.paymentType != PaymentType.VAULT) return
        val world = plugin.server.getWorld(record.key.worldId) ?: return
        if (!world.isChunkLoaded(record.key.x shr 4, record.key.z shr 4)) return
        val chestLocation = Location(world, record.key.x.toDouble(), record.key.y.toDouble(), record.key.z.toDouble())
        plugin.server.regionScheduler.execute(plugin, chestLocation) {
            val chest = world.getBlockAt(record.key.x, record.key.y, record.key.z)
            if (chest.state !is Container) return@execute
            val existing = adjacentSigns(chest).firstOrNull { isTagged(it, record.key) }
            val signBlock = existing ?: findEmptyFace(chest, preferredYaw)
            if (signBlock == null) {
                plugin.logger.warning("无法为商店 ${record.key.storageKey()} 放置墙牌：箱子四周没有空位。")
                return@execute
            }
            if (signBlock.type != Material.OAK_WALL_SIGN) signBlock.setType(Material.OAK_WALL_SIGN, false)
            val facing = relativeFace(chest, signBlock)
            val directional = signBlock.blockData as? Directional
            if (directional != null && facing in directional.faces) {
                directional.facing = facing
                signBlock.setBlockData(directional, false)
            }
            val sign = signBlock.state as? Sign ?: return@execute
            sign.persistentDataContainer.set(signKey, PersistentDataType.STRING, record.key.storageKey())
            sign.isWaxed = true
            sign.isEditable = false
            writeLines(sign, record)
            sign.update(true, false)
        }
    }

    fun remove(record: ShopRecord) {
        if (!plugin.isEnabled) return
        runCatching {
            plugin.server.globalRegionScheduler.execute(plugin) {
                val world = plugin.server.getWorld(record.key.worldId) ?: return@execute
                val chestLocation = Location(world, record.key.x.toDouble(), record.key.y.toDouble(), record.key.z.toDouble())
                plugin.server.regionScheduler.execute(plugin, chestLocation) {
                    val chest = world.getBlockAt(record.key.x, record.key.y, record.key.z)
                    adjacentSigns(chest)
                        .filter { isTagged(it, record.key) }
                        .forEach { it.setType(Material.AIR, false) }
                }
            }
        }
    }

    fun findShop(block: Block): ShopRecord? {
        val sign = block.state as? Sign ?: return null
        val encoded = sign.persistentDataContainer.get(signKey, PersistentDataType.STRING) ?: return null
        val key = ShopKey.parse(encoded) ?: return null
        return repository.find(key)
    }

    fun isManagedSign(block: Block): Boolean = findShop(block) != null

    private fun writeLines(sign: Sign, record: ShopRecord) {
        val product = decode(record.productData) ?: return
        val unitPrice = TradeQuoteCalculator.unitPrice(record) ?: return
        val side = sign.getSide(Side.FRONT)
        side.line(0, messages.component("sign.owner", mapOf("owner" to record.ownerName)))
        side.line(
            1,
            messages.component(
                if (record.tradeType == TradeType.SELL) "sign.sell-unit" else "sign.buy-unit",
            ),
        )
        side.line(2, withoutItalics(product.effectiveName()))
        side.line(3, messages.component("sign.unit-price", mapOf("price" to format(unitPrice))))
    }

    private fun adjacentSigns(chest: Block): List<Block> = listOf(
        chest.getRelative(BlockFace.NORTH),
        chest.getRelative(BlockFace.EAST),
        chest.getRelative(BlockFace.SOUTH),
        chest.getRelative(BlockFace.WEST),
    ).filter { it.type == Material.OAK_WALL_SIGN }

    private fun findEmptyFace(chest: Block, yaw: Float?): Block? {
        val preferred = preferredFace(yaw)
        val faces = listOfNotNull(preferred) + listOf(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST)
        return faces.distinct().asSequence()
            .map(chest::getRelative)
            .firstOrNull { it.type.isAir }
    }

    private fun isTagged(block: Block, key: ShopKey): Boolean {
        val sign = block.state as? Sign ?: return false
        return sign.persistentDataContainer.get(signKey, PersistentDataType.STRING) == key.storageKey()
    }

    private fun relativeFace(chest: Block, sign: Block): BlockFace = when {
        sign.x > chest.x -> BlockFace.EAST
        sign.x < chest.x -> BlockFace.WEST
        sign.z > chest.z -> BlockFace.SOUTH
        else -> BlockFace.NORTH
    }

    private fun preferredFace(yaw: Float?): BlockFace? {
        val value = yaw ?: return null
        val normalized = ((value % 360f) + 360f) % 360f
        val looking = when {
            normalized < 45f || normalized >= 315f -> BlockFace.SOUTH
            normalized < 135f -> BlockFace.WEST
            normalized < 225f -> BlockFace.NORTH
            else -> BlockFace.EAST
        }
        return looking.oppositeFace
    }

    private fun withoutItalics(component: Component): Component =
        component.decoration(TextDecoration.ITALIC, TextDecoration.State.FALSE)

    private fun format(value: Double): String = value.toBigDecimal().setScale(2).stripTrailingZeros().toPlainString()

    private fun decode(data: String) = runCatching {
        org.bukkit.inventory.ItemStack.deserializeBytes(Base64.getDecoder().decode(data)).apply { amount = 1 }
    }.getOrNull()
}
