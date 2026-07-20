package ym.chestFlow.gui

import org.bukkit.event.inventory.ClickType
import ym.chestFlow.service.TradeQuoteCalculator
import java.math.BigDecimal
import java.math.RoundingMode

internal const val MAX_CONFIGURABLE_PRICE = 1_000_000_000.0

private val MIN_CONFIGURABLE_PRICE = BigDecimal("0.01")
private val RESET_CONFIGURABLE_PRICE = BigDecimal.ONE
private val MAX_CONFIGURABLE_PRICE_DECIMAL = BigDecimal("1000000000")

internal fun adjustQuantity(current: Int, maximum: Int, increase: Boolean, click: ClickType): Int {
    val upperBound = maximum.coerceAtLeast(TradeQuoteCalculator.MIN_QUANTITY)
    if (click == ClickType.SHIFT_RIGHT) {
        return if (increase) upperBound else TradeQuoteCalculator.MIN_QUANTITY
    }
    val delta = clickDelta(click) ?: return current.coerceIn(TradeQuoteCalculator.MIN_QUANTITY, upperBound)
    val adjusted = if (increase) current.toLong() + delta else current.toLong() - delta
    return adjusted.coerceIn(TradeQuoteCalculator.MIN_QUANTITY.toLong(), upperBound.toLong()).toInt()
}

internal fun adjustPrice(current: Double, increase: Boolean, click: ClickType): Double {
    if (click == ClickType.SHIFT_RIGHT) {
        if (!increase) return RESET_CONFIGURABLE_PRICE.toDouble()
        return BigDecimal.valueOf(current)
            .setScale(2, RoundingMode.HALF_UP)
            .add(BigDecimal("1000"))
            .coerceIn(MIN_CONFIGURABLE_PRICE, MAX_CONFIGURABLE_PRICE_DECIMAL)
            .toDouble()
    }
    val normalized = BigDecimal.valueOf(current)
        .setScale(2, RoundingMode.HALF_UP)
        .coerceIn(MIN_CONFIGURABLE_PRICE, MAX_CONFIGURABLE_PRICE_DECIMAL)
    val delta = clickDelta(click)?.let(BigDecimal::valueOf) ?: return normalized.toDouble()
    val adjusted = if (increase) normalized.add(delta) else normalized.subtract(delta)
    return adjusted.coerceIn(MIN_CONFIGURABLE_PRICE, MAX_CONFIGURABLE_PRICE_DECIMAL).toDouble()
}

private fun clickDelta(click: ClickType): Long? = when (click) {
    ClickType.LEFT -> 1L
    ClickType.RIGHT -> 10L
    ClickType.SHIFT_LEFT -> 100L
    else -> null
}
