package ym.chestFlow.service

import net.kyori.adventure.text.Component
import org.bukkit.block.Container
import org.bukkit.entity.Player
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import ym.chestFlow.economy.MoneyTransferResult
import ym.chestFlow.economy.VaultEconomyGateway
import ym.chestFlow.message.MessageService
import ym.chestFlow.model.PaymentType
import ym.chestFlow.model.ShopKey
import ym.chestFlow.model.ShopRecord
import ym.chestFlow.model.TradeType
import ym.chestFlow.platform.AsyncDispatcher
import ym.chestFlow.platform.PlayerScheduler
import ym.chestFlow.storage.ShopRepository
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

class ShopTransactionService(
    private val plugin: Plugin,
    private val repository: ShopRepository,
    private val economy: VaultEconomyGateway,
    private val dispatcher: AsyncDispatcher,
    private val playerScheduler: PlayerScheduler,
    private val messages: MessageService,
    private val prices: PriceService,
) {
    private val busy = ConcurrentHashMap.newKeySet<ShopKey>()

    fun execute(player: Player, record: ShopRecord, requestedQuantity: Int = TradeQuoteCalculator.MIN_QUANTITY) {
        if (!player.hasPermission("chestflow.trade")) {
            messages.send(player, "permission.trade")
            return
        }
        if (player.uniqueId == record.ownerId) {
            messages.send(player, "shop.owner-only")
            return
        }
        if (record.paymentType != PaymentType.VAULT) {
            messages.send(player, "shop.barter-disabled")
            return
        }
        val quote = TradeQuoteCalculator.quote(record, requestedQuantity) ?: run {
            messages.send(player, "shop.transaction-changed")
            return
        }
        val container = currentContainer(player, record.key) ?: run {
            messages.send(player, "shop.stale")
            return
        }
        val product = decode(record.productData) ?: run {
            messages.send(player, "shop.transaction-changed")
            return
        }
        executeVault(player, container.inventory, record, product, quote)
    }

    fun clear() = busy.clear()

    private fun executeVault(
        player: Player,
        chest: Inventory,
        record: ShopRecord,
        product: ItemStack,
        quote: TradeQuote,
    ) {
        if (!economy.available) {
            messages.send(player, "shop.vault-unavailable")
            return
        }
        if (!busy.add(record.key)) {
            messages.send(player, "shop.transaction-busy")
            return
        }
        val (source, target) = if (record.tradeType == TradeType.SELL) chest to player.inventory else player.inventory to chest
        if (InventoryTransactions.count(source, product) < quote.quantity) {
            busy.remove(record.key)
            messages.send(player, if (record.tradeType == TradeType.SELL) "shop.out-of-stock" else "shop.insufficient-items")
            return
        }
        if (!InventoryTransactions.canTransfer(source, target, product, quote.quantity)) {
            busy.remove(record.key)
            messages.send(player, "shop.inventory-full")
            return
        }

        val payer = if (record.tradeType == TradeType.SELL) player.name else record.ownerName
        val payee = if (record.tradeType == TradeType.SELL) record.ownerName else player.name
        if (!dispatcher.execute {
                val money = economy.transfer(payer, payee, quote.totalPrice)
                val scheduled = playerScheduler.execute(
                    player,
                    retired = {
                        if (money.success) dispatcher.execute { economy.refund(payer, payee, quote.totalPrice) }
                        busy.remove(record.key)
                    },
                ) {
                    applyVaultResult(player, record, product, quote, payer, payee, money)
                }
                if (!scheduled) {
                    // This branch is already on the IO executor, so compensate directly if scheduling was rejected.
                    if (money.success) economy.refund(payer, payee, quote.totalPrice)
                    busy.remove(record.key)
                }
            }
        ) {
            busy.remove(record.key)
            messages.send(player, "shop.economy-failed")
        }
    }

    private fun applyVaultResult(
        player: Player,
        record: ShopRecord,
        product: ItemStack,
        quote: TradeQuote,
        payer: String,
        payee: String,
        money: MoneyTransferResult,
    ) {
        try {
            if (!player.isOnline || !plugin.isEnabled) return
            if (!money.success) {
                messages.send(
                    player,
                    if (money.insufficientFunds) "shop.insufficient-money" else "shop.economy-failed",
                    mapOf("price" to prices.format(quote.totalPrice)),
                )
                return
            }
            val currentRecord = repository.find(record.key)
            val container = currentContainer(player, record.key)
            if (currentRecord != record || container == null) {
                refund(payer, payee, quote.totalPrice)
                messages.send(player, "shop.transaction-changed")
                return
            }
            val (source, target) = if (record.tradeType == TradeType.SELL) {
                container.inventory to player.inventory
            } else {
                player.inventory to container.inventory
            }
            val moved = runCatching {
                InventoryTransactions.transfer(source, target, product, quote.quantity)
            }.getOrDefault(false)
            if (!moved) {
                refund(payer, payee, quote.totalPrice)
                messages.send(player, "shop.transaction-changed")
                return
            }
            success(
                player,
                record,
                product,
                quote,
                messages.component("payment.vault", mapOf("price" to prices.format(quote.totalPrice))),
                money,
            )
        } finally {
            busy.remove(record.key)
        }
    }

    private fun refund(payer: String, payee: String, amount: Double) {
        dispatcher.execute { economy.refund(payer, payee, amount) }
    }

    private fun currentContainer(player: Player, key: ShopKey): Container? {
        if (player.world.uid != key.worldId) return null
        val location = player.location
        val distanceSquared = (location.x - key.x - 0.5) * (location.x - key.x - 0.5) +
            (location.y - key.y - 0.5) * (location.y - key.y - 0.5) +
            (location.z - key.z - 0.5) * (location.z - key.z - 0.5)
        if (distanceSquared > 64.0) return null
        return player.world.getBlockAt(key.x, key.y, key.z).state as? Container
    }

    private fun success(
        player: Player,
        record: ShopRecord,
        product: ItemStack,
        quote: TradeQuote,
        payment: Component,
        money: MoneyTransferResult,
    ) {
        if (record.tradeType == TradeType.BUY) {
            messages.send(
                player,
                "shop.transaction-success-sell",
                mapOf(
                    "quantity" to quote.quantity.toString(),
                    "amount" to prices.format(quote.totalPrice),
                    "balance" to playerBalanceAfterTrade(record.tradeType, money)?.let(prices::format).orEmpty(),
                ),
                mapOf("item" to product.effectiveName()),
            )
            return
        }
        messages.send(
            player,
            "shop.transaction-success",
            mapOf("quantity" to quote.quantity.toString()),
            mapOf("item" to product.effectiveName(), "payment" to payment),
        )
    }

    private fun decode(data: String): ItemStack? = runCatching {
        ItemStack.deserializeBytes(Base64.getDecoder().decode(data)).apply { amount = 1 }
    }.getOrNull()
}

internal fun playerBalanceAfterTrade(tradeType: TradeType, money: MoneyTransferResult): Double? =
    if (tradeType == TradeType.SELL) money.payerBalance else money.payeeBalance
