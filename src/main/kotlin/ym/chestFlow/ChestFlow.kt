package ym.chestFlow

import com.comphenix.protocol.ProtocolLibrary
import org.bukkit.plugin.java.JavaPlugin
import ym.chestFlow.config.PluginSettings
import ym.chestFlow.economy.VaultEconomyGateway
import ym.chestFlow.gui.CreationGuiController
import ym.chestFlow.gui.PurchaseGuiController
import ym.chestFlow.hologram.ShopHologramService
import ym.chestFlow.message.MessageService
import ym.chestFlow.platform.AsyncDispatcher
import ym.chestFlow.platform.PlayerScheduler
import ym.chestFlow.service.PriceService
import ym.chestFlow.service.ShopTransactionService
import ym.chestFlow.sign.ShopSignService
import ym.chestFlow.storage.JdbcShopStorage
import ym.chestFlow.storage.ShopRepository
import java.util.concurrent.atomic.AtomicBoolean

data class ChestFlowRuntime(
    val messages: MessageService,
    val repository: ShopRepository,
    val gui: CreationGuiController,
    val purchaseGui: PurchaseGuiController,
    val transactions: ShopTransactionService,
    val holograms: ShopHologramService,
    val signs: ShopSignService,
)

class ChestFlow : JavaPlugin() {
    private lateinit var dispatcher: AsyncDispatcher
    private val failed = AtomicBoolean(false)

    @Volatile
    private var runtime: ChestFlowRuntime? = null

    override fun onEnable() {
        dispatcher = AsyncDispatcher(this)
        val economy = VaultEconomyGateway.discover(this)
        val protocol = ProtocolLibrary.getProtocolManager()
        val commandHandler = ChestFlowCommand({ runtime }, failed::get)
        requireNotNull(getCommand("chestflow")) { "plugin.yml 缺少 chestflow 命令声明" }.apply {
            setExecutor(commandHandler)
            tabCompleter = commandHandler
        }
        server.pluginManager.registerEvents(ChestFlowListener({ runtime }, failed::get), this)

        dispatcher.execute {
            runCatching {
                val settings = PluginSettings.load(this)
                val messages = MessageService(settings.messages)
                val prices = PriceService(settings.defaultUnitPrice, settings.materialPrices)
                val storage = JdbcShopStorage.create(dataFolder.toPath(), settings.storage)
                val repository = ShopRepository(storage, dataFolder.toPath().resolve("shops.yml"), dispatcher)
                val loadReport = repository.load()
                logger.info("ChestFlow 存储=${repository.storageDescription}，已加载商店=${loadReport.count}")
                if (loadReport.migratedFromYaml > 0) {
                    logger.info("已从 shops.yml 迁移 ${loadReport.migratedFromYaml} 个商店到 SQL 存储。")
                }
                loadReport.legacyBackupFailure?.let { failure ->
                    logger.warning("shops.yml 已读取，但备份重命名失败: ${failure.message}")
                }
                val playerScheduler = PlayerScheduler(this)
                val signs = ShopSignService(this, repository, messages)
                val transactions = ShopTransactionService(
                    this,
                    repository,
                    economy,
                    dispatcher,
                    playerScheduler,
                    messages,
                    prices,
                )
                val gui = CreationGuiController(
                    settings.gui,
                    messages,
                    prices,
                    repository,
                    economy,
                    playerScheduler,
                    signs,
                )
                val purchaseGui = PurchaseGuiController(settings.shopGui, messages, repository, transactions, gui::openEdit)
                val holograms = ShopHologramService(
                    this,
                    protocol,
                    repository,
                    messages,
                    prices,
                    settings.hologram,
                    playerScheduler,
                )
                ChestFlowRuntime(
                    messages,
                    repository,
                    gui,
                    purchaseGui,
                    transactions,
                    holograms,
                    signs,
                )
            }.onSuccess {
                runtime = it
                server.globalRegionScheduler.execute(this) {
                    if (isEnabled && runtime === it) {
                        it.holograms.start()
                        it.signs.start()
                    }
                }
                logger.info("ChestFlow 已完成异步初始化，Vault 经济=${if (economy.available) "可用" else "不可用"}")
            }.onFailure { error ->
                failed.set(true)
                logger.severe("ChestFlow 异步初始化失败: ${error.message}")
                server.globalRegionScheduler.execute(this) {
                    if (isEnabled) server.pluginManager.disablePlugin(this)
                }
            }
        }
    }

    override fun onDisable() {
        runtime?.holograms?.close(server.onlinePlayers)
        runtime?.gui?.clear()
        runtime?.purchaseGui?.clear()
        runtime?.transactions?.clear()
        runtime = null
        if (::dispatcher.isInitialized) dispatcher.close()
    }
}
