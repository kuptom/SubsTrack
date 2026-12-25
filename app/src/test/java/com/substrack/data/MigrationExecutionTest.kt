package com.substrack.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteTransactionListener
import android.os.CancellationSignal
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.sqlite.db.SupportSQLiteStatement
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.Types
import java.util.Locale

/**
 * Executes the REAL Room migration objects ([SubscriptionDatabase.Companion]
 * MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18) against a real SQLite engine
 * (org.xerial:sqlite-jdbc) on a plain JVM — no Robolectric.
 *
 * Strategy:
 * - The "before" database is built from the exported Room schema JSONs
 *   (app/schemas/com.substrack.data.SubscriptionDatabase/<N>.json): every entity
 *   createSql + index createSql is executed verbatim (with ${TABLE_NAME} substituted).
 * - Fixture rows with non-default values (Czech diacritics, NULLs, reminder config,
 *   currency, dates) are inserted, including a notification_history row whose FK
 *   references subscriptions.
 * - The migration's `migrate(SupportSQLiteDatabase)` is driven through [JdbcSupportDb],
 *   a fake SupportSQLiteDatabase whose execSQL delegates to JDBC.
 * - Foreign keys are OFF, mirroring the production Android/Room environment:
 *   AOSP SQLiteDatabaseConfiguration.foreignKeyConstraintsEnabled defaults to false
 *   and Room's RoomOpenHelper.onConfigure does not enable FK enforcement.
 *
 * After each migration the resulting schema is compared against the (N+1).json
 * entity definitions (PRAGMA table_info: column names, declared types, NOT NULL),
 * data preservation is asserted row-by-row, FK integrity is checked
 * (PRAGMA foreign_key_list / foreign_key_check) and PRAGMA integrity_check must
 * return 'ok'.
 */
class MigrationExecutionTest {

    // ------------------------------------------------------------------
    // Fake SupportSQLiteDatabase backed by JDBC
    // ------------------------------------------------------------------

    /**
     * Minimal [SupportSQLiteDatabase] implementation (it is an interface in
     * androidx.sqlite 2.4.0) that delegates execSQL to a JDBC connection.
     * The 15→18 migrations only use execSQL(String); everything else throws.
     */
    private class JdbcSupportDb(private val conn: Connection) : SupportSQLiteDatabase {

        private fun unsupported(name: String): Nothing =
            throw UnsupportedOperationException("SupportSQLiteDatabase.$name is not used by these migrations")

        override fun execSQL(sql: String) {
            conn.createStatement().use { it.execute(sql) }
        }

        override fun execSQL(sql: String, bindArgs: Array<out Any?>) {
            val stmt = conn.prepareStatement(sql)
            try {
                bindArgs.forEachIndexed { i, arg ->
                    when (arg) {
                        null -> stmt.setNull(i + 1, Types.NULL)
                        is Long -> stmt.setLong(i + 1, arg)
                        is Int -> stmt.setLong(i + 1, arg.toLong())
                        is Double -> stmt.setDouble(i + 1, arg)
                        is String -> stmt.setString(i + 1, arg)
                        is ByteArray -> stmt.setBytes(i + 1, arg)
                        else -> stmt.setObject(i + 1, arg)
                    }
                }
                stmt.execute()
            } finally {
                stmt.close()
            }
        }

        override val isOpen: Boolean get() = !conn.isClosed
        override val isReadOnly: Boolean get() = false
        override fun inTransaction(): Boolean = !conn.autoCommit
        override val isDbLockedByCurrentThread: Boolean get() = false
        override fun yieldIfContendedSafely(): Boolean = false
        override fun yieldIfContendedSafely(sleepAfterIdleMs: Long): Boolean = false
        override fun needUpgrade(newVersion: Int): Boolean = false
        override val path: String get() = ":memory:"
        override fun close() {
            if (!conn.isClosed) conn.close()
        }

        // --- everything below is unused by these migrations ---
        override var version: Int = 0
        override val maximumSize: Long get() = unsupported("maximumSize")
        override fun setMaximumSize(numBytes: Long): Long = unsupported("setMaximumSize")
        override var pageSize: Long = 0L
        override val attachedDbs: List<android.util.Pair<String, String>>? get() = unsupported("attachedDbs")
        override fun compileStatement(sql: String): SupportSQLiteStatement = unsupported("compileStatement")
        override fun beginTransaction() = unsupported("beginTransaction")
        override fun beginTransactionNonExclusive() = unsupported("beginTransactionNonExclusive")
        override fun beginTransactionWithListener(transactionListener: SQLiteTransactionListener) = unsupported("beginTransactionWithListener")
        override fun beginTransactionWithListenerNonExclusive(transactionListener: SQLiteTransactionListener) = unsupported("beginTransactionWithListenerNonExclusive")
        override fun endTransaction() = unsupported("endTransaction")
        override fun setTransactionSuccessful() = unsupported("setTransactionSuccessful")
        override fun query(query: String): Cursor = unsupported("query")
        override fun query(query: String, bindArgs: Array<out Any?>): Cursor = unsupported("query")
        override fun query(query: SupportSQLiteQuery): Cursor = unsupported("query")
        override fun query(query: SupportSQLiteQuery, cancellationSignal: CancellationSignal?): Cursor = unsupported("query")
        override fun insert(table: String, conflictAlgorithm: Int, initialValues: ContentValues): Long = unsupported("insert")
        override fun delete(table: String, whereClause: String?, whereArgs: Array<out Any?>?): Int = unsupported("delete")
        override fun update(table: String, conflictAlgorithm: Int, initialValues: ContentValues, whereClause: String?, whereArgs: Array<out Any?>?): Int = unsupported("update")
        override fun setLocale(locale: Locale) = unsupported("setLocale")
        override fun setMaxSqlCacheSize(cacheSize: Int) = unsupported("setMaxSqlCacheSize")
        override fun setForeignKeyConstraintsEnabled(enable: Boolean) = unsupported("setForeignKeyConstraintsEnabled")
        override fun enableWriteAheadLogging(): Boolean = unsupported("enableWriteAheadLogging")
        override fun disableWriteAheadLogging() = unsupported("disableWriteAheadLogging")
        override val isWriteAheadLoggingEnabled: Boolean get() = unsupported("isWriteAheadLoggingEnabled")
        override val isDatabaseIntegrityOk: Boolean get() = unsupported("isDatabaseIntegrityOk")
    }

