package app.tolv.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LegacyMigrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun migratesLegacyDatabaseAndSidecars() {
        val dbDir = tempFolder.newFolder("databases")
        val legacyDb = File(dbDir, DatabaseHelper.LEGACY_DATABASE_NAME).apply { writeText("db-bytes") }
        val legacyWal = File(dbDir, "${DatabaseHelper.LEGACY_DATABASE_NAME}-wal").apply { writeText("wal-bytes") }
        val legacyShm = File(dbDir, "${DatabaseHelper.LEGACY_DATABASE_NAME}-shm").apply { writeText("shm-bytes") }
        val targetDb = File(dbDir, DatabaseHelper.DATABASE_NAME)

        val migrated = DatabaseHelper.migrateLegacyDatabaseFiles(legacyDb, targetDb)

        assertTrue(migrated)
        assertFalse(legacyDb.exists())
        assertFalse(legacyWal.exists())
        assertFalse(legacyShm.exists())
        assertEquals("db-bytes", targetDb.readText())
        assertEquals("wal-bytes", File(dbDir, "${DatabaseHelper.DATABASE_NAME}-wal").readText())
        assertEquals("shm-bytes", File(dbDir, "${DatabaseHelper.DATABASE_NAME}-shm").readText())
    }

    @Test
    fun doesNotOverwriteExistingTargetDatabase() {
        val dbDir = tempFolder.newFolder("databases")
        val legacyDb = File(dbDir, DatabaseHelper.LEGACY_DATABASE_NAME).apply { writeText("old-data") }
        val targetDb = File(dbDir, DatabaseHelper.DATABASE_NAME).apply { writeText("new-data") }

        val migrated = DatabaseHelper.migrateLegacyDatabaseFiles(legacyDb, targetDb)

        assertFalse(migrated)
        assertTrue(legacyDb.exists())
        assertEquals("old-data", legacyDb.readText())
        assertEquals("new-data", targetDb.readText())
    }

    @Test
    fun noOpWhenLegacyDatabaseDoesNotExist() {
        val dbDir = tempFolder.newFolder("databases")
        val legacyDb = File(dbDir, DatabaseHelper.LEGACY_DATABASE_NAME)
        val targetDb = File(dbDir, DatabaseHelper.DATABASE_NAME)

        val migrated = DatabaseHelper.migrateLegacyDatabaseFiles(legacyDb, targetDb)

        assertFalse(migrated)
        assertFalse(targetDb.exists())
    }
}
