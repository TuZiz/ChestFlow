package ym.chestFlow.service

import org.bukkit.Material
import java.math.BigDecimal
import java.math.RoundingMode

class PriceService(
    private val defaultUnitPrice: Double,
    private val prices: Map<Material, Double>,
) {
    fun unitPrice(material: Material): Double = money(prices[material] ?: defaultUnitPrice)

    fun recommendedPrice(material: Material): Double? = prices[material]?.let(::money)

    fun totalPrice(material: Material, quantity: Int): Double = money(unitPrice(material) * quantity)

    fun unitPrice(totalPrice: Double, quantity: Int): Double = money(totalPrice / quantity)

    fun normalize(value: Double): Double = money(value)

    fun format(value: Double): String = BigDecimal.valueOf(value)
        .setScale(2, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()

    private fun money(value: Double): Double = BigDecimal.valueOf(value)
        .setScale(2, RoundingMode.HALF_UP)
        .toDouble()
}
