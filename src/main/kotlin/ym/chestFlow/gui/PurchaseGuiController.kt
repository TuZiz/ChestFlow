package ym.chestFlow.gui

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemStack
import ym.chestFlow.config.GuiTemplate
import ym.chestFlow.message.MessageService
import ym.chestFlow.model.ShopRecord
import ym.chestFlow.model.TradeType
import ym.chestFlow.service.ShopTransactionService
import ym.chestFlow.service.TradeQuoteCalculator
import ym.chestFlow.storage.ShopRepository
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class PurchaseHolder(val sessionId: UUID) : InventoryHolder {
    lateinit var backingInventory: Inventory
    override fun getInventory(): Inventory = backingInventory
}

private data class PurchaseSession(
    val id: UUID,
    val playerId: UUID,
    val record: ShopRecord,
    val product: ItemStack,
    val allowEdit: Boolean,
    var quantity: Int = TradeQuoteCalculator.MIN_QUANTITY,
)

class PurchaseGuiController(
    private val template: GuiTemplate,
    private val messages: MessageService,
    private val repository: ShopRepository,
    private val transactions: ShopTransactionService,
    private val openEditor: (Player, ShopRecord) -> Unit,
) {
    private val sessions = ConcurrentHashMap<UUID, PurchaseSession>()

    fun open(player: Player, record: ShopRecord, allowEdit: Boolean = false) {
        if (!player.hasPermission("chestflow.use")) {
            messages.send(player, "permission.trade")
            return
        }
        val product = decode(record.productData) ?: run {
            messages.send(player, "shop.transaction-changed")
            return
        }
        if (TradeQuoteCalculator.quote(record, TradeQuoteCalculator.MIN_QUANTITY) == null) {
            messages.send(player, "shop.transaction-changed")
            return
        }
        val session = PurchaseSession(
            UUID.randomUUID(),
            player.uniqueId,
            record,
            product,
            allowEdit && record.ownerId == player.uniqueId,
        )
        sessions.put(player.uniqueId, session)?.let { previous ->
            if (player.openInventory.topInventory.holder is PurchaseHolder) player.closeInventory()
            sessions.remove(player.uniqueId, previous)
        }
        sessions[player.uniqueId] = session
        openInventory(player, session)
    }

    private fun openInventory(player: Player, session: PurchaseSession) {
        val holder = PurchaseHolder(session.id)
        val type = messages.render(template.state(if (session.record.tradeType == TradeType.SELL) "sell" else "buy"))
        val unitPrice = requireNotNull(TradeQuoteCalculator.unitPrice(session.record))
        val inventory = Bukkit.createInventory(
            holder,
            template.size,
            messages.render(
                template.title,
                components = mapOf(
                    "trade_type" to type,
                    "item" to session.product.effectiveName(),
                    "unit_payment" to messages.component(
                        "payment.vault",
                        mapOf("price" to unitPrice.toBigDecimal().stripTrailingZeros().toPlainString()),
                    ),
                ),
            ),
        )
        holder.backingInventory = inventory
        render(inventory, session)
        player.openInventory(inventory)
    }

    fun handleClick(player: Player, sessionId: UUID, rawSlot: Int, click: ClickType) {
        val session = sessions[player.uniqueId]?.takeIf { it.id == sessionId } ?: return
        when (template.slots[rawSlot]?.action ?: GuiAction.NONE) {
            GuiAction.PURCHASE_DECREASE -> {
                session.quantity = adjustQuantity(
                    session.quantity,
                    TradeQuoteCalculator.maxQuantity(session.record),
                    increase = false,
                    click,
                )
                render(player.openInventory.topInventory, session)
            }
            GuiAction.PURCHASE_INCREASE -> {
                session.quantity = adjustQuantity(
                    session.quantity,
                    TradeQuoteCalculator.maxQuantity(session.record),
                    increase = true,
                    click,
                )
                render(player.openInventory.topInventory, session)
            }
            GuiAction.PURCHASE_CONFIRM -> confirm(player, session)
            GuiAction.PURCHASE_CANCEL -> player.closeInventory()
            GuiAction.OPEN_EDIT -> openEdit(player, session)
            else -> Unit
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

    private fun confirm(player: Player, session: PurchaseSession) {
        val current = repository.find(session.record.key)
        if (current != session.record) {
            sessions.remove(player.uniqueId, session)
            player.closeInventory()
            messages.send(player, "shop.transaction-changed")
            return
        }
        sessions.remove(player.uniqueId, session)
        player.closeInventory()
        transactions.execute(player, session.record, session.quantity)
    }

    private fun openEdit(player: Player, session: PurchaseSession) {
        val current = repository.find(session.record.key)
        if (current != session.record) {
            sessions.remove(player.uniqueId, session)
            player.closeInventory()
            messages.send(player, "shop.transaction-changed")
            return
        }
        if (!session.allowEdit || current.ownerId != player.uniqueId) {
            sessions.remove(player.uniqueId, session)
            player.closeInventory()
            messages.send(player, "shop.protected")
            return
        }
        if (!player.hasPermission("chestflow.create")) {
            messages.send(player, "permission.create")
            return
        }
        sessions.remove(player.uniqueId, session)
        openEditor(player, current)
    }

    private fun render(inventory: Inventory, session: PurchaseSession) {
        val record = session.record
        val quote = requireNotNull(TradeQuoteCalculator.quote(record, session.quantity))
        val unitPrice = requireNotNull(TradeQuoteCalculator.unitPrice(record))
        val tradeType = messages.render(template.state(if (record.tradeType == TradeType.SELL) "sell" else "buy"))
        val text = mapOf(
            "quantity" to quote.quantity.toString(),
            "price" to quote.totalPrice.toBigDecimal().stripTrailingZeros().toPlainString(),
            "unit_price" to unitPrice.toBigDecimal().stripTrailingZeros().toPlainString(),
            "min_quantity" to TradeQuoteCalculator.MIN_QUANTITY.toString(),
            "max_quantity" to TradeQuoteCalculator.maxQuantity(record).toString(),
            "owner" to record.ownerName,
        )
        val components = mapOf(
            "item" to session.product.effectiveName(),
            "trade_type" to tradeType,
            "payment" to messages.component("payment.vault", mapOf("price" to text.getValue("price"))),
            "unit_payment" to messages.component("payment.vault", mapOf("price" to text.getValue("unit_price"))),
        )
        template.slots.forEach { (slot, spec) ->
            if (spec.action == GuiAction.OPEN_EDIT && !session.allowEdit) {
                val filler = ItemStack(Material.GRAY_STAINED_GLASS_PANE)
                filler.editMeta { meta -> meta.displayName(Component.empty()) }
                inventory.setItem(slot, filler)
                return@forEach
            }
            val item = if (spec.symbol == 'I') {
                session.product.clone().apply { amount = quote.quantity.coerceAtMost(maxStackSize) }
            } else {
                ItemStack(spec.material)
            }
            item.editMeta { meta ->
                meta.displayName(withoutItalics(messages.render(spec.name, text, components)))
                meta.lore(spec.lore.map { withoutItalics(messages.render(it, text, components)) })
            }
            inventory.setItem(slot, item)
        }
    }

    private fun withoutItalics(component: Component): Component =
        component.decoration(TextDecoration.ITALIC, TextDecoration.State.FALSE)

    private fun decode(data: String): ItemStack? = runCatching {
        ItemStack.deserializeBytes(Base64.getDecoder().decode(data)).apply { amount = 1 }
    }.getOrNull()
}
