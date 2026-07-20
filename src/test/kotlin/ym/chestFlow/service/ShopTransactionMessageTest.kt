package ym.chestFlow.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import ym.chestFlow.economy.MoneyTransferResult
import ym.chestFlow.model.TradeType

class ShopTransactionMessageTest {
    @Test
    fun `player balance uses the correct side of a vault transfer`() {
        val money = MoneyTransferResult(success = true, payerBalance = 75.0, payeeBalance = 125.0)

        assertEquals(75.0, playerBalanceAfterTrade(TradeType.SELL, money))
        assertEquals(125.0, playerBalanceAfterTrade(TradeType.BUY, money))
    }
}
