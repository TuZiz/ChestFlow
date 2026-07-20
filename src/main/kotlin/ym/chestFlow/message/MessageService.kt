package ym.chestFlow.message

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver
import org.bukkit.command.CommandSender

class MessageService(private val values: Map<String, String>) {
    private val miniMessage = MiniMessage.miniMessage()

    fun component(
        key: String,
        text: Map<String, String> = emptyMap(),
        components: Map<String, Component> = emptyMap(),
    ): Component = render(values[key] ?: "<#FF5C5C>[$key]", text, components)

    fun render(
        template: String,
        text: Map<String, String> = emptyMap(),
        components: Map<String, Component> = emptyMap(),
    ): Component {
        val resolvers = buildList {
            text.forEach { (name, value) -> add(Placeholder.unparsed(name, value)) }
            components.forEach { (name, value) -> add(Placeholder.component(name, value)) }
        }
        return miniMessage.deserialize(template, TagResolver.resolver(resolvers))
    }

    fun send(
        receiver: CommandSender,
        key: String,
        text: Map<String, String> = emptyMap(),
        components: Map<String, Component> = emptyMap(),
    ) {
        receiver.sendMessage(component("prefix").append(component(key, text, components)))
    }
}
