package ym.chestFlow

import io.papermc.paper.event.player.AsyncChatEvent
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.player.AsyncPlayerChatEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ChatInputListenerContractTest {
    @Suppress("DEPRECATION")
    @Test
    fun `price input is cancelled before downstream chat listeners`() {
        val modern = ChestFlowListener::class.java
            .getDeclaredMethod("onPriceChat", AsyncChatEvent::class.java)
            .getAnnotation(EventHandler::class.java)
        val legacy = ChestFlowListener::class.java
            .getDeclaredMethod("onLegacyPriceChat", AsyncPlayerChatEvent::class.java)
            .getAnnotation(EventHandler::class.java)

        assertEquals(EventPriority.LOWEST, modern.priority)
        assertTrue(modern.ignoreCancelled)
        assertEquals(EventPriority.LOWEST, legacy.priority)
        assertFalse(legacy.ignoreCancelled)
    }
}
