package ym.chestFlow.service

import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack

object InventoryTransactions {
    fun canTransfer(source: Inventory, target: Inventory, item: ItemStack, amount: Int): Boolean {
        val sourceCopy = source.contents.map { it?.clone() }.toMutableList()
        val targetCopy = target.contents.map { it?.clone() }.toMutableList()
        return remove(sourceCopy, item, amount) && add(targetCopy, item, amount)
    }

    fun transfer(source: Inventory, target: Inventory, item: ItemStack, amount: Int): Boolean {
        if (!canTransfer(source, target, item, amount)) return false
        removeActual(source, item, amount)
        val moved = item.clone().apply { this.amount = amount }
        check(target.addItem(moved).isEmpty()) { "inventory changed after transaction preflight" }
        return true
    }

    fun canSwap(
        first: Inventory,
        firstItem: ItemStack,
        firstAmount: Int,
        second: Inventory,
        secondItem: ItemStack,
        secondAmount: Int,
    ): Boolean {
        val firstCopy = first.contents.map { it?.clone() }.toMutableList()
        val secondCopy = second.contents.map { it?.clone() }.toMutableList()
        return remove(firstCopy, firstItem, firstAmount) &&
            remove(secondCopy, secondItem, secondAmount) &&
            add(firstCopy, secondItem, secondAmount) &&
            add(secondCopy, firstItem, firstAmount)
    }

    fun swap(
        first: Inventory,
        firstItem: ItemStack,
        firstAmount: Int,
        second: Inventory,
        secondItem: ItemStack,
        secondAmount: Int,
    ): Boolean {
        if (!canSwap(first, firstItem, firstAmount, second, secondItem, secondAmount)) return false
        removeActual(first, firstItem, firstAmount)
        removeActual(second, secondItem, secondAmount)
        check(first.addItem(secondItem.clone().apply { amount = secondAmount }).isEmpty())
        check(second.addItem(firstItem.clone().apply { amount = firstAmount }).isEmpty())
        return true
    }

    fun count(inventory: Inventory, item: ItemStack): Int = inventory.contents
        .filterNotNull()
        .filter { it.isSimilar(item) }
        .sumOf { it.amount }

    private fun remove(contents: MutableList<ItemStack?>, item: ItemStack, amount: Int): Boolean {
        var remaining = amount
        contents.indices.forEach { index ->
            val stack = contents[index] ?: return@forEach
            if (!stack.isSimilar(item)) return@forEach
            val removed = minOf(remaining, stack.amount)
            stack.amount -= removed
            remaining -= removed
            if (stack.amount == 0) contents[index] = null
            if (remaining == 0) return true
        }
        return false
    }

    private fun add(contents: MutableList<ItemStack?>, item: ItemStack, amount: Int): Boolean {
        var remaining = amount
        contents.filterNotNull().filter { it.isSimilar(item) }.forEach { stack ->
            val added = minOf(remaining, stack.maxStackSize - stack.amount)
            stack.amount += added
            remaining -= added
            if (remaining == 0) return true
        }
        contents.indices.forEach { index ->
            if (contents[index] != null) return@forEach
            val added = minOf(remaining, item.maxStackSize)
            contents[index] = item.clone().apply { this.amount = added }
            remaining -= added
            if (remaining == 0) return true
        }
        return false
    }

    private fun removeActual(inventory: Inventory, item: ItemStack, amount: Int) {
        var remaining = amount
        inventory.contents.forEachIndexed { index, stack ->
            if (remaining == 0 || stack == null || !stack.isSimilar(item)) return@forEachIndexed
            val removed = minOf(remaining, stack.amount)
            stack.amount -= removed
            remaining -= removed
            inventory.setItem(index, stack.takeUnless { it.amount == 0 })
        }
        check(remaining == 0) { "inventory changed after transaction preflight" }
    }
}
