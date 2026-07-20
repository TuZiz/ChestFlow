package ym.chestFlow.hologram

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HologramRefreshPolicyTest {
    @Test
    fun `unchanged holograms periodically respawn to heal lost client entities`() {
        val spawnedAt = 1_000_000L

        assertFalse(hologramRespawnDue(spawnedAt, spawnedAt + HOLOGRAM_SELF_HEAL_INTERVAL_NANOS - 1L))
        assertTrue(hologramRespawnDue(spawnedAt, spawnedAt + HOLOGRAM_SELF_HEAL_INTERVAL_NANOS))
    }
}
