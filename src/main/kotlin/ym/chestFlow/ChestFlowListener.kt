package ym.chestFlow

import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import io.papermc.paper.event.player.AsyncChatEvent
import org.bukkit.Material
import org.bukkit.block.Chest
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockExplodeEvent
import org.bukkit.event.block.Action
import org.bukkit.event.world.ChunkLoadEvent
import org.bukkit.event.entity.EntityExplodeEvent
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.AsyncPlayerChatEvent
import org.bukkit.event.player.PlayerChangedWorldEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerRespawnEvent
import org.bukkit.event.player.PlayerTeleportEvent
import org.bukkit.inventory.EquipmentSlot
import ym.chestFlow.gui.CreationHolder
import ym.chestFlow.gui.PurchaseHolder
import ym.chestFlow.model.ShopKey
import ym.chestFlow.model.ShopRecord

class ChestFlowListener(
    private val runtime: () -> ChestFlowRuntime?,
    private val initializationFailed: () -> Boolean,
) : Listener {
    private val miniMessage = MiniMessage.miniMessage()

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    fun onInteract(event: PlayerInteractEvent) {
        if (event.hand != EquipmentSlot.HAND) return
        val block = event.clickedBlock ?: return
        val current = runtime()
        if (isShopSignInteraction(event.action, event.player.isSneaking) && current != null) {
            val record = current.signs.findShop(block)
            if (record != null) {
                event.isCancelled = true
                current.purchaseGui.open(
                    event.player,
                    record,
                    allowEdit = isShopSignEditEntry(
                        event.action,
                        event.player.isSneaking,
                        record.ownerId == event.player.uniqueId,
                    ),
                )
                return
            }
        }
        if (event.action.isLeftClick) {
            return
        }
        if (!event.action.isRightClick) return
        val chest = block.state as? Chest ?: return
        if (current == null) {
            if (event.player.isSneaking) {
                event.isCancelled = true
                event.player.sendMessage(
                    miniMessage.deserialize(
                        if (initializationFailed()) "<#FF5C5C>ChestFlow 初始化失败，请查看控制台。"
                        else "<#FDCB6E>ChestFlow 正在异步加载，请稍后。",
                    ),
                )
            }
            return
        }

        val key = ShopKey.fromChest(chest)
        val existing = current.repository.find(key)

        // 已登记商店：店主右键打开原箱子，其他玩家普通右键打开交易 GUI。
        if (existing != null) {
            when (shopChestInteraction(event.player.isSneaking, existing.ownerId == event.player.uniqueId)) {
                ShopChestInteraction.OPEN_CONTAINER -> return
                ShopChestInteraction.BLOCK -> event.isCancelled = true
                ShopChestInteraction.OPEN_TRADE_GUI -> {
                    event.isCancelled = true
                    current.purchaseGui.open(event.player, existing)
                }
            }
            return
        }

        if (event.player.isSneaking) {
            event.isCancelled = true
            if (!event.player.hasPermission("chestflow.create")) {
                current.messages.send(event.player, "permission.create")
                return
            }
            val product = event.player.inventory.itemInMainHand
            if (product.type.isAir) {
                current.messages.send(event.player, "shop.hand-empty")
                return
            }
            current.gui.open(event.player, key, product.clone())
            return
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    fun onInventoryClick(event: InventoryClickEvent) {
        val holder = event.view.topInventory.holder
        if (holder !is CreationHolder && holder !is PurchaseHolder) return
        val player = event.whoClicked as? org.bukkit.entity.Player ?: return
        if (event.rawSlot !in 0 until event.view.topInventory.size) {
            if (event.isShiftClick || event.action == InventoryAction.COLLECT_TO_CURSOR) event.isCancelled = true
            return
        }
        event.isCancelled = true
        when (holder) {
            is CreationHolder -> runtime()?.gui?.handleClick(player, holder.sessionId, event.rawSlot)
            is PurchaseHolder -> runtime()?.purchaseGui?.handleClick(player, holder.sessionId, event.rawSlot)
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    fun onInventoryDrag(event: InventoryDragEvent) {
        val holder = event.view.topInventory.holder
        if (holder !is CreationHolder && holder !is PurchaseHolder) return
        if (event.rawSlots.any { it < event.view.topInventory.size }) event.isCancelled = true
    }

    @EventHandler
    fun onInventoryClose(event: InventoryCloseEvent) {
        when (val holder = event.view.topInventory.holder) {
            is CreationHolder -> runtime()?.gui?.close(event.player.uniqueId, holder.sessionId)
            is PurchaseHolder -> runtime()?.purchaseGui?.close(event.player.uniqueId, holder.sessionId)
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onPriceChat(event: AsyncChatEvent) {
        val intercepted = interceptPriceChat(
            event.player,
            PlainTextComponentSerializer.plainText().serialize(event.message()),
        )
        if (!intercepted) return
        event.isCancelled = true
    }

    @Suppress("DEPRECATION")
    @EventHandler(priority = EventPriority.LOWEST)
    fun onLegacyPriceChat(event: AsyncPlayerChatEvent) {
        if (!interceptPriceChat(event.player, event.message)) return
        event.isCancelled = true
    }

    private fun interceptPriceChat(player: org.bukkit.entity.Player, input: String): Boolean {
        val current = runtime() ?: return false
        return current.gui.handlePriceChat(player, input)
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        val current = runtime() ?: return
        when (val holder = event.player.openInventory.topInventory.holder) {
            is CreationHolder -> current.gui.close(event.player.uniqueId, holder.sessionId)
            is PurchaseHolder -> current.purchaseGui.close(event.player.uniqueId, holder.sessionId)
        }
        current.gui.removePlayer(event.player.uniqueId)
        current.purchaseGui.removePlayer(event.player.uniqueId)
        current.holograms.removeViewer(event.player.uniqueId)
    }

    @EventHandler
    fun onJoin(event: PlayerJoinEvent) {
        runtime()?.holograms?.resetViewer(event.player)
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onTeleport(event: PlayerTeleportEvent) {
        runtime()?.holograms?.resetViewer(event.player)
    }

    @EventHandler
    fun onChangedWorld(event: PlayerChangedWorldEvent) {
        runtime()?.holograms?.resetViewer(event.player)
    }

    @EventHandler
    fun onRespawn(event: PlayerRespawnEvent) {
        runtime()?.holograms?.resetViewer(event.player)
    }

    @EventHandler
    fun onChunkLoad(event: ChunkLoadEvent) {
        runtime()?.signs?.ensureChunk(event.world.uid, event.chunk.x, event.chunk.z)
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBreak(event: BlockBreakEvent) {
        val current = runtime() ?: return
        val signRecord = current.signs.findShop(event.block)
        if (signRecord != null) {
            handleShopBreak(event, current, signRecord, breakBlockOnSuccess = false)
            return
        }
        val chest = event.block.state as? Chest ?: return
        val record = current.repository.find(ShopKey.fromChest(chest)) ?: return
        handleShopBreak(event, current, record, breakBlockOnSuccess = true)
    }

    private fun handleShopBreak(
        event: BlockBreakEvent,
        current: ChestFlowRuntime,
        record: ShopRecord,
        breakBlockOnSuccess: Boolean,
    ) {
        val decision = shopBreakDecision(
            sneaking = event.player.isSneaking,
            owner = record.ownerId == event.player.uniqueId,
            hasPermission = event.player.hasPermission("chestflow.remove"),
        )
        when (decision) {
            ShopBreakDecision.REQUIRE_SNEAK -> {
                event.isCancelled = true
                current.messages.send(event.player, "shop.sneak-to-break")
            }
            ShopBreakDecision.DENY -> {
                event.isCancelled = true
                current.messages.send(event.player, "shop.protected")
            }
            ShopBreakDecision.REMOVE -> {
                if (!breakBlockOnSuccess) event.isCancelled = true
                current.signs.remove(record)
                current.repository.remove(record)
                current.messages.send(event.player, "shop.removed")
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    fun onBlockExplode(event: BlockExplodeEvent) = protectShops(event.blockList())

    @EventHandler(ignoreCancelled = true)
    fun onEntityExplode(event: EntityExplodeEvent) = protectShops(event.blockList())

    private fun protectShops(blocks: MutableList<org.bukkit.block.Block>) {
        val current = runtime() ?: return
        blocks.removeIf { block ->
            if (current.signs.isManagedSign(block)) return@removeIf true
            val chest = block.state as? Chest ?: return@removeIf false
            current.repository.find(ShopKey.fromChest(chest)) != null
        }
    }
}

internal fun isShopSignInteraction(action: Action, sneaking: Boolean): Boolean =
    !sneaking && (action.isLeftClick || action.isRightClick)

internal fun isShopSignEditEntry(action: Action, sneaking: Boolean, owner: Boolean): Boolean =
    owner && isShopSignInteraction(action, sneaking) && action.isRightClick

internal enum class ShopChestInteraction { OPEN_CONTAINER, BLOCK, OPEN_TRADE_GUI }

internal fun shopChestInteraction(sneaking: Boolean, owner: Boolean): ShopChestInteraction = when {
    owner -> ShopChestInteraction.OPEN_CONTAINER
    sneaking -> ShopChestInteraction.BLOCK
    else -> ShopChestInteraction.OPEN_TRADE_GUI
}

internal enum class ShopBreakDecision { REQUIRE_SNEAK, DENY, REMOVE }

internal fun shopBreakDecision(sneaking: Boolean, owner: Boolean, hasPermission: Boolean): ShopBreakDecision = when {
    !sneaking -> ShopBreakDecision.REQUIRE_SNEAK
    !owner || !hasPermission -> ShopBreakDecision.DENY
    else -> ShopBreakDecision.REMOVE
}
