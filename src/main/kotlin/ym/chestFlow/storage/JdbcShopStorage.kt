package ym.chestFlow.storage

import ym.chestFlow.config.StorageSettings
import ym.chestFlow.model.PaymentType
import ym.chestFlow.model.ShopKey
import ym.chestFlow.model.ShopRecord
import ym.chestFlow.model.TradeType
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Types
import java.util.Properties
import java.util.UUID

class JdbcShopStorage private constructor(
    private val spec: JdbcConnectionSpec,
) : ShopStorage {
    override val description: String get() = spec.description

    override fun initialize() {
        spec.sqliteFile?.let { Files.createDirectories(requireNotNull(it.parent)) }
        Class.forName(spec.driverClass)
        connection().use { connection ->
            if (spec.dialect == JdbcDialect.SQLITE) {
                connection.createStatement().use { statement ->
                    statement.execute("PRAGMA journal_mode=WAL")
                    statement.execute("PRAGMA synchronous=NORMAL")
                }
            }
            connection.createStatement().use { statement -> statement.execute(createTableSql()) }
        }
    }

    override fun loadAll(): List<ShopRecord> = connection().use { connection ->
        connection.prepareStatement(SELECT_ALL_SQL).use { statement ->
            statement.executeQuery().use { result ->
                buildList {
                    while (result.next()) add(result.toRecord())
                }
            }
        }
    }

    override fun insert(record: ShopRecord) {
        connection().use { connection ->
            connection.prepareStatement(INSERT_SQL).use { statement ->
                bindInsert(statement, record)
                check(statement.executeUpdate() == 1) { "shop insert affected an unexpected number of rows" }
            }
        }
    }

    override fun update(record: ShopRecord) {
        connection().use { connection ->
            connection.prepareStatement(UPDATE_SQL).use { statement ->
                val next = bindFields(statement, record, 1)
                statement.setString(next, record.key.storageKey())
                check(statement.executeUpdate() == 1) { "shop no longer exists in SQL storage" }
            }
        }
    }

    override fun delete(key: ShopKey) {
        connection().use { connection ->
            connection.prepareStatement(DELETE_SQL).use { statement ->
                statement.setString(1, key.storageKey())
                check(statement.executeUpdate() == 1) { "shop no longer exists in SQL storage" }
            }
        }
    }

    override fun replaceAll(records: Collection<ShopRecord>) {
        transaction { connection ->
            connection.createStatement().use { it.executeUpdate("DELETE FROM $TABLE") }
            connection.prepareStatement(INSERT_SQL).use { statement ->
                records.forEach { record ->
                    bindInsert(statement, record)
                    statement.addBatch()
                }
                if (records.isNotEmpty()) statement.executeBatch()
            }
        }
    }

    private fun connection(): Connection = DriverManager.getConnection(spec.url, spec.properties).apply {
        if (spec.dialect == JdbcDialect.SQLITE) {
            createStatement().use { it.execute("PRAGMA busy_timeout=5000") }
        }
    }

    private fun transaction(operation: (Connection) -> Unit) {
        connection().use { connection ->
            connection.autoCommit = false
            try {
                operation(connection)
                connection.commit()
            } catch (failure: Throwable) {
                runCatching { connection.rollback() }
                throw failure
            } finally {
                connection.autoCommit = true
            }
        }
    }

    private fun createTableSql(): String = """
        CREATE TABLE IF NOT EXISTS $TABLE (
            shop_key VARCHAR(128) PRIMARY KEY,
            world_id VARCHAR(36) NOT NULL,
            x INTEGER NOT NULL,
            y INTEGER NOT NULL,
            z INTEGER NOT NULL,
            owner_id VARCHAR(36) NOT NULL,
            owner_name VARCHAR(64) NOT NULL,
            product_data LONGTEXT NOT NULL,
            product_material VARCHAR(128) NOT NULL,
            quantity INTEGER NOT NULL,
            trade_type VARCHAR(16) NOT NULL,
            payment_type VARCHAR(16) NOT NULL,
            unit_price DOUBLE NOT NULL,
            total_price DOUBLE NOT NULL,
            exchange_data LONGTEXT NULL,
            exchange_material VARCHAR(128) NULL,
            exchange_quantity INTEGER NOT NULL,
            created_at BIGINT NOT NULL
        )${if (spec.dialect == JdbcDialect.MYSQL) " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4" else ""}
    """.trimIndent()

    private fun bindInsert(statement: PreparedStatement, record: ShopRecord) {
        statement.clearParameters()
        statement.setString(1, record.key.storageKey())
        bindFields(statement, record, 2)
    }

    private fun bindFields(statement: PreparedStatement, record: ShopRecord, start: Int): Int {
        var index = start
        statement.setString(index++, record.key.worldId.toString())
        statement.setInt(index++, record.key.x)
        statement.setInt(index++, record.key.y)
        statement.setInt(index++, record.key.z)
        statement.setString(index++, record.ownerId.toString())
        statement.setString(index++, record.ownerName)
        statement.setString(index++, record.productData)
        statement.setString(index++, record.productMaterial)
        statement.setInt(index++, record.quantity)
        statement.setString(index++, record.tradeType.name)
        statement.setString(index++, record.paymentType.name)
        statement.setDouble(index++, record.unitPrice)
        statement.setDouble(index++, record.totalPrice)
        statement.setNullableString(index++, record.exchangeData)
        statement.setNullableString(index++, record.exchangeMaterial)
        statement.setInt(index++, record.exchangeQuantity)
        statement.setLong(index++, record.createdAt)
        return index
    }

    private fun ResultSet.toRecord(): ShopRecord {
        val key = ShopKey(
            UUID.fromString(getString("world_id")),
            getInt("x"),
            getInt("y"),
            getInt("z"),
        )
        check(getString("shop_key") == key.storageKey()) { "SQL shop key does not match its coordinates" }
        return ShopRecord(
            key = key,
            ownerId = UUID.fromString(getString("owner_id")),
            ownerName = getString("owner_name"),
            productData = getString("product_data"),
            productMaterial = getString("product_material"),
            quantity = getInt("quantity"),
            tradeType = TradeType.valueOf(getString("trade_type")),
            paymentType = PaymentType.valueOf(getString("payment_type")),
            unitPrice = getDouble("unit_price"),
            totalPrice = getDouble("total_price"),
            exchangeData = getString("exchange_data"),
            exchangeMaterial = getString("exchange_material"),
            exchangeQuantity = getInt("exchange_quantity"),
            createdAt = getLong("created_at"),
        )
    }

    companion object {
        fun create(dataFolder: Path, settings: StorageSettings): JdbcShopStorage =
            JdbcShopStorage(jdbcConnectionSpec(dataFolder, settings))

        private const val TABLE = "chestflow_shops"
        private const val COLUMNS = """
            shop_key, world_id, x, y, z, owner_id, owner_name, product_data, product_material,
            quantity, trade_type, payment_type, unit_price, total_price, exchange_data,
            exchange_material, exchange_quantity, created_at
        """
        private val INSERT_SQL = """
            INSERT INTO $TABLE ($COLUMNS) VALUES (${List(18) { "?" }.joinToString(", ")})
        """.trimIndent()
        private val UPDATE_SQL = """
            UPDATE $TABLE SET
                world_id=?, x=?, y=?, z=?, owner_id=?, owner_name=?, product_data=?, product_material=?,
                quantity=?, trade_type=?, payment_type=?, unit_price=?, total_price=?, exchange_data=?,
                exchange_material=?, exchange_quantity=?, created_at=?
            WHERE shop_key=?
        """.trimIndent()
        private const val DELETE_SQL = "DELETE FROM $TABLE WHERE shop_key=?"
        private val SELECT_ALL_SQL = "SELECT $COLUMNS FROM $TABLE"
    }
}

