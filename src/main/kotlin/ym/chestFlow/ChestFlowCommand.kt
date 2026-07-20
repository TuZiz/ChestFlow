package ym.chestFlow

import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter

class ChestFlowCommand(
    private val runtime: () -> ChestFlowRuntime?,
    private val initializationFailed: () -> Boolean,
) : CommandExecutor, TabCompleter {
    private val miniMessage = MiniMessage.miniMessage()

    override fun onCommand(
        sender: CommandSender,
        command: Command,
        label: String,
        args: Array<out String>,
    ): Boolean {
        val current = runtime()
        if (current == null) {
            sender.sendMessage(
                miniMessage.deserialize(
                    if (initializationFailed()) {
                        "<#FF7675>ChestFlow 初始化失败，请查看控制台。"
                    } else {
                        "<#FDCB6E>ChestFlow 正在异步加载，请稍后。"
                    },
                ),
            )
            return true
        }

        if (args.isEmpty() || args.singleOrNull()?.equals("help", ignoreCase = true) == true) {
            current.messages.send(sender, "command.status")
            current.messages.send(sender, "command.help-create")
            current.messages.send(sender, "command.help-trade")
            return true
        }

        current.messages.send(sender, "command.unknown", mapOf("label" to label))
        return true
    }

    override fun onTabComplete(
        sender: CommandSender,
        command: Command,
        alias: String,
        args: Array<out String>,
    ): List<String> = chestFlowCommandSuggestions(args)
}

internal fun chestFlowCommandSuggestions(args: Array<out String>): List<String> {
    if (args.size != 1) return emptyList()
    return listOf("help").filter { it.startsWith(args[0], ignoreCase = true) }
}
