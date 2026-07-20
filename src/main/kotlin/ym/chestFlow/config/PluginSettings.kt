package ym.chestFlow.config

import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.plugin.Plugin
import ym.chestFlow.gui.GuiAction
import java.nio.file.Files
import java.io.InputStreamReader

data class ElementSpec(
    val symbol: Char,
    val material: Material,
    val name: String,
    val lore: List<String>,
    val pendingName: String?,
    val action: GuiAction,
    val sellMaterial: Material?,
    val buyMaterial: Material?,
)

data class GuiTemplate(
    val title: String,
    val shape: List<String>,
    val elements: Map<Char, ElementSpec>,
    val states: Map<String, String>,
) {
    val size: Int = shape.size * 9
    val slots: Map<Int, ElementSpec> = buildMap {
        shape.forEachIndexed { row, line ->
            line.forEachIndexed { column, symbol ->
                if (symbol != ' ') put(row * 9 + column, requireNotNull(elements[symbol]))
            }
        }
    }

    fun state(name: String): String = requireNotNull(states[name]) { "gui/main.yml: 缺少 States.$name" }
}

data class HologramSettings(
    val enabled: Boolean,
    val viewDistance: Double,
    val refreshTicks: Long,
    val itemHeight: Double,
    val animationEnabled: Boolean,
)