internal enum class JdbcDialect { SQLITE, MYSQL }

internal data class JdbcConnectionSpec(
    val dialect: JdbcDialect,
    val driverClass: String,
    val url: String,
    val properties: Properties,
    val description: String,
    val sqliteFile: Path? = null,
) {
    override fun toString(): String =
        "JdbcConnectionSpec(dialect=$dialect, driverClass=$driverClass, url=$url, properties=***, " +
            "description=$description, sqliteFile=$sqliteFile)"
}

internal fun jdbcConnectionSpec(dataFolder: Path, settings: StorageSettings): JdbcConnectionSpec = when (settings) {
    is StorageSettings.Sqlite -> {
        val root = dataFolder.toAbsolutePath().normalize()
        val requested = Path.of(settings.file)
        require(!requested.isAbsolute) { "storage.sqlite.file 必须是相对于插件目录的路径" }
        val database = root.resolve(requested).normalize()
        require(database.startsWith(root) && database != root) { "storage.sqlite.file 不能越出插件目录" }
        JdbcConnectionSpec(
            dialect = JdbcDialect.SQLITE,
            driverClass = "org.sqlite.JDBC",
            url = "jdbc:sqlite:${database.toString().replace('\\', '/')}",
            properties = Properties(),
            description = "SQLite (${root.relativize(database)})",
            sqliteFile = database,
        )
    }
    is StorageSettings.Mysql -> {
        require(settings.host.matches(Regex("[A-Za-z0-9.\\-:\\[\\]]+"))) {
            "storage.mysql.host 包含不支持的字符"
        }
        val sslMode = if (settings.useSsl) "REQUIRED" else "DISABLED"
        val url = buildString {
            append("jdbc:mysql://${settings.host}:${settings.port}/${settings.database}")
            append("?useUnicode=true&characterEncoding=utf8")
            append("&serverTimezone=UTC&sslMode=$sslMode")
            append("&allowPublicKeyRetrieval=${settings.allowPublicKeyRetrieval}")
            append("&connectTimeout=${settings.timeoutMillis}&socketTimeout=${settings.timeoutMillis}")
        }
        JdbcConnectionSpec(
            dialect = JdbcDialect.MYSQL,
            driverClass = "com.mysql.cj.jdbc.Driver",
            url = url,
            properties = Properties().apply {
                setProperty("user", settings.username)
                setProperty("password", settings.password)
            },
            description = "MySQL (${settings.host}:${settings.port}/${settings.database})",
        )
    }
}

private fun PreparedStatement.setNullableString(index: Int, value: String?) {
    if (value == null) setNull(index, Types.LONGVARCHAR) else setString(index, value)
}