    // ------------------------------------------------------------------
    // Schema JSON parsing (Gson is already a project dependency)
    // ------------------------------------------------------------------

    private data class FieldJson(val columnName: String, val affinity: String, val notNull: Boolean)
    private data class IndexJson(val name: String, val createSql: String)
    private data class EntityJson(
        val tableName: String,
        val createSql: String,
        val fields: List<FieldJson>,
        val indices: List<IndexJson>
    )
    private data class DbJson(val version: Int, val entities: List<EntityJson>)
    private data class RootJson(val database: DbJson)

    private data class ColInfo(val name: String, val type: String, val notNull: Boolean)

    /** Locate the exported schemas directory, tolerating different test working directories. */
    private fun schemasDir(): File {
        val relative = File("schemas/com.substrack.data.SubscriptionDatabase")
        val relativeAlt = File("app/schemas/com.substrack.data.SubscriptionDatabase")
        for (candidate in listOf(relative, relativeAlt)) {
            if (candidate.isDirectory) return candidate
        }
        var dir: File? = File(".").canonicalFile
        while (dir != null) {
            val candidate = File(dir, "app/schemas/com.substrack.data.SubscriptionDatabase")
            if (candidate.isDirectory) return candidate
            dir = dir.parentFile
        }
        throw IllegalStateException("Exported schemas directory not found")
    }

    private fun loadSchema(version: Int): RootJson {
        val file = File(schemasDir(), "$version.json")
        assertTrue("Schema JSON for version $version must exist: ${file.absolutePath}", file.isFile)
        return Gson().fromJson(file.readText(), RootJson::class.java)
    }

    // ------------------------------------------------------------------
    // JDBC helpers
    // ------------------------------------------------------------------

    private fun openDb(): Connection {
        val conn = DriverManager.getConnection("jdbc:sqlite::memory:")
        // Mirror production: Android/Room run with foreign key enforcement OFF
        // (AOSP default; Room's RoomOpenHelper does not enable it, and this app
        // never calls setForeignKeyConstraintsEnabled). PRAGMA foreign_keys is a
        // no-op inside a transaction, so it must be set right after opening.
        conn.createStatement().use { it.execute("PRAGMA foreign_keys=OFF") }
        return conn
    }

    /** Build the "before" database for [version] from the exported schema JSON. */
    private fun buildDbFromSchema(version: Int): Connection {
        val conn = openDb()
        val schema = loadSchema(version)
        assertEquals("Schema JSON version mismatch", version, schema.database.version)
        for (entity in schema.database.entities) {
            conn.createStatement().use {
                it.execute(entity.createSql.replace("\${TABLE_NAME}", entity.tableName))
            }
            for (idx in entity.indices) {
                conn.createStatement().use {
                    it.execute(idx.createSql.replace("\${TABLE_NAME}", entity.tableName))
                }
            }
        }
        return conn
    }

    private fun exec(conn: Connection, sql: String) {
        conn.createStatement().use { it.execute(sql) }
    }

    private fun tableInfo(conn: Connection, table: String): List<ColInfo> {
        val out = mutableListOf<ColInfo>()
        conn.createStatement().use { st ->
            val rs = st.executeQuery("PRAGMA table_info($table)")
            while (rs.next()) {
                out += ColInfo(
                    name = rs.getString("name"),
                    type = rs.getString("type"),
                    notNull = rs.getInt("notnull") != 0
                )
            }
        }
        return out
    }

    private fun tableExists(conn: Connection, table: String): Boolean {
        conn.createStatement().use { st ->
            val rs = st.executeQuery(
                "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='$table'"
            )
            rs.next()
            return rs.getInt(1) > 0
        }
    }

    private fun indexNames(conn: Connection, table: String): List<String> {
        val out = mutableListOf<String>()
        conn.createStatement().use { st ->
            val rs = st.executeQuery("PRAGMA index_list($table)")
            while (rs.next()) out += rs.getString("name")
        }
        return out
    }

    private fun rowsAsMaps(conn: Connection, table: String, orderBy: String): List<Map<String, Any?>> {
        val out = mutableListOf<Map<String, Any?>>()
        conn.createStatement().use { st ->
            val rs = st.executeQuery("SELECT * FROM $table ORDER BY $orderBy")
            val meta = rs.metaData
            val cols = (1..meta.columnCount).map { meta.getColumnName(it) }
            while (rs.next()) {
                out += cols.associateWith { c -> rs.getObject(c) }
            }
        }
        return out
    }

    private fun integrityOk(conn: Connection) {
        conn.createStatement().use { st ->
            val rs = st.executeQuery("PRAGMA integrity_check")
            assertTrue("PRAGMA integrity_check must return 'ok'", rs.next())
            assertEquals("ok", rs.getString(1))
        }
    }

    private fun foreignKeyCheckViolations(conn: Connection): List<String> {
        val out = mutableListOf<String>()
        conn.createStatement().use { st ->
            val rs = st.executeQuery("PRAGMA foreign_key_check")
            while (rs.next()) {
                out += "table=${rs.getString("table")} rowid=${rs.getLong("rowid")} parent=${rs.getString("parent")}"
            }
        }
        return out
    }

    /** Assert a table's live schema matches the entity definition in <version>.json. */
    private fun assertTableMatchesSchema(conn: Connection, schemaVersion: Int, tableName: String) {
        val schema = loadSchema(schemaVersion)
        val entity = schema.database.entities.firstOrNull { it.tableName == tableName }
        assertNotNull("Entity '$tableName' must exist in ${schemaVersion}.json", entity)
        val expected = entity!!.fields
        val actual = tableInfo(conn, tableName)
        assertEquals(
            "Column count of '$tableName' must match ${schemaVersion}.json",
            expected.size, actual.size
        )
        expected.forEachIndexed { i, f ->
            assertEquals("Column #${i + 1} name of '$tableName'", f.columnName, actual[i].name)
            assertEquals("Column '${f.columnName}' declared type", f.affinity, actual[i].type)
            assertEquals("Column '${f.columnName}' NOT NULL", f.notNull, actual[i].notNull)
        }
    }

    // ------------------------------------------------------------------
    // Migration discovery (reflection over companion getter methods)
    // ------------------------------------------------------------------

