package ym.chestFlow.service

import ym.chestFlow.model.ShopRecord
import java.math.BigDecimal
import java.math.RoundingMode

data class TradeQuote(
    val quantity: Int,
    val totalPrice: Double,
)

object TradeQuoteCalculator {
    const val MIN_QUANTITY = 1
    const val MAX_QUANTITY = 64

    fun quote(record: ShopRecord, requestedQuantity: Int): TradeQuote? {
        val unitPrice = unitPrice(record) ?: return null
        val quantity = requestedQuantity.coerceIn(MIN_QUANTITY, maxQuantity(record))
        val totalPrice = BigDecimal.valueOf(unitPrice)
            .multiply(BigDecimal.valueOf(quantity.toLong()))
            .setScale(2, RoundingMode.HALF_UP)
            .max(MIN_PRICE)
            .toDouble()
        return TradeQuote(quantity, totalPrice)
    }

    fun maxQuantity(record: ShopRecord): Int {
        val unitPrice = unitPrice(record) ?: return MIN_QUANTITY
        val priceLimitedQuantity = MAX_PRICE
            .divide(BigDecimal.valueOf(unitPrice), 0, RoundingMode.FLOOR)
            .toInt()
        return priceLimitedQuantity.coerceIn(MIN_QUANTITY, MAX_QUANTITY)
    }

    fun unitPrice(record: ShopRecord): Double? {
        val stored = record.unitPrice
        if (isValidPrice(stored)) return normalize(stored)
        if (record.quantity <= 0 || !isValidPrice(record.totalPrice)) return null
        return normalize(record.totalPrice / record.quantity).takeIf(::isValidPrice)
    }

    private fun normalize(value: Double): Double = BigDecimal.valueOf(value)
        .setScale(2, RoundingMode.HALF_UP)
        .toDouble()

    private fun isValidPrice(value: Double): Boolean =
        value.isFinite() && value in MIN_PRICE.toDouble()..MAX_PRICE.toDouble()

    private val MIN_PRICE = BigDecimal("0.01")
    private val MAX_PRICE = BigDecimal("1000000000")
}
