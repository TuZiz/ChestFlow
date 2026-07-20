package ym.chestFlow.gui

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.block.Container
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemStack
import ym.chestFlow.config.GuiTemplate
import ym.chestFlow.economy.VaultEconomyGateway
import ym.chestFlow.message.MessageService
import ym.chestFlow.model.PaymentType
import ym.chestFlow.model.ShopKey
import ym.chestFlow.model.ShopRecord
import ym.chestFlow.model.TradeType
import ym.chestFlow.platform.PlayerScheduler
import ym.chestFlow.service.PriceService
import ym.chestFlow.service.TradeQuoteCalculator
import ym.chestFlow.sign.ShopSignService
import ym.chestFlow.storage.ShopRepository
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class GuiAction {
    NONE,
    TOGGLE_TRADE_TYPE,
    PRICE_DECREASE,
    PRICE_INCREASE,
    CONFIRM,
    CANCEL,
    PURCHASE_CONFIRM,
    PURCHASE_CANCEL,
    PURCHASE_DECREASE,
    PURCHASE_INCREASE,
    OPEN_EDIT,
    DELETE_SHOP,
}

class CreationHolder(val sessionId: UUID) : InventoryHolder {
    lateinit var backingInventory: Inventory
    override fun getInventory(): Inventory = backingInventory
}

private data class CreationSession(
    var id: UUID,
    val playerId: UUID,
    val key: ShopKey,
    val product: ItemStack,
    var tradeType: TradeType = TradeType.SELL,
    val existingRecord: ShopRecord? = null,
    var pendingAction: GuiAction? = null,
    var customUnitPrice: Double? = null,
)