    private fun companionMigrations(): List<Migration> {
        val companion = SubscriptionDatabase::class.java.getDeclaredField("Companion").get(null)
        return companion.javaClass.declaredMethods
            .filter { Migration::class.java.isAssignableFrom(it.returnType) }
            .map { it.invoke(companion) as Migration }
    }

    private fun migration(from: Int, to: Int): Migration {
        val m = companionMigrations()
            .firstOrNull { it.startVersion == from && it.endVersion == to }
        assertNotNull(
            "MIGRATION_${from}_$to must be exposed on SubscriptionDatabase.Companion " +
                "(found: " + companionMigrations().map { "${it.startVersion}->${it.endVersion}" } + ")",
            m
        )
        return m!!
    }

    /**
     * Run a migration inside a transaction, mirroring RoomOpenHelper.onUpgrade.
     *
     * Note: Room actually runs ALL pending migrations in a single transaction,
     * while this helper commits after each individual migration. That difference
     * is harmless for these table-rebuild migrations (each step is self-contained
     * and idempotent within its own scope), but it means the test does not
     * reproduce Room's all-or-nothing multi-migration transaction semantics.
     */
    private fun runMigration(conn: Connection, migration: Migration) {
        conn.autoCommit = false
        try {
            migration.migrate(JdbcSupportDb(conn))
            conn.commit()
        } catch (t: Throwable) {
            conn.rollback()
            throw t
        } finally {
            conn.autoCommit = true
        }
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    /**
     * Two subscriptions with non-default values (Czech diacritics, NULLs,
     * reminder config, currency, dates): id=1 active, id=2 inactive.
     * Columns are the v15 ones (is_active).
     */
    private fun insertV15Subscriptions(conn: Connection) {
        conn.prepareStatement(
            "INSERT INTO subscriptions (id, name, payment_amount, is_active, start_date, " +
                "payment_frequency, contract_duration_type, contract_duration_value, contract_end_date, " +
                "icon, currency, dismissed_until, last_notified_date, reminders_enabled, " +
                "reminder_type, custom_reminder_days) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
        ).use { st ->
            // Row 1: active, everything populated
            st.setLong(1, 1L)
            st.setString(2, "Účetní software ČESKÁ")
            st.setDouble(3, 249.99)
            st.setLong(4, 1L)
            st.setLong(5, 1700000000000L)
            st.setString(6, "MONTHLY")
            st.setString(7, "MONTHS")
            st.setLong(8, 12L)
            st.setLong(9, 1730000000000L)
            st.setString(10, "netflix")
            st.setString(11, "CZK")
            st.setLong(12, 1710000000000L)
            st.setLong(13, 1705000000000L)
            st.setLong(14, 1L)
            st.setString(15, "CUSTOM")
            st.setLong(16, 45L)
            st.executeUpdate()
            // Row 2: inactive, several NULLs
            st.setLong(1, 2L)
            st.setString(2, "Pojištění ŘÁD")
            st.setDouble(3, 15.5)
            st.setLong(4, 0L)
            st.setLong(5, 1600000000000L)
            st.setString(6, "YEARLY")
            st.setString(7, "YEARS")
            st.setLong(8, 1L)
            st.setNull(9, Types.INTEGER)
            st.setString(10, "")
            st.setString(11, "EUR")
            st.setNull(12, Types.INTEGER)
            st.setNull(13, Types.INTEGER)
            st.setLong(14, 0L)
            st.setString(15, "TWO_WEEKS")
            st.setNull(16, Types.INTEGER)
            st.executeUpdate()
        }
    }

    /** Same two rows but with the v16+ `status` column instead of `is_active`. */
    private fun insertV16PlusSubscriptions(conn: Connection) {
        conn.prepareStatement(
            "INSERT INTO subscriptions (id, name, payment_amount, status, start_date, " +
                "payment_frequency, contract_duration_type, contract_duration_value, contract_end_date, " +
                "icon, currency, dismissed_until, last_notified_date, reminders_enabled, " +
                "reminder_type, custom_reminder_days) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
        ).use { st ->
            st.setLong(1, 1L)
            st.setString(2, "Účetní software ČESKÁ")
            st.setDouble(3, 249.99)
            st.setString(4, "ACTIVE")
            st.setLong(5, 1700000000000L)
            st.setString(6, "MONTHLY")
            st.setString(7, "MONTHS")
            st.setLong(8, 12L)
            st.setLong(9, 1730000000000L)
            st.setString(10, "netflix")
            st.setString(11, "CZK")
            st.setLong(12, 1710000000000L)
            st.setLong(13, 1705000000000L)
            st.setLong(14, 1L)
            st.setString(15, "CUSTOM")
            st.setLong(16, 45L)
            st.executeUpdate()
            st.setLong(1, 2L)
            st.setString(2, "Pojištění ŘÁD")
            st.setDouble(3, 15.5)
            st.setString(4, "TERMINATED")
            st.setLong(5, 1600000000000L)
            st.setString(6, "YEARLY")
            st.setString(7, "YEARS")
            st.setLong(8, 1L)
            st.setNull(9, Types.INTEGER)
            st.setString(10, "")
            st.setString(11, "EUR")
            st.setNull(12, Types.INTEGER)
            st.setNull(13, Types.INTEGER)
            st.setLong(14, 0L)
            st.setString(15, "TWO_WEEKS")
            st.setNull(16, Types.INTEGER)
            st.executeUpdate()
        }
    }

    /** One notification_history row referencing subscription id=1 (FK integrity fixture). */
    private fun insertNotificationHistory(conn: Connection) {
        conn.prepareStatement(
            "INSERT INTO notification_history (id, subscription_id, phase, sent_at, acknowledged, " +
                "user_action, snooze_until, action_details, dismiss_duration, channel_id) " +
                "VALUES (?,?,?,?,?,?,?,?,?,?)"
        ).use { st ->
            st.setLong(1, 1L)
            st.setLong(2, 1L)
            st.setString(3, "TWO_WEEKS")
            st.setLong(4, 1704000000000L)
            st.setLong(5, 1L)
            st.setString(6, "SNOOZE")
            st.setLong(7, 1706000000000L)
            st.setString(8, "{\"reason\":\"dovolená\"}")
            st.setLong(9, 3600L)
            st.setString(10, "ch-1")
            st.executeUpdate()
        }
    }

    /** One subscription_events row referencing subscription id=1 (v17+ fixture). */
    private fun insertSubscriptionEvents(conn: Connection) {
        conn.prepareStatement(
            "INSERT INTO subscription_events (id, subscription_id, subscription_name, event_type, timestamp, details) " +
                "VALUES (?,?,?,?,?,?)"
        ).use { st ->
            st.setLong(1, 1L)
            st.setLong(2, 1L)
            st.setString(3, "Účetní software ČESKÁ")
            st.setString(4, "CREATED")
            st.setLong(5, 1700000000000L)
            st.setString(6, "{\"amount\":249.99}")
            st.executeUpdate()
        }
    }

    // ------------------------------------------------------------------
    // Tests
    // ------------------------------------------------------------------

    @Test
    fun `migrations 15-16 16-17 17-18 18-19 19-20 20-21 21-22 are exposed on the companion object`() {
        val versions = companionMigrations().map { it.startVersion to it.endVersion }.toSet()
        assertTrue("MIGRATION_15_16 missing", 15 to 16 in versions)
        assertTrue("MIGRATION_16_17 missing", 16 to 17 in versions)
        assertTrue("MIGRATION_17_18 missing", 17 to 18 in versions)
        assertTrue("MIGRATION_18_19 missing", 18 to 19 in versions)
        assertTrue("MIGRATION_19_20 missing", 19 to 20 in versions)
        assertTrue("MIGRATION_20_21 missing", 20 to 21 in versions)
        assertTrue("MIGRATION_21_22 missing", 21 to 22 in versions)
    }

    /**
     * Read the private `MIGRATIONS` array registered with the database builder.
     *
     * Kotlin compiles a private companion `val` to a getter method on the
     * Companion class; the backing field may live on either the Companion class
     * or the outer class depending on the compiler version, so try the field on
     * both owners first and fall back to the getter method.
     */
    private fun readMigrationsArray(): Array<*>? {
        val companion = SubscriptionDatabase::class.java.getDeclaredField("Companion").get(null)
        for (owner in listOf(companion.javaClass, SubscriptionDatabase::class.java)) {
            try {
                val field = owner.getDeclaredField("MIGRATIONS")
                field.isAccessible = true
                @Suppress("UNCHECKED_CAST")
                return field.get(companion) as Array<*>?
            } catch (_: NoSuchFieldException) {
                // try the next owner
            }
        }
        return try {
            val getter = companion.javaClass.getDeclaredMethod("getMIGRATIONS")
            getter.isAccessible = true
            @Suppress("UNCHECKED_CAST")
            getter.invoke(companion) as Array<*>?
        } catch (_: NoSuchMethodException) {
            null
        }
    }

    @Test
    fun `MIGRATIONS array registered with the database builder contains migrations 15-22`() {
        val array = readMigrationsArray()
        assertNotNull(
            "The private MIGRATIONS array must be readable via reflection " +
                "(field on Companion/outer class or getMIGRATIONS() getter)",
            array
        )
        val registered = array!!.map {
            assertTrue(
                "MIGRATIONS may only contain Migration instances, got ${it?.javaClass}",
                it is Migration
            )
            it as Migration
        }

        // 1. The newest migrations are actually registered (not just exposed
        //    on the companion) — a companion val omitted from MIGRATIONS would
        //    silently fall through to destructive recovery on real upgrades.
        val versions = registered.map { it.startVersion to it.endVersion }.toSet()
        assertTrue("MIGRATION_15_16 must be registered in MIGRATIONS", 15 to 16 in versions)
        assertTrue("MIGRATION_16_17 must be registered in MIGRATIONS", 16 to 17 in versions)
        assertTrue("MIGRATION_17_18 must be registered in MIGRATIONS", 17 to 18 in versions)
        assertTrue("MIGRATION_18_19 must be registered in MIGRATIONS", 18 to 19 in versions)
        assertTrue("MIGRATION_19_20 must be registered in MIGRATIONS", 19 to 20 in versions)
        assertTrue("MIGRATION_20_21 must be registered in MIGRATIONS", 20 to 21 in versions)
        assertTrue("MIGRATION_21_22 must be registered in MIGRATIONS", 21 to 22 in versions)

        // 2. The array covers versions 15..22 contiguously as its last entries:
        //    15→16, 16→17, 17→18, 18→19, 19→20, 20→21, 21→22 in order, each exactly once.
        val tail = registered.takeLast(7).map { it.startVersion to it.endVersion }
        assertEquals(
            "The last seven entries of MIGRATIONS must be 15→16, 16→17, 17→18, 18→19, 19→20, 20→21, 21→22 in order",
            listOf(15 to 16, 16 to 17, 17 to 18, 18 to 19, 19 to 20, 20 to 21, 21 to 22),
            tail
        )
        for (v in 15 until 22) {
            assertEquals(
                "Version step $v→${v + 1} must appear exactly once in MIGRATIONS",
                1, registered.count { it.startVersion == v && it.endVersion == v + 1 }
            )
        }
    }

    @Test
    fun `MIGRATION_15_16 converts is_active to status on real SQLite and preserves all data`() {
        val conn = buildDbFromSchema(15)
        try {
            insertV15Subscriptions(conn)
            insertNotificationHistory(conn)
            val before = rowsAsMaps(conn, "subscriptions", "id")
            val beforeHistory = rowsAsMaps(conn, "notification_history", "id")
            assertEquals(2, before.size)

            runMigration(conn, migration(15, 16))

            // 1. Resulting subscriptions schema matches the 16.json entity definition
            assertTableMatchesSchema(conn, 16, "subscriptions")
            val columns = tableInfo(conn, "subscriptions").map { it.name }
            assertFalse("is_active column must be gone after 15→16", "is_active" in columns)
            assertTrue("status column must exist after 15→16", "status" in columns)

            // 2. Status mapping + exact preservation of every other value
            val after = rowsAsMaps(conn, "subscriptions", "id")
            assertEquals("Row count must be preserved", before.size, after.size)
            val preservedColumns = before[0].keys.filter { it != "is_active" }
            for (i in before.indices) {
                val b = before[i]
                val a = after[i]
                assertEquals("Row order/ids must be preserved", b["id"], a["id"])
                // sqlite-jdbc returns Integer for small INTEGER values — normalize via Number
                val expectedStatus = if ((b["is_active"] as Number).toLong() == 0L) "TERMINATED" else "ACTIVE"
                assertEquals("status for row ${b["id"]}", expectedStatus, a["status"])
                assertFalse("is_active must not survive in row ${b["id"]}", "is_active" in a)
                for (col in preservedColumns) {
                    assertEquals("Column '$col' of row ${b["id"]} must be preserved exactly", b[col], a[col])
                }
            }
            // Diacritics survived the table rebuild verbatim
            assertEquals("Účetní software ČESKÁ", after[0]["name"])
            assertEquals("Pojištění ŘÁD", after[1]["name"])

            // 3. notification_history untouched, FK still points at subscriptions
            assertTrue("notification_history must still exist after 15→16", tableExists(conn, "notification_history"))
            assertEquals(
                "notification_history rows must be preserved",
                beforeHistory, rowsAsMaps(conn, "notification_history", "id")
            )
            conn.createStatement().use { st ->
                val rs = st.executeQuery("PRAGMA foreign_key_list(notification_history)")
                assertTrue("notification_history must still have an FK", rs.next())
                assertEquals("FK must still reference 'subscriptions'", "subscriptions", rs.getString("table"))
                assertEquals("FK column must still be subscription_id", "subscription_id", rs.getString("from"))
                assertEquals("FK target column must still be id", "id", rs.getString("to"))
                assertFalse("Only one FK expected", rs.next())
            }
            assertEquals(
                "No FK violations expected after 15→16",
                emptyList<String>(), foreignKeyCheckViolations(conn)
            )

            // 4. Database integrity
            integrityOk(conn)
        } finally {
            conn.close()
        }
    }

    @Test
    fun `MIGRATION_16_17 creates subscription_events table on real SQLite`() {
        val conn = buildDbFromSchema(16)
        try {
            insertV16PlusSubscriptions(conn)
            insertNotificationHistory(conn)
            val beforeSubs = rowsAsMaps(conn, "subscriptions", "id")
            val beforeHistory = rowsAsMaps(conn, "notification_history", "id")
            assertFalse("subscription_events must not exist before 16→17", tableExists(conn, "subscription_events"))

            runMigration(conn, migration(16, 17))

            // 1. subscription_events exists with the exact 17.json schema
            assertTrue("subscription_events must exist after 16→17", tableExists(conn, "subscription_events"))
            assertTableMatchesSchema(conn, 17, "subscription_events")

            // 2. Its indexes from 17.json were created
            val indexes = indexNames(conn, "subscription_events")
            assertTrue(
                "index_subscription_events_subscription_id must exist, got $indexes",
                "index_subscription_events_subscription_id" in indexes
            )
            assertTrue(
                "index_subscription_events_timestamp must exist, got $indexes",
                "index_subscription_events_timestamp" in indexes
            )

            // 3. subscriptions schema still matches 17.json and data untouched
            assertTableMatchesSchema(conn, 17, "subscriptions")
            assertEquals("subscriptions rows must be untouched", beforeSubs, rowsAsMaps(conn, "subscriptions", "id"))

            // 4. notification_history still present (17.json keeps it) and untouched
            assertTrue("notification_history must still exist after 16→17", tableExists(conn, "notification_history"))
            assertEquals(beforeHistory, rowsAsMaps(conn, "notification_history", "id"))

            assertEquals(emptyList<String>(), foreignKeyCheckViolations(conn))
            integrityOk(conn)
        } finally {
            conn.close()
        }
    }

    @Test
    fun `MIGRATION_17_18 drops notification_history on real SQLite and leaves the rest untouched`() {
        val conn = buildDbFromSchema(17)
        try {
            insertV16PlusSubscriptions(conn)
            insertNotificationHistory(conn)
            insertSubscriptionEvents(conn)
            val beforeSubs = rowsAsMaps(conn, "subscriptions", "id")
            val beforeEvents = rowsAsMaps(conn, "subscription_events", "id")
            assertTrue("notification_history must exist before 17→18", tableExists(conn, "notification_history"))

            runMigration(conn, migration(17, 18))

            // 1. notification_history is gone
            assertFalse("notification_history must be dropped by 17→18", tableExists(conn, "notification_history"))

            // 2. subscriptions untouched and matching 18.json
            assertTableMatchesSchema(conn, 18, "subscriptions")
            assertEquals("subscriptions rows must be untouched", beforeSubs, rowsAsMaps(conn, "subscriptions", "id"))

            // 3. subscription_events untouched and matching 18.json
            assertTrue("subscription_events must survive 17→18", tableExists(conn, "subscription_events"))
            assertTableMatchesSchema(conn, 18, "subscription_events")
            assertEquals("subscription_events rows must be untouched", beforeEvents, rowsAsMaps(conn, "subscription_events", "id"))

            assertEquals(emptyList<String>(), foreignKeyCheckViolations(conn))
            integrityOk(conn)
        } finally {
            conn.close()
        }
    }

    /**
     * v18 fixtures covering every reminder_type branch of the 18→19 backfill:
     * ONE_WEEK, TWO_WEEKS, THIRTY_DAYS, SIXTY_DAYS, CUSTOM with days, CUSTOM
     * without days (must fall back to the default 14).
     */
    private fun insertV18ReminderTypeFixtures(conn: Connection) {
        val sql = "INSERT INTO subscriptions (id, name, payment_amount, status, start_date, " +
            "payment_frequency, contract_duration_type, contract_duration_value, contract_end_date, " +
            "icon, currency, dismissed_until, last_notified_date, reminders_enabled, " +
            "reminder_type, custom_reminder_days) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
        val rows = listOf(
            Triple(1L, "ONE_WEEK", 7L),
            Triple(2L, "TWO_WEEKS", null),
            Triple(3L, "THIRTY_DAYS", null),
            Triple(4L, "SIXTY_DAYS", null),
            Triple(5L, "CUSTOM", 45L),
            Triple(6L, "CUSTOM", null)
        )
        conn.prepareStatement(sql).use { st ->
            for ((id, reminderType, customDays) in rows) {
                st.setLong(1, id)
                st.setString(2, "Služba $id")
                st.setDouble(3, 100.0)
                st.setString(4, "ACTIVE")
                st.setLong(5, 1700000000000L)
                st.setString(6, "MONTHLY")
                st.setString(7, "MONTHS")
                st.setLong(8, 12L)
                st.setNull(9, Types.INTEGER)
                st.setString(10, "")
                st.setString(11, "CZK")
                st.setNull(12, Types.INTEGER)
                st.setNull(13, Types.INTEGER)
                st.setLong(14, 1L)
                st.setString(15, reminderType)
                if (customDays == null) st.setNull(16, Types.INTEGER) else st.setLong(16, customDays)
                st.executeUpdate()
            }
        }
    }

    @Test
    fun `MIGRATION_18_19 adds reminder columns with defaults and backfills from reminder_type`() {
        val conn = buildDbFromSchema(18)
        try {
            insertV18ReminderTypeFixtures(conn)
            val beforeSubs = rowsAsMaps(conn, "subscriptions", "id")
            assertEquals(6, beforeSubs.size)

            runMigration(conn, migration(18, 19))

            // 1. Final table shape matches the 19.json schema exactly.
            assertTableMatchesSchema(conn, 19, "subscriptions")
            assertTableMatchesSchema(conn, 19, "subscription_events")

            // 2. Backfill: reminder_days_before mirrors reminderType/customReminderDays.
            val expectedDays = mapOf(1L to 7L, 2L to 14L, 3L to 30L, 4L to 60L, 5L to 45L, 6L to 14L)
            conn.createStatement().use { st ->
                val rs = st.executeQuery("SELECT id, reminder_days_before, reminder_time_hour FROM subscriptions ORDER BY id")
                while (rs.next()) {
                    val id = (rs.getLong(1)).toLong()
                    assertEquals("reminder_days_before for id=$id", expectedDays[id], rs.getLong(2))
                    assertEquals("reminder_time_hour default for id=$id", 12L, rs.getLong(3))
                }
            }

            // 3. Existing data untouched apart from the new columns.
            val afterSubs = rowsAsMaps(conn, "subscriptions", "id")
            assertEquals(6, afterSubs.size)
            for (i in beforeSubs.indices) {
                val b = beforeSubs[i]
                val a = afterSubs[i]
                for (col in b.keys) {
                    assertEquals("Column '$col' of row ${b["id"]} must survive 18→19", b[col], a[col])
                }
            }

            assertEquals(emptyList<String>(), foreignKeyCheckViolations(conn))
            integrityOk(conn)
        } finally {
            conn.close()
        }
    }

    /**
     * v19 fixtures: the 19 schema already carries reminder_days_before /
     * reminder_time_hour as NOT NULL columns WITHOUT defaults (Room's exported
     * createSql drops DEFAULT clauses), so they must be inserted explicitly.
     */
    private fun insertV19ReminderFixtures(conn: Connection) {
        val sql = "INSERT INTO subscriptions (id, name, payment_amount, status, start_date, " +
            "payment_frequency, contract_duration_type, contract_duration_value, contract_end_date, " +
            "icon, currency, dismissed_until, last_notified_date, reminders_enabled, " +
            "reminder_type, custom_reminder_days, reminder_days_before, reminder_time_hour) " +
            "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
        val rows = listOf(
            Triple(1L, "ONE_WEEK", 7L),
            Triple(2L, "TWO_WEEKS", null),
            Triple(3L, "CUSTOM", 45L)
        )
        conn.prepareStatement(sql).use { st ->
            for ((id, reminderType, customDays) in rows) {
                st.setLong(1, id)
                st.setString(2, "Služba $id")
                st.setDouble(3, 100.0)
                st.setString(4, "ACTIVE")
                st.setLong(5, 1700000000000L)
                st.setString(6, "MONTHLY")
                st.setString(7, "MONTHS")
                st.setLong(8, 12L)
                st.setNull(9, Types.INTEGER)
                st.setString(10, "")
                st.setString(11, "CZK")
                st.setNull(12, Types.INTEGER)
                st.setNull(13, Types.INTEGER)
                st.setLong(14, 1L)
                st.setString(15, reminderType)
                if (customDays == null) st.setNull(16, Types.INTEGER) else st.setLong(16, customDays)
                st.setLong(17, when (reminderType) {
                    "ONE_WEEK" -> 7L
                    "TWO_WEEKS" -> 14L
                    else -> 45L
                })
                st.setLong(18, 9L)
                st.executeUpdate()
            }
        }
    }

    @Test
    fun `MIGRATION_19_20 adds reminder_interval_months as nullable column and preserves all data`() {
        val conn = buildDbFromSchema(19)
        try {
            insertV19ReminderFixtures(conn)
            val beforeSubs = rowsAsMaps(conn, "subscriptions", "id")
            assertEquals(3, beforeSubs.size)
            assertFalse(
                "19 schema must not have reminder_interval_months yet",
                tableInfo(conn, "subscriptions").any { it.name == "reminder_interval_months" }
            )

            runMigration(conn, migration(19, 20))

            // 1. Final table shape matches the 20.json schema exactly.
            assertTableMatchesSchema(conn, 20, "subscriptions")
            assertTableMatchesSchema(conn, 20, "subscription_events")

            // 2. The new column exists, is nullable, and defaults to NULL for
            //    every pre-existing row (no periodic reminder = legacy behavior).
            val col = tableInfo(conn, "subscriptions").first { it.name == "reminder_interval_months" }
            assertEquals("reminder_interval_months must be nullable", false, col.notNull)
            conn.createStatement().use { st ->
                val rs = st.executeQuery("SELECT id, reminder_interval_months FROM subscriptions ORDER BY id")
                while (rs.next()) {
                    assertNull("reminder_interval_months for id=${rs.getLong(1)} must be NULL after migration", rs.getObject(2))
                }
            }

            // 3. Existing data untouched apart from the new column.
            val afterSubs = rowsAsMaps(conn, "subscriptions", "id")
            assertEquals(3, afterSubs.size)
            for (i in beforeSubs.indices) {
                val b = beforeSubs[i]
                val a = afterSubs[i]
                for (column in b.keys) {
                    assertEquals("Column '$column' of row ${b["id"]} must survive 19→20", b[column], a[column])
                }
            }

            assertEquals(emptyList<String>(), foreignKeyCheckViolations(conn))
            integrityOk(conn)
        } finally {
            conn.close()
        }
    }

    /**
     * v20 fixtures for the 20→21 migration: rows carrying the deprecated
     * reminder_interval_months alias (values, NULLs, edge magnitudes) plus the
     * v19-era NOT NULL reminder columns that the v20 createSql requires
     * explicitly (no DEFAULT clauses in exported Room schema).
     */
    private fun insertV20IntervalFixtures(conn: Connection) {
        val sql = "INSERT INTO subscriptions (id, name, payment_amount, status, start_date, " +
            "payment_frequency, contract_duration_type, contract_duration_value, contract_end_date, " +
            "icon, currency, dismissed_until, last_notified_date, reminders_enabled, " +
            "reminder_type, custom_reminder_days, reminder_days_before, reminder_time_hour, " +
            "reminder_interval_months) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
        // id → legacy months alias value (null = no periodic reminder)
        val rows = listOf(
            Triple(1L, "Služba měsíční", 3L),
            Triple(2L, "Služba bez intervalu", null),
            Triple(3L, "Služba roční", 12L),
            Triple(4L, "Služba jednorázová", 1L)
        )
        conn.prepareStatement(sql).use { st ->
            for ((id, name, months) in rows) {
                st.setLong(1, id)
                st.setString(2, name)
                st.setDouble(3, 100.0)
                st.setString(4, "ACTIVE")
                st.setLong(5, 1700000000000L)
                st.setString(6, "MONTHLY")
                st.setString(7, "INDEFINITE")
                st.setLong(8, 1L)
                st.setNull(9, Types.INTEGER)
                st.setString(10, "")
                st.setString(11, "CZK")
                st.setNull(12, Types.INTEGER)
                st.setNull(13, Types.INTEGER)
                st.setLong(14, 1L)
                st.setString(15, "CUSTOM")
                st.setNull(16, Types.INTEGER)
                st.setLong(17, 14L)
                st.setLong(18, 12L)
                if (months == null) st.setNull(19, Types.INTEGER) else st.setLong(19, months)
                st.executeUpdate()
            }
        }
    }

    @Test
    fun `MIGRATION_20_21 adds interval value-unit columns, backfills months alias, defaults unit to MONTHS`() {
        val conn = buildDbFromSchema(20)
        try {
            insertV20IntervalFixtures(conn)
            val beforeSubs = rowsAsMaps(conn, "subscriptions", "id")
            assertEquals(4, beforeSubs.size)
            assertFalse(
                "20 schema must not have reminder_interval_value yet",
                tableInfo(conn, "subscriptions").any { it.name == "reminder_interval_value" }
            )
            assertFalse(
                "20 schema must not have reminder_interval_unit yet",
                tableInfo(conn, "subscriptions").any { it.name == "reminder_interval_unit" }
            )

            runMigration(conn, migration(20, 21))

            // 1. Final table shape matches the 21.json schema. NOTE: compared
            //    per-column (name/type/NOT NULL), NOT positionally — the
            //    migration ADDs reminder_interval_value/unit AFTER the existing
            //    reminder_interval_months, while the exported 21.json lists the
            //    entity fields in declaration order (value, unit, months).
            //    Room binds by column NAME, so the ordering difference is
            //    cosmetic; positional equality would falsely fail here.
            val schema21 = loadSchema(21)
            val entity21 = schema21.database.entities.first { it.tableName == "subscriptions" }
            val actualCols = tableInfo(conn, "subscriptions")
            assertEquals(
                "Column set of 'subscriptions' must match 21.json",
                entity21.fields.map { it.columnName }.toSet(), actualCols.map { it.name }.toSet()
            )
            entity21.fields.forEach { f ->
                val a = actualCols.first { it.name == f.columnName }
                assertEquals("Column '${f.columnName}' declared type", f.affinity, a.type)
                assertEquals("Column '${f.columnName}' NOT NULL", f.notNull, a.notNull)
            }
            assertTableMatchesSchema(conn, 21, "subscription_events")

            val valueCol = tableInfo(conn, "subscriptions").first { it.name == "reminder_interval_value" }
            assertFalse("reminder_interval_value must be nullable", valueCol.notNull)
            val unitCol = tableInfo(conn, "subscriptions").first { it.name == "reminder_interval_unit" }
            assertTrue("reminder_interval_unit must be NOT NULL", unitCol.notNull)

            // 2. The deprecated months column is KEPT (transition alias).
            assertTrue(
                "reminder_interval_months must survive as the deprecated alias",
                tableInfo(conn, "subscriptions").any { it.name == "reminder_interval_months" }
            )

            // 3. Backfill: reminder_interval_value mirrors reminder_interval_months
            //    for every row that had one; NULL stays NULL; unit is always MONTHS.
            val expectedValues = mapOf(1L to 3L, 2L to null, 3L to 12L, 4L to 1L)
            conn.createStatement().use { st ->
                val rs = st.executeQuery(
                    "SELECT id, reminder_interval_value, reminder_interval_unit, reminder_interval_months " +
                        "FROM subscriptions ORDER BY id"
                )
                while (rs.next()) {
                    val id = rs.getLong(1)
                    val expected = expectedValues[id]
                    val actual = rs.getObject(2)
                    // sqlite-jdbc may return Integer for small INTEGER values —
                    // normalize numerically (same caveat as the other tests).
                    if (expected == null) {
                        assertNull("reminder_interval_value for id=$id must stay NULL", actual)
                    } else {
                        assertEquals("reminder_interval_value for id=$id must be backfilled from months alias", expected.toLong(), (actual as Number).toLong())
                    }
                    assertEquals("reminder_interval_unit for id=$id must default to MONTHS", "MONTHS", rs.getString(3))
                    val alias = rs.getObject(4)
                    if (expected == null) {
                        assertNull("reminder_interval_months alias for id=$id must stay NULL", alias)
                    } else {
                        assertEquals("reminder_interval_months alias for id=$id must be untouched", expected, (alias as Number).toLong())
                    }
                }
            }

            // 4. Existing data untouched apart from the new columns.
            val afterSubs = rowsAsMaps(conn, "subscriptions", "id")
            assertEquals(4, afterSubs.size)
            for (i in beforeSubs.indices) {
                val b = beforeSubs[i]
                val a = afterSubs[i]
                for (column in b.keys) {
                    assertEquals("Column '$column' of row ${b["id"]} must survive 20→21", b[column], a[column])
                }
            }

            assertEquals(emptyList<String>(), foreignKeyCheckViolations(conn))
            integrityOk(conn)
        } finally {
            conn.close()
        }
    }

    /**
     * v21 fixtures for the 21→22 migration: rows carrying the v19-era NOT NULL
     * reminder columns (reminder_days_before, reminder_time_hour) plus the
     * v20/v21 interval columns, so the pre-migration table is fully populated
     * and the ADD COLUMN can be verified not to disturb anything.
     */
    private fun insertV21HourFixtures(conn: Connection) {
        val sql = "INSERT INTO subscriptions (id, name, payment_amount, status, start_date, " +
            "payment_frequency, contract_duration_type, contract_duration_value, contract_end_date, " +
            "icon, currency, dismissed_until, last_notified_date, reminders_enabled, " +
            "reminder_type, custom_reminder_days, reminder_days_before, reminder_time_hour, " +
            "reminder_interval_months, reminder_interval_value, reminder_interval_unit) " +
            "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
        // id → reminder_time_hour (boundary hours incl. 0 and 23)
        val rows = listOf(
            Triple(1L, "Služba poledne", 12L),
            Triple(2L, "Služba ráno", 9L),
            Triple(3L, "Služba půlnoc", 0L),
            Triple(4L, "Služba večer", 23L)
        )
        conn.prepareStatement(sql).use { st ->
            for ((id, name, hour) in rows) {
                st.setLong(1, id)
                st.setString(2, name)
                st.setDouble(3, 100.0)
                st.setString(4, "ACTIVE")
                st.setLong(5, 1700000000000L)
                st.setString(6, "MONTHLY")
                st.setString(7, "MONTHS")
                st.setLong(8, 1L)
                st.setNull(9, Types.INTEGER)
                st.setString(10, "")
                st.setString(11, "CZK")
                st.setNull(12, Types.INTEGER)
                st.setNull(13, Types.INTEGER)
                st.setLong(14, 1L)
                st.setString(15, "TWO_WEEKS")
                st.setNull(16, Types.INTEGER)
                st.setLong(17, 14L)
                st.setLong(18, hour)
                st.setNull(19, Types.INTEGER)
                st.setLong(20, 3L)
                st.setString(21, "MONTHS")
                st.executeUpdate()
            }
        }
    }

    @Test
    fun `MIGRATION_21_22 adds reminder_time_minutes NOT NULL DEFAULT 0 without touching existing rows`() {
        val conn = buildDbFromSchema(21)
        try {
            insertV21HourFixtures(conn)
            val beforeSubs = rowsAsMaps(conn, "subscriptions", "id")
            assertEquals(4, beforeSubs.size)
            assertFalse(
                "21 schema must not have reminder_time_minutes yet",
                tableInfo(conn, "subscriptions").any { it.name == "reminder_time_minutes" }
            )

            runMigration(conn, migration(21, 22))

            // 1. Column set matches 22.json (per-column comparison — the migration
            //    ADDs the column at the end, while 22.json lists entity fields in
            //    declaration order; Room binds by column NAME, so ordering is cosmetic).
            val schema22 = loadSchema(22)
            val entity22 = schema22.database.entities.first { it.tableName == "subscriptions" }
            val actualCols = tableInfo(conn, "subscriptions")
            assertEquals(
                "Column set of 'subscriptions' must match 22.json",
                entity22.fields.map { it.columnName }.toSet(), actualCols.map { it.name }.toSet()
            )
            entity22.fields.forEach { f ->
                val a = actualCols.first { it.name == f.columnName }
                assertEquals("Column '${f.columnName}' declared type", f.affinity, a.type)
                assertEquals("Column '${f.columnName}' NOT NULL", f.notNull, a.notNull)
            }

            val minutesCol = actualCols.first { it.name == "reminder_time_minutes" }
            assertTrue("reminder_time_minutes must be NOT NULL", minutesCol.notNull)

            // 2. Every pre-existing row defaults to :00 (the old hour-only behavior).
            conn.createStatement().use { st ->
                val rs = st.executeQuery(
                    "SELECT id, reminder_time_hour, reminder_time_minutes FROM subscriptions ORDER BY id"
                )
                while (rs.next()) {
                    assertEquals(
                        "reminder_time_minutes for id=${rs.getLong(1)} must default to 0",
                        0L, (rs.getObject(3) as Number).toLong()
                    )
                }
            }

            // 3. Existing data untouched apart from the new column.
            val afterSubs = rowsAsMaps(conn, "subscriptions", "id")
            assertEquals(4, afterSubs.size)
            for (i in beforeSubs.indices) {
                val b = beforeSubs[i]
                val a = afterSubs[i]
                for (column in b.keys) {
                    assertEquals("Column '$column' of row ${b["id"]} must survive 21→22", b[column], a[column])
                }
            }

            assertEquals(emptyList<String>(), foreignKeyCheckViolations(conn))
            integrityOk(conn)
        } finally {
            conn.close()
        }
    }

    @Test
    fun `full chain 15 to 18 on a single database yields the 18 json schema with data intact`() {
        val conn = buildDbFromSchema(15)
        try {
            insertV15Subscriptions(conn)
            insertNotificationHistory(conn)
            val beforeSubs = rowsAsMaps(conn, "subscriptions", "id")

            runMigration(conn, migration(15, 16))
            runMigration(conn, migration(16, 17))
            runMigration(conn, migration(17, 18))

            // Final table set matches 18.json exactly (subscriptions + subscription_events)
            val tables = mutableListOf<String>()
            conn.createStatement().use { st ->
                val rs = st.executeQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name"
                )
                while (rs.next()) tables += rs.getString(1)
            }
            val expectedTables = loadSchema(18).database.entities.map { it.tableName }.sorted()
            assertEquals("Final table set must match 18.json", expectedTables, tables)

            assertTableMatchesSchema(conn, 18, "subscriptions")
            assertTableMatchesSchema(conn, 18, "subscription_events")

            // Subscription data survived all three migrations
            val after = rowsAsMaps(conn, "subscriptions", "id")
            assertEquals(2, after.size)
            val preservedColumns = beforeSubs[0].keys.filter { it != "is_active" }
            for (i in beforeSubs.indices) {
                val b = beforeSubs[i]
                val a = after[i]
                for (col in preservedColumns) {
                    assertEquals("Column '$col' of row ${b["id"]} must survive the full chain", b[col], a[col])
                }
                // sqlite-jdbc returns Integer for small INTEGER values — normalize via Number
                val expectedStatus = if ((b["is_active"] as Number).toLong() == 0L) "TERMINATED" else "ACTIVE"
                assertEquals(expectedStatus, a["status"])
            }

            assertEquals(emptyList<String>(), foreignKeyCheckViolations(conn))
            integrityOk(conn)
        } finally {
            conn.close()
        }
    }
}