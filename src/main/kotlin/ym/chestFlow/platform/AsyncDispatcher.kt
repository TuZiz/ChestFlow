package ym.chestFlow.platform

import org.bukkit.plugin.Plugin
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

class AsyncDispatcher(plugin: Plugin) : AutoCloseable {
    private val accepting = AtomicBoolean(true)
    private val executor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "${plugin.name}-io").apply { isDaemon = true }
    }

    fun execute(task: () -> Unit): Boolean {
        if (!accepting.get()) return false
        return try {
            executor.execute(task)
            true
        } catch (_: RejectedExecutionException) {
            false
        }
    }

    override fun close() {
        accepting.set(false)
        executor.shutdown()
    }
}
