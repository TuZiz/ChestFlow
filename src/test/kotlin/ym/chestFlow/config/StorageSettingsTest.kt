package ym.chestFlow.config

import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StorageSettingsTest {
    @Test
    fun `sqlite is the default local storage`() {
        assertEquals(StorageSettings.Sqlite("shops.db"), parseStorageSettings(YamlConfiguration()))
    }

    @Test
    fun `mysql settings are parsed without exposing the password`() {
        val config = YamlConfiguration().apply {
            set("storage.type", "mysql")
            set("storage.mysql.host", "db.example.test")
            set("storage.mysql.port", 3307)
            set("storage.mysql.database", "chestflow_test")
            set("storage.mysql.username", "chestflow")
            set("storage.mysql.password", "secret")
            set("storage.mysql.use-ssl", true)
            set("storage.mysql.timeout-millis", 7000)
        }

        val settings = parseStorageSettings(config) as StorageSettings.Mysql
        assertEquals("db.example.test", settings.host)
        assertEquals(3307, settings.port)
        assertEquals("chestflow_test", settings.database)
        assertTrue(settings.useSsl)
        assertEquals(7000, settings.timeoutMillis)
        assertTrue("secret" !in settings.toString())
    }

    @Test
    fun `unsupported storage type is rejected`() {
        val config = YamlConfiguration().apply { set("storage.type", "yaml") }
        assertThrows(IllegalStateException::class.java) { parseStorageSettings(config) }
    }
}
