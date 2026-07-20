package ym.chestFlow.economy

import net.milkbowl.vault.economy.Economy
import org.bukkit.plugin.Plugin

data class MoneyTransferResult(
    val success: Boolean,
    val insufficientFunds: Boolean = false,
    val payerBalance: Double? = null,
    val payeeBalance: Double? = null,
)

@Suppress("DEPRECATION") // String overloads avoid creating/accessing OfflinePlayer from the IO thread.
class VaultEconomyGateway private constructor(private val economy: Economy?) {
    val available: Boolean get() = economy != null

    fun transfer(payer: String, payee: String, amount: Double): MoneyTransferResult {
        val provider = economy ?: return MoneyTransferResult(false)
        if (amount <= 0.0) return MoneyTransferResult(false)
        synchronized(provider) {
            if (!provider.has(payer, amount)) return MoneyTransferResult(false, insufficientFunds = true)
            val withdrawal = provider.withdrawPlayer(payer, amount)
            if (!withdrawal.transactionSuccess()) return MoneyTransferResult(false)
            val deposit = provider.depositPlayer(payee, amount)
            if (!deposit.transactionSuccess()) {
                provider.depositPlayer(payer, amount)
                return MoneyTransferResult(false)
            }
            return MoneyTransferResult(
                success = true,
                payerBalance = withdrawal.balance,
                payeeBalance = deposit.balance,
            )
        }
    }

    fun refund(payer: String, payee: String, amount: Double) {
        val provider = economy ?: return
        synchronized(provider) {
            val withdrawal = provider.withdrawPlayer(payee, amount)
            if (withdrawal.transactionSuccess()) provider.depositPlayer(payer, amount)
        }
    }

    companion object {
        fun discover(plugin: Plugin): VaultEconomyGateway {
            if (plugin.server.pluginManager.getPlugin("Vault") == null) return VaultEconomyGateway(null)
            return VaultEconomyGateway(plugin.server.servicesManager.getRegistration(Economy::class.java)?.provider)
        }
    }
}
