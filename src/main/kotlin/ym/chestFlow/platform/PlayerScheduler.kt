package ym.chestFlow.platform

import org.bukkit.entity.Player
import org.bukkit.plugin.IllegalPluginAccessException
import org.bukkit.plugin.Plugin

class PlayerScheduler(private val plugin: Plugin) {
    fun execute(player: Player, retired: (() -> Unit)? = null, action: () -> Unit): Boolean = try {
        player.scheduler.execute(plugin, Runnable(action), retired?.let { Runnable(it) }, 1L)
    } catch (_: IllegalPluginAccessException) {
        false
    }

    fun executeDelayed(player: Player, delayTicks: Long, retired: (() -> Unit)? = null, action: () -> Unit): Boolean = try {
        player.scheduler.runDelayed(plugin, { action() }, retired?.let { Runnable(it) }, delayTicks)
        true
    } catch (_: IllegalPluginAccessException) {
        false
    }
}
