package ym.chestFlow.hologram

import com.comphenix.protocol.PacketType
import com.comphenix.protocol.ProtocolManager
import com.comphenix.protocol.events.PacketContainer
import com.comphenix.protocol.utility.MinecraftReflection
import com.comphenix.protocol.wrappers.AdventureComponentConverter
import com.comphenix.protocol.wrappers.EnumWrappers
import com.comphenix.protocol.wrappers.Pair
import com.comphenix.protocol.wrappers.WrappedDataValue
import com.comphenix.protocol.wrappers.WrappedDataWatcher
import io.papermc.paper.threadedregions.scheduler.ScheduledTask
import net.kyori.adventure.text.Component
import org.bukkit.Location
import org.bukkit.block.Container
import org.bukkit.block.DoubleChest
import org.bukkit.entity.EntityType
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import ym.chestFlow.config.HologramSettings
import ym.chestFlow.message.MessageService
import ym.chestFlow.model.PaymentType
import ym.chestFlow.model.ShopKey
import ym.chestFlow.model.ShopRecord
import ym.chestFlow.model.TradeType
import ym.chestFlow.platform.PlayerScheduler
import ym.chestFlow.service.InventoryTransactions
import ym.chestFlow.service.PriceService
import ym.chestFlow.service.TradeQuoteCalculator
import ym.chestFlow.storage.ShopRepository
import java.util.Base64
import java.util.Optional
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class ShopHologramService(
    private val plugin: Plugin,
    private val protocol: ProtocolManager,
    private val repository: ShopRepository,
    private val messages: MessageService,
    private val prices: PriceService,
    private val settings: HologramSettings,
    private val playerScheduler: PlayerScheduler,
) {
    private val nextEntityId = AtomicInteger(1_900_000_000)
    private val nextViewerGeneration = AtomicLong()
    private val entityIds = ConcurrentHashMap<ShopKey, FakeEntityIds>()
    private val shown = ConcurrentHashMap<UUID, ConcurrentHashMap<ShopKey, ShownState>>()
    private val viewerGenerations = ConcurrentHashMap<UUID, Long>()
    private val packetFailureLogged = AtomicBoolean(false)
    private var refreshTask: ScheduledTask? = null

    fun start() {
        if (!settings.enabled || refreshTask != null) return
        refreshTask = plugin.server.globalRegionScheduler.runAtFixedRate(
            plugin,
            { refreshOnlinePlayers() },
            1L,
            settings.refreshTicks,
        )
    }

    fun resetViewer(player: Player) {
        val playerId = player.uniqueId
        val generation = nextViewerGeneration.incrementAndGet()
        viewerGenerations[playerId] = generation
        if (!playerScheduler.executeDelayed(player, VIEWER_RESET_DELAY_TICKS) {
                if (viewerGenerations[playerId] != generation || !plugin.isEnabled || !player.isOnline) {
                    return@executeDelayed
                }
                destroyAll(player)
                refreshPlayer(player)
            }
        ) {
            if (viewerGenerations.remove(playerId, generation)) shown.remove(playerId)
        }
    }

    fun removeViewer(playerId: UUID) {
        viewerGenerations.remove(playerId)
        shown.remove(playerId)
    }

    fun close(players: Collection<Player>) {
        refreshTask?.cancel()
        refreshTask = null
        players.forEach(::destroyAll)
        shown.clear()
        viewerGenerations.clear()
        entityIds.clear()
    }

    private fun refreshOnlinePlayers() {
        if (!plugin.isEnabled) return
        val onlineIds = HashSet<UUID>()
        plugin.server.onlinePlayers.forEach { player ->
            onlineIds += player.uniqueId
            playerScheduler.execute(player) { refreshPlayer(player) }
        }
        shown.keys.removeIf { it !in onlineIds }
        viewerGenerations.keys.removeIf { it !in onlineIds }
    }

    private fun refreshPlayer(player: Player) {
        if (!settings.enabled || !plugin.isEnabled || !player.isOnline) return
        val playerId = player.uniqueId
        val generation = viewerGenerations.computeIfAbsent(playerId) { nextViewerGeneration.incrementAndGet() }
        val location = player.location
        val distanceSquared = settings.viewDistance * settings.viewDistance
        val candidates = repository.all().filter { record ->
            record.key.worldId == location.world.uid && squaredDistance(location, record.key) <= distanceSquared
        }
        val candidateKeys = candidates.mapTo(HashSet()) { it.key }
        val viewerState = shown.computeIfAbsent(playerId) { ConcurrentHashMap() }
        viewerState.keys.filter { it !in candidateKeys }.forEach { hide(player, it, viewerState) }

        val world = player.world
        candidates.forEach { record ->
            val shopLocation = Location(world, record.key.x.toDouble(), record.key.y.toDouble(), record.key.z.toDouble())
            plugin.server.regionScheduler.execute(plugin, shopLocation) {
                val snapshot = createSnapshot(record, shopLocation)
                playerScheduler.execute(player) {
                    if (
                        viewerGenerations[playerId] != generation ||
                        shown[playerId] !== viewerState ||
                        !player.isOnline ||
                        !plugin.isEnabled
                    ) return@execute
                    if (player.world.uid != record.key.worldId || squaredDistance(player.location, record.key) > distanceSquared) {
                        hide(player, record.key, viewerState)
                        return@execute
                    }
                    if (snapshot == null) hide(player, record.key, viewerState) else show(player, snapshot, viewerState)
                }
            }
        }
    }

    private fun createSnapshot(expected: ShopRecord, shopLocation: Location): HologramSnapshot? {
        val record = repository.find(expected.key)?.takeIf { it == expected } ?: return null
        val container = shopLocation.block.state as? Container ?: return null
        val product = decode(record.productData) ?: return null
        val unitPrice = TradeQuoteCalculator.unitPrice(record) ?: return null
        val stock = InventoryTransactions.count(container.inventory, product)
        val payment = when (record.paymentType) {
            PaymentType.VAULT -> messages.component(
                "payment.vault",
                mapOf("price" to prices.format(unitPrice)),
            )
            // 旧版本以物换物记录不再提供交易或全息展示。
            PaymentType.BARTER -> return null
        }
        val title = messages.component("hologram.title", components = mapOf("item" to product.effectiveName()))
        val detail = messages.component(
            if (record.tradeType == TradeType.SELL) "hologram.sell-unit" else "hologram.buy-unit",
            mapOf("stock" to stock.toString()),
            mapOf("payment" to payment),
        )
        val inventoryHolder = container.inventory.holder
        val centerX: Double
        val centerZ: Double
        if (inventoryHolder is DoubleChest) {
            centerX = inventoryHolder.x
            centerZ = inventoryHolder.z
        } else {
            centerX = record.key.x + 0.5
            centerZ = record.key.z + 0.5
        }
        val signature = "${record.createdAt}:$stock:${record.tradeType}:${record.paymentType}:$unitPrice"
        return HologramSnapshot(record.key, centerX, record.key.y.toDouble(), centerZ, product, title, detail, signature)
    }

    private fun show(
        player: Player,
        snapshot: HologramSnapshot,
        viewerState: ConcurrentHashMap<ShopKey, ShownState>,
    ) {
        val previous = viewerState[snapshot.key]
        val nowNanos = System.nanoTime()
        val fullSpawn = previous == null || hologramRespawnDue(previous.lastSpawnNanos, nowNanos)
        if (previous?.signature == snapshot.signature && !fullSpawn) return
        val ids = entityIds.computeIfAbsent(snapshot.key) { allocateIds() }
        val sent = runPacketOperation {
            if (fullSpawn) {
                if (previous != null) sendDestroy(player, ids)
                spawnHologram(player, snapshot, ids)
            } else {
                updateDisplayedItem(player, ids.itemId, snapshot.product)
            }
            sendMetadata(player, ids.titleId, snapshot.title, small = false)
            sendMetadata(player, ids.detailId, snapshot.detail, small = false)
        }
        if (!sent) return
        if (previous == null) {
            val state = ShownState(snapshot.signature, nowNanos)
            viewerState[snapshot.key] = state
            scheduleSpawnConfirmation(player, snapshot, viewerState, state)
        } else {
            previous.signature = snapshot.signature
            if (fullSpawn) previous.lastSpawnNanos = nowNanos
        }
    }

    private fun spawnHologram(player: Player, snapshot: HologramSnapshot, ids: FakeEntityIds) {
        if (settings.animationEnabled) {
            spawnItem(
                player,
                ids.itemId,
                ids.itemUuid,
                snapshot.x,
                snapshot.y + settings.itemHeight + VIRTUAL_ITEM_HEIGHT_CORRECTION,
                snapshot.z,
            )
            sendItemMetadata(player, ids.itemId, snapshot.product)
        } else {
            spawnArmorStand(player, ids.itemId, ids.itemUuid, snapshot.x, snapshot.y + settings.itemHeight, snapshot.z)
            sendMetadata(player, ids.itemId, null, small = true)
            sendEquipment(player, ids.itemId, snapshot.product)
        }
        spawnArmorStand(player, ids.titleId, ids.titleUuid, snapshot.x, snapshot.y + TITLE_HEIGHT, snapshot.z)
        spawnArmorStand(player, ids.detailId, ids.detailUuid, snapshot.x, snapshot.y + DETAIL_HEIGHT, snapshot.z)
    }

    private fun updateDisplayedItem(player: Player, entityId: Int, product: ItemStack) {
        if (settings.animationEnabled) {
            sendItemMetadata(player, entityId, product)
        } else {
            sendEquipment(player, entityId, product)
        }
    }

    private fun scheduleSpawnConfirmation(
        player: Player,
        snapshot: HologramSnapshot,
        viewerState: ConcurrentHashMap<ShopKey, ShownState>,
        state: ShownState,
    ) {
        val playerId = player.uniqueId
        val generation = viewerGenerations[playerId] ?: return
        playerScheduler.executeDelayed(player, INITIAL_SPAWN_CONFIRMATION_DELAY_TICKS) {
            if (
                viewerGenerations[playerId] != generation ||
                shown[playerId] !== viewerState ||
                viewerState[snapshot.key] !== state ||
                state.signature != snapshot.signature ||
                repository.find(snapshot.key) == null ||
                !plugin.isEnabled ||
                !player.isOnline ||
                player.world.uid != snapshot.key.worldId ||
                squaredDistance(player.location, snapshot.key) > settings.viewDistance * settings.viewDistance
            ) return@executeDelayed
            val ids = entityIds[snapshot.key] ?: return@executeDelayed
            if (runPacketOperation {
                    sendDestroy(player, ids)
                    spawnHologram(player, snapshot, ids)
                    sendMetadata(player, ids.titleId, snapshot.title, small = false)
                    sendMetadata(player, ids.detailId, snapshot.detail, small = false)
                }
            ) {
                state.lastSpawnNanos = System.nanoTime()
            }
        }
    }

    private fun hide(player: Player, key: ShopKey, viewerState: ConcurrentHashMap<ShopKey, ShownState>) {
        if (viewerState.remove(key) == null) return
        val ids = entityIds[key] ?: return
        runPacketOperation {
            val packet = protocol.createPacket(PacketType.Play.Server.ENTITY_DESTROY)
            packet.intLists.write(0, listOf(ids.itemId, ids.titleId, ids.detailId))
            protocol.sendServerPacket(player, packet, false)
        }
    }

    private fun sendDestroy(player: Player, ids: FakeEntityIds) {
        val packet = protocol.createPacket(PacketType.Play.Server.ENTITY_DESTROY)
        packet.intLists.write(0, listOf(ids.itemId, ids.titleId, ids.detailId))
        protocol.sendServerPacket(player, packet, false)
    }

    private fun destroyAll(player: Player) {
        val state = shown.remove(player.uniqueId) ?: return
        val ids = state.keys.mapNotNull(entityIds::get)
        if (ids.isEmpty()) return
        runPacketOperation {
            val packet = protocol.createPacket(PacketType.Play.Server.ENTITY_DESTROY)
            packet.intLists.write(0, ids.flatMap { listOf(it.itemId, it.titleId, it.detailId) })
            protocol.sendServerPacket(player, packet, false)
        }
    }

    private fun spawnArmorStand(player: Player, entityId: Int, entityUuid: UUID, x: Double, y: Double, z: Double) {
        spawnEntity(player, entityId, entityUuid, EntityType.ARMOR_STAND, x, y, z)
    }

    private fun spawnItem(player: Player, entityId: Int, entityUuid: UUID, x: Double, y: Double, z: Double) {
        spawnEntity(player, entityId, entityUuid, EntityType.ITEM, x, y, z)
    }

    private fun spawnEntity(
        player: Player,
        entityId: Int,
        entityUuid: UUID,
        entityType: EntityType,
        x: Double,
        y: Double,
        z: Double,
    ) {
        val packet = protocol.createPacket(PacketType.Play.Server.SPAWN_ENTITY)
        packet.modifier.writeDefaults()
        packet.integers.write(0, entityId)
        packet.getUUIDs().write(0, entityUuid)
        packet.entityTypeModifier.write(0, entityType)
        packet.doubles.write(0, x).write(1, y).write(2, z)
        protocol.sendServerPacket(player, packet, false)
    }

    @Suppress("DEPRECATION")
    private fun sendItemMetadata(player: Player, entityId: Int, product: ItemStack) {
        val booleanSerializer = requireNotNull(WrappedDataWatcher.Registry.get(Boolean::class.javaObjectType))
        val itemSerializer = WrappedDataWatcher.Registry.getItemStackSerializer(false)
        val item = MinecraftReflection.getMinecraftItemStack(product.clone().apply { amount = 1 })
        val packet = protocol.createPacket(PacketType.Play.Server.ENTITY_METADATA)
        packet.integers.write(0, entityId)
        packet.dataValueCollectionModifier.write(
            0,
            listOf(
                WrappedDataValue(5, booleanSerializer, true),
                WrappedDataValue(8, itemSerializer, item),
            ),
        )
        protocol.sendServerPacket(player, packet, false)
    }

    @Suppress("DEPRECATION")
    private fun sendMetadata(player: Player, entityId: Int, name: Component?, small: Boolean) {
        val byteSerializer = requireNotNull(WrappedDataWatcher.Registry.get(Byte::class.javaObjectType))
        val booleanSerializer = requireNotNull(WrappedDataWatcher.Registry.get(Boolean::class.javaObjectType))
        val values = mutableListOf(
            WrappedDataValue(0, byteSerializer, 0x20.toByte()),
            WrappedDataValue(5, booleanSerializer, true),
            WrappedDataValue(15, byteSerializer, if (small) 0x11.toByte() else 0x10.toByte()),
        )
        if (name != null) {
            val component = AdventureComponentConverter.fromComponent(name).handle
            values += WrappedDataValue(
                2,
                WrappedDataWatcher.Registry.getChatComponentSerializer(true),
                Optional.of(component),
            )
            values += WrappedDataValue(3, booleanSerializer, true)
        }
        val packet = protocol.createPacket(PacketType.Play.Server.ENTITY_METADATA)
        packet.integers.write(0, entityId)
        packet.dataValueCollectionModifier.write(0, values)
        protocol.sendServerPacket(player, packet, false)
    }

    private fun sendEquipment(player: Player, entityId: Int, product: ItemStack) {
        val packet = protocol.createPacket(PacketType.Play.Server.ENTITY_EQUIPMENT)
        packet.integers.write(0, entityId)
        packet.slotStackPairLists.write(0, listOf(Pair(EnumWrappers.ItemSlot.HEAD, product.clone().apply { amount = 1 })))
        protocol.sendServerPacket(player, packet, false)
    }

    private fun allocateIds(): FakeEntityIds {
        val first = nextEntityId.getAndAdd(3)
        return FakeEntityIds(first, UUID.randomUUID(), first + 1, UUID.randomUUID(), first + 2, UUID.randomUUID())
    }

    private fun runPacketOperation(operation: () -> Unit): Boolean {
        return runCatching(operation).fold(
            onSuccess = { true },
            onFailure = { error ->
                if (packetFailureLogged.compareAndSet(false, true)) {
                    plugin.logger.severe("ProtocolLib 全息图数据包发送失败: ${error.message}")
                }
                false
            },
        )
    }

    private fun decode(data: String): ItemStack? = runCatching {
        ItemStack.deserializeBytes(Base64.getDecoder().decode(data)).apply { amount = 1 }
    }.getOrNull()

    private fun squaredDistance(location: Location, key: ShopKey): Double {
        val dx = location.x - key.x - 0.5
        val dy = location.y - key.y - 0.5
        val dz = location.z - key.z - 0.5
        return dx * dx + dy * dy + dz * dz
    }

    private data class FakeEntityIds(
        val itemId: Int,
        val itemUuid: UUID,
        val titleId: Int,
        val titleUuid: UUID,
        val detailId: Int,
        val detailUuid: UUID,
    )

    private data class HologramSnapshot(
        val key: ShopKey,
        val x: Double,
        val y: Double,
        val z: Double,
        val product: ItemStack,
        val title: Component,
        val detail: Component,
        val signature: String,
    )

    private data class ShownState(
        var signature: String,
        var lastSpawnNanos: Long,
    )

    private companion object {
        // The old small armor stand rendered its helmet above the entity origin. Preserve that visual height
        // while using QuickShop-style client-side item animation at the default 0.8 block Y offset.
        const val VIRTUAL_ITEM_HEIGHT_CORRECTION = 0.50
        const val TITLE_HEIGHT = 1.55
        const val DETAIL_HEIGHT = 1.27
        const val VIEWER_RESET_DELAY_TICKS = 5L
        const val INITIAL_SPAWN_CONFIRMATION_DELAY_TICKS = 10L
    }
}

internal const val HOLOGRAM_SELF_HEAL_INTERVAL_NANOS = 15_000_000_000L

internal fun hologramRespawnDue(lastSpawnNanos: Long, nowNanos: Long): Boolean =
    nowNanos - lastSpawnNanos >= HOLOGRAM_SELF_HEAL_INTERVAL_NANOS
