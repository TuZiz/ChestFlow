package ym.chestFlow.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.util.UUID

class ShopKeyTest {
    @Test
    fun `storage key round trips`() {
        val key = ShopKey(UUID.randomUUID(), -12, 64, 99)
        assertEquals(key, ShopKey.parse(key.storageKey()))
    }

    @Test
    fun `invalid storage key is rejected`() {
        assertNull(ShopKey.parse("not-a-shop-key"))
    }
}
