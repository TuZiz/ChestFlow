package ym.chestFlow

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ShopBreakDecisionTest {
    @Test
    fun `shop removal requires sneak ownership and permission`() {
        assertEquals(ShopBreakDecision.REQUIRE_SNEAK, shopBreakDecision(false, owner = true, hasPermission = true))
        assertEquals(ShopBreakDecision.DENY, shopBreakDecision(true, owner = false, hasPermission = true))
        assertEquals(ShopBreakDecision.DENY, shopBreakDecision(true, owner = true, hasPermission = false))
        assertEquals(ShopBreakDecision.REMOVE, shopBreakDecision(true, owner = true, hasPermission = true))
    }
}