data class PluginSettings(
    val defaultUnitPrice: Double,
    val materialPrices: Map<Material, Double>,
    val gui: GuiTemplate,
    val shopGui: GuiTemplate,
    val messages: Map<String, String>,
    val hologram: HologramSettings,
) {
    companion object {
        private val resources = listOf("config.yml", "gui/main.yml", "gui/shop.yml", "lang/zh_cn.yml")

        fun load(plugin: Plugin): PluginSettings {
            installDefaults(plugin)
            val root = plugin.dataFolder.toPath()
            val config = YamlConfiguration.loadConfiguration(root.resolve("config.yml").toFile())
            val guiConfig = loadGui(plugin, root.resolve("gui/main.yml"), "gui/main.yml", 5)
            val shopGuiConfig = loadGui(plugin, root.resolve("gui/shop.yml"), "gui/shop.yml", 6)
            val language = loadLanguage(plugin, root.resolve("lang/zh_cn.yml"))

            val defaultPrice = config.getDouble("pricing.default-unit-price", 1.0).coerceAtLeast(0.01)
            val prices = config.getConfigurationSection("pricing.material-prices")
                ?.getKeys(false)
                ?.mapNotNull { name ->
                    Material.matchMaterial(name)?.let { it to config.getDouble("pricing.material-prices.$name") }
                }
                ?.filter { it.second > 0.0 }
                ?.toMap()
                .orEmpty()
            val hologram = HologramSettings(
                enabled = config.getBoolean("hologram.enabled", true),
                viewDistance = config.getDouble("hologram.view-distance", 32.0).coerceIn(8.0, 64.0),
                refreshTicks = config.getLong("hologram.refresh-ticks", 20L).coerceIn(5L, 200L),
                itemHeight = config.getDouble("hologram.item-height", 0.30).coerceIn(0.05, 1.5),
                animationEnabled = config.getBoolean("hologram.animation.enabled", true),
            )

            val gui = parseGui(
                guiConfig,
                "gui/main.yml",
                setOf("sell", "buy", "no-product", "create-mode", "edit-mode", "unavailable"),
            )
            val shopGui = parseGui(shopGuiConfig, "gui/shop.yml", setOf("sell", "buy", "unavailable"))
            val messages = language.getKeys(true)
                .filter { language.isString(it) }
                .associateWith { language.getString(it).orEmpty() }
            require("prefix" in messages) { "lang/zh_cn.yml: 缺少 prefix" }
            return PluginSettings(defaultPrice, prices, gui, shopGui, messages, hologram)
        }

        private fun installDefaults(plugin: Plugin) {
            val root = plugin.dataFolder.toPath()
            resources.forEach { resource ->
                val target = root.resolve(resource)
                if (Files.exists(target)) return@forEach
                Files.createDirectories(target.parent)
                val stream = requireNotNull(plugin.javaClass.classLoader.getResourceAsStream(resource)) {
                    "JAR 中缺少默认资源 $resource"
                }
                stream.use {
                    Files.copy(it, target)
                }
            }
        }

        private fun parseGui(
            config: YamlConfiguration,
            resource: String,
            requiredStates: Set<String>,
        ): GuiTemplate {
            val shape = config.getStringList("Shape")
            require(shape.size in 1..6) { "$resource: Shape 必须为 1-6 行" }
            require(shape.all { it.length == 9 }) { "$resource: Shape 每行必须恰好 9 个字符" }
            val usedSymbols = shape.flatMap { it.toList() }.filterNot { it == ' ' }.toSet()
            val elementsSection = requireNotNull(config.getConfigurationSection("Elements")) {
                "$resource: 缺少 Elements"
            }
            val definedSymbols = elementsSection.getKeys(false).map {
                require(it.length == 1) { "$resource: Elements 键 '$it' 必须是单个字符" }
                it.single()
            }.toSet()
            require(definedSymbols == usedSymbols) {
                "$resource: Shape 符号与 Elements 不一致，缺少=${usedSymbols - definedSymbols}，未使用=${definedSymbols - usedSymbols}"
            }
            val elements = usedSymbols.associateWith { symbol ->
                val path = "Elements.$symbol"
                val materialName = requireNotNull(config.getString("$path.material")) { "$resource: $path.material 缺失" }
                val material = requireNotNull(Material.matchMaterial(materialName)) {
                    "$resource: $path.material 无效: $materialName"
                }
                val actionName = config.getString("$path.action", "NONE")!!
                val action = runCatching { GuiAction.valueOf(actionName.uppercase()) }
                    .getOrElse { error("$resource: $path.action 无效: $actionName") }
                fun optionalMaterial(field: String): Material? {
                    val name = config.getString("$path.$field") ?: return null
                    return requireNotNull(Material.matchMaterial(name)) {
                        "$resource: $path.$field 无效: $name"
                    }
                }
                val sellMaterial = optionalMaterial("sell-material")
                val buyMaterial = optionalMaterial("buy-material")
                if (action == GuiAction.TOGGLE_TRADE_TYPE) {
                    require(sellMaterial != null && buyMaterial != null) {
                        "$resource: $path 必须同时配置 sell-material 和 buy-material"
                    }
                }
                ElementSpec(
                    symbol,
                    material,
                    requireNotNull(config.getString("$path.name")) { "$resource: $path.name 缺失" },
                    config.getStringList("$path.lore"),
                    config.getString("$path.pending-name"),
                    action,
                    sellMaterial,
                    buyMaterial,
                )
            }
            val title = requireNotNull(config.getString("Title")) { "$resource: 缺少 Title" }
            val statesSection = requireNotNull(config.getConfigurationSection("States")) {
                "$resource: 缺少 States"
            }
            val states = statesSection.getKeys(false).associateWith { name ->
                requireNotNull(statesSection.getString(name)) { "$resource: States.$name 必须是文本" }
            }
            requiredStates.forEach { state ->
                require(state in states) { "$resource: 缺少 States.$state" }
            }
            return GuiTemplate(title, shape, elements, states)
        }

        private fun loadGui(
            plugin: Plugin,
            file: java.nio.file.Path,
            resource: String = "gui/main.yml",
            minimumVersion: Int = 3,
        ): YamlConfiguration {
            val configured = YamlConfiguration.loadConfiguration(file.toFile())
            if (configured.getInt("Schema-Version", 0) >= minimumVersion) return configured
            plugin.logger.warning("检测到旧版 $resource，已在内存中使用 JAR 默认布局；未覆盖服务器文件。")
            val stream = requireNotNull(plugin.javaClass.classLoader.getResourceAsStream(resource)) {
                "JAR 中缺少默认资源 $resource"
            }
            return stream.use {
                YamlConfiguration.loadConfiguration(InputStreamReader(it, Charsets.UTF_8))
            }
        }

        private fun loadLanguage(plugin: Plugin, file: java.nio.file.Path): YamlConfiguration {
            val configured = YamlConfiguration.loadConfiguration(file.toFile())
            val stream = requireNotNull(plugin.javaClass.classLoader.getResourceAsStream("lang/zh_cn.yml")) {
                "JAR 中缺少默认资源 lang/zh_cn.yml"
            }
            val defaults = stream.use {
                YamlConfiguration.loadConfiguration(InputStreamReader(it, Charsets.UTF_8))
            }
            defaults.getKeys(true)
                .filter { defaults.isString(it) && !configured.contains(it) }
                .forEach { configured.set(it, defaults.getString(it)) }
            return configured
        }
    }
}