class CreationGuiController(
    private val template: GuiTemplate,
    private val messages: MessageService,
    private val prices: PriceService,
    private val repository: ShopRepository,
    private val economy: VaultEconomyGateway,
    private val playerScheduler: PlayerScheduler,
    private val signs: ShopSignService,
) {
    private val sessions = ConcurrentHashMap<UUID, CreationSession>()

    fun open(player: Player, key: ShopKey, product: ItemStack) {
        val session = CreationSession(UUID.randomUUID(), player.uniqueId, key, normalized(product))
        replaceSession(player, session)
    }

    fun openEdit(player: Player, record: ShopRecord) {
        if (record.ownerId != player.uniqueId) {
            messages.send(player, "shop.protected")
            return
        }
        if (!player.hasPermission("chestflow.create")) {
            messages.send(player, "permission.create")
            return
        }
        val product = decode(record.productData) ?: run {
            messages.send(player, "shop.transaction-changed")
            return
        }
        val unitPrice = TradeQuoteCalculator.unitPrice(record) ?: run {
            messages.send(player, "shop.transaction-changed")
            return
        }
        val session = CreationSession(
            id = UUID.randomUUID(),
            playerId = player.uniqueId,
            key = record.key,
            product = product,
            tradeType = record.tradeType,
            existingRecord = record,
            customUnitPrice = unitPrice,
        )
        replaceSession(player, session)
    }

    private fun replaceSession(player: Player, session: CreationSession) {
        sessions.put(player.uniqueId, session)?.let { previous ->
            if (player.openInventory.topInventory.holder is CreationHolder) player.closeInventory()
            sessions.remove(player.uniqueId, previous)
        }
        sessions[player.uniqueId] = session
        openInventory(player, session)
    }

    private fun openInventory(player: Player, session: CreationSession) {
        session.id = UUID.randomUUID()
        val holder = CreationHolder(session.id)
        val inventory = Bukkit.createInventory(holder, template.size, title(session))
        holder.backingInventory = inventory
        render(inventory, session)
        player.openInventory(inventory)
    }

    fun handleClick(player: Player, sessionId: UUID, rawSlot: Int, click: ClickType) {
        val session = sessions[player.uniqueId]?.takeIf { it.id == sessionId } ?: return
        if (session.pendingAction != null) return
        when (template.slots[rawSlot]?.action ?: GuiAction.NONE) {
            GuiAction.NONE -> Unit
            GuiAction.TOGGLE_TRADE_TYPE -> {
                session.tradeType = if (session.tradeType == TradeType.SELL) TradeType.BUY else TradeType.SELL
                openInventory(player, session)
            }
            GuiAction.PRICE_DECREASE -> {
                session.customUnitPrice = prices.normalize(adjustPrice(unitPrice(session), increase = false, click))
                openInventory(player, session)
            }
            GuiAction.PRICE_INCREASE -> {
                session.customUnitPrice = prices.normalize(adjustPrice(unitPrice(session), increase = true, click))
                openInventory(player, session)
            }
            GuiAction.CONFIRM -> confirm(player, session)
            GuiAction.CANCEL -> player.closeInventory()
            GuiAction.DELETE_SHOP -> deleteShop(player, session)
            GuiAction.OPEN_EDIT,
            GuiAction.PURCHASE_CONFIRM,
            GuiAction.PURCHASE_CANCEL,
            GuiAction.PURCHASE_DECREASE,
            GuiAction.PURCHASE_INCREASE -> Unit
        }
    }

    fun close(playerId: UUID, sessionId: UUID) {
        val session = sessions[playerId]?.takeIf { it.id == sessionId } ?: return
        sessions.remove(playerId, session)
    }

    fun removePlayer(playerId: UUID) {
        sessions.remove(playerId)
    }

    fun clear() = sessions.clear()

    private fun confirm(player: Player, session: CreationSession) {
        if (!player.hasPermission("chestflow.create")) {
            messages.send(player, "permission.create")
            return
        }
        val currentRecord = repository.find(session.key)
        if (session.existingRecord == null && currentRecord != null) {
            messages.send(player, "shop.already-exists")
            return
        }
        if (session.existingRecord != null && currentRecord != session.existingRecord) {
            messages.send(player, "shop.stale")
            return
        }
        if (!isValidChest(player, session.key)) {
            messages.send(player, "shop.stale")
            return
        }
        if (!economy.available) {
            messages.send(player, "shop.vault-unavailable")
            return
        }

        val unitPrice = unitPrice(session)
        val record = ShopRecord(
            key = session.key,
            ownerId = player.uniqueId,
            ownerName = player.name,
            productData = encode(session.product),
            productMaterial = session.product.type.name,
            quantity = 1,
            tradeType = session.tradeType,
            paymentType = PaymentType.VAULT,
            unitPrice = unitPrice,
            totalPrice = unitPrice,
            exchangeData = null,
            exchangeMaterial = null,
            exchangeQuantity = 0,
            createdAt = session.existingRecord?.createdAt ?: System.currentTimeMillis(),
        )
        session.pendingAction = GuiAction.CONFIRM
        render(player.openInventory.topInventory, session)
        val persist: ((Result<Unit>) -> Unit) -> Unit = if (session.existingRecord == null) {
            { callback -> repository.create(record, callback) }
        } else {
            { callback -> repository.update(session.existingRecord, record, callback) }
        }
        persist { result ->
            playerScheduler.execute(player) {
                if (!player.isOnline) return@execute
                val current = sessions[player.uniqueId]?.takeIf { it.id == session.id } ?: return@execute
                if (result.isSuccess) {
                    sessions.remove(player.uniqueId, current)
                    player.closeInventory()
                    signs.ensure(record, player.location.yaw)
                    messages.send(
                        player,
                        if (session.existingRecord == null) "shop.created-unit" else "shop.updated-unit",
                        components = mapOf("item" to session.product.effectiveName(), "payment" to paymentComponent(unitPrice)),
                    )
                } else {
                    current.pendingAction = null
                    render(player.openInventory.topInventory, current)
                    messages.send(player, "shop.create-failed")
                }
            }
        }
    }

    private fun deleteShop(player: Player, session: CreationSession) {
        val expected = session.existingRecord ?: return
        if (expected.ownerId != player.uniqueId) {
            messages.send(player, "shop.protected")
            return
        }
        if (!player.hasPermission("chestflow.remove")) {
            messages.send(player, "permission.remove")
            return
        }
        if (repository.find(session.key) != expected) {
            messages.send(player, "shop.stale")
            return
        }

        session.pendingAction = GuiAction.DELETE_SHOP
        render(player.openInventory.topInventory, session)
        repository.remove(expected) { result ->
            if (result.isSuccess) signs.remove(expected)
            playerScheduler.execute(player) {
                if (!player.isOnline) return@execute
                val current = sessions[player.uniqueId]?.takeIf { it.id == session.id } ?: return@execute
                if (result.isSuccess) {
                    sessions.remove(player.uniqueId, current)
                    player.closeInventory()
                    messages.send(player, "shop.removed")
                } else {
                    current.pendingAction = null
                    render(player.openInventory.topInventory, current)
                    messages.send(player, "shop.remove-failed")
                }
            }
        }
    }

    private fun render(inventory: Inventory, session: CreationSession) {
        val recommendedPrice = prices.recommendedPrice(session.product.type)
        val currentPrice = unitPrice(session)
        val text = mapOf(
            "recommended_price" to (recommendedPrice?.let(prices::format) ?: "暂无推荐价"),
            "price" to prices.format(currentPrice),
        )
        val tradeType = messages.render(template.state(if (session.tradeType == TradeType.SELL) "sell" else "buy"))
        val components = mapOf(
            "item" to session.product.effectiveName(),
            "trade_type" to tradeType,
            "payment" to paymentComponent(currentPrice),
            "mode" to modeComponent(session),
        )
        template.slots.forEach { (slot, spec) ->
            if (!isConfigurationElementVisible(spec.action, editing = session.existingRecord != null)) {
                if (spec.action == GuiAction.DELETE_SHOP) {
                    val border = requireNotNull(template.elements['#']) {
                        "gui/main.yml: 缺少边框元素 #"
                    }
                    val filler = ItemStack(border.material)
                    filler.editMeta { meta ->
                        meta.displayName(withoutItalics(messages.render(border.name, text, components)))
                        meta.lore(border.lore.map { line -> withoutItalics(messages.render(line, text, components)) })
                    }
                    inventory.setItem(slot, filler)
                } else {
                    inventory.setItem(slot, null)
                }
                return@forEach
            }
            val pending = session.pendingAction == spec.action
            val item = if (spec.symbol == 'T') {
                session.product.clone().apply { amount = 1 }
            } else if (pending) {
                ItemStack(Material.CLOCK)
            } else if (spec.action == GuiAction.TOGGLE_TRADE_TYPE) {
                ItemStack(
                    requireNotNull(
                        if (session.tradeType == TradeType.SELL) spec.sellMaterial else spec.buyMaterial,
                    ) { "gui/main.yml: ${spec.symbol} 缺少当前交易模式材质" },
                )
            } else {
                ItemStack(spec.material)
            }
            item.editMeta { meta ->
                val displayName = if (pending) {
                    messages.render(requireNotNull(spec.pendingName) { "gui/main.yml: ${spec.symbol} 按钮缺少 pending-name" })
                } else {
                    messages.render(spec.name, text, components)
                }
                meta.displayName(withoutItalics(displayName))
                meta.lore(spec.lore.map { line -> withoutItalics(messages.render(line, text, components)) })
            }
            inventory.setItem(slot, item)
        }
    }

    private fun paymentComponent(totalPrice: Double): Component = messages.component(
        "payment.vault",
        mapOf("price" to prices.format(totalPrice)),
    )

    private fun title(session: CreationSession): Component {
        val currentPrice = unitPrice(session)
        val tradeType = messages.render(template.state(if (session.tradeType == TradeType.SELL) "sell" else "buy"))
        return messages.render(
            template.title,
            text = mapOf("price" to prices.format(currentPrice)),
            components = mapOf(
                "mode" to modeComponent(session),
                "trade_type" to tradeType,
                "payment" to paymentComponent(currentPrice),
            ),
        )
    }

    private fun modeComponent(session: CreationSession): Component =
        messages.render(template.state(if (session.existingRecord == null) "create-mode" else "edit-mode"))

    private fun isValidChest(player: Player, key: ShopKey): Boolean {
        if (player.world.uid != key.worldId) return false
        val location = player.location
        val centerX = key.x + 0.5
        val centerY = key.y + 0.5
        val centerZ = key.z + 0.5
        val distanceSquared = (location.x - centerX) * (location.x - centerX) +
            (location.y - centerY) * (location.y - centerY) +
            (location.z - centerZ) * (location.z - centerZ)
        return distanceSquared <= 64.0 && player.world.getBlockAt(key.x, key.y, key.z).state is Container
    }

    private fun normalized(item: ItemStack): ItemStack = item.clone().apply { amount = 1 }

    private fun withoutItalics(component: Component): Component =
        component.decoration(TextDecoration.ITALIC, TextDecoration.State.FALSE)

    private fun unitPrice(session: CreationSession): Double =
        session.customUnitPrice ?: prices.unitPrice(session.product.type)

    private fun encode(item: ItemStack): String = Base64.getEncoder().encodeToString(item.serializeAsBytes())

    private fun decode(data: String): ItemStack? = runCatching {
        ItemStack.deserializeBytes(Base64.getDecoder().decode(data)).apply { amount = 1 }
    }.getOrNull()
}

internal fun isConfigurationElementVisible(action: GuiAction, editing: Boolean): Boolean = when (action) {
    GuiAction.DELETE_SHOP -> editing
    GuiAction.CANCEL -> !editing
    else -> true
}
