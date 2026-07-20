package ym.chestFlow.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import ym.chestFlow.model.PaymentType
import ym.chestFlow.model.ShopKey
import ym.chestFlow.model.ShopRecord
import ym.chestFlow.model.TradeType
import java.util.UUID

class TradeQuoteCalculatorTest {
    private val record = ShopRecord(
        key = ShopKey(UUID.randomUUID(), 1, 2, 3),
        ownerId = UUID.randomUUID(),
        ownerName = "owner",
        productData = "data",
        productMaterial = "DIAMOND",
        quantity = 8,
        tradeType = TradeType.SELL,
        paymentType = PaymentType.VAULT,
        unitPrice = 25.13,
        totalPrice = 201.0,
        exchangeData = null,
        exchangeMaterial = null,
        exchangeQuantity = 0,
        createdAt = 1L,
    )

    @Test
    fun `scales price from the stored unit price`() {
        assertEquals(TradeQuote(1, 25.13), TradeQuoteCalculator.quote(record, 1))
        assertEquals(TradeQuote(7, 175.91), TradeQuoteCalculator.quote(record, 7))
        assertEquals(TradeQuote(16, 402.08), TradeQuoteCalculator.quote(record, 16))
    }

    @Test
    fun `clamps quantity and derives legacy unit price when needed`() {
        assertEquals(TradeQuote(1, 25.13), TradeQuoteCalculator.quote(record, 0))
        assertEquals(TradeQuote(64, 1608.32), TradeQuoteCalculator.quote(record, 100))
        assertEquals(
            TradeQuote(1, 1_000_000_000.0),
            TradeQuoteCalculator.quote(record.copy(quantity = 1, unitPrice = 1_000_000_000.0, totalPrice = 1_000_000_000.0), 2),
        )
        assertEquals(25.13, TradeQuoteCalculator.unitPrice(record.copy(unitPrice = 0.0)))
        assertNull(TradeQuoteCalculator.quote(record.copy(quantity = 0, unitPrice = 0.0), 1))
        assertNull(TradeQuoteCalculator.quote(record.copy(unitPrice = Double.NaN, totalPrice = Double.NaN), 1))
    }
}
