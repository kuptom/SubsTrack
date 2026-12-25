package com.substrack.data

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.sql.DriverManager

/**
 * Regression guard for the bug class: "hand-written raw SQL in a @Query drifts
 * from the Room @Entity schema".
 *
 * Background: SubscriptionDao.insertSubscriptionRow and
 * SubscriptionEventDao.insertEventRow are raw INSERT statements used by
 * BackupManager import. Room does NOT validate raw @Query SQL at compile
 * time, so a column omitted from the INSERT list only fails at runtime with
 *   NOT NULL constraint failed: <table>.<col> (SQLITE_CONSTRAINT_NOTNULL)
 * — which is exactly what happened when reminder_days_before /
 * reminder_time_hour (NOT NULL columns) were left out of the subscriptions
 * INSERT and every backup import failed.
 *
 * Strategy (same harness pattern as MigrationExecutionTest):
 * - The DAOs' SQL is read directly from the Kotlin source files. Note:
 *   androidx.room.Query is RetentionPolicy.CLASS (verified via javap on
 *   room-common-2.6.1.jar), so it is INVISIBLE to runtime reflection —
 *   source extraction is the only way to see what Room compiles.
 * - The exported Room schema JSON (the highest-version file in
 *   app/schemas/com.substrack.data.SubscriptionDatabase/) is the source of
 *   truth for the table shape, so the test never hardcodes a stale column
 *   list — or a stale schema version.
 *
 * Two complementary assertions per DAO:
 * 1. Drift guard: every column of the entity — in particular every NOT NULL
 *    column — must appear in the DAO's INSERT column list, and the INSERT
 *    must not reference unknown columns. This catches ANY future column
 *    addition/removal, not just the reminder ones.
 * 2. Execution proof: the DAO's actual SQL string is executed against a real
 *    table built from the exported schema's createSql (org.xerial:sqlite-jdbc),
 *    with Room's named bind params translated to JDBC positional ones, and the
 *    row is read back to verify every value persisted.
 */
class InsertSubscriptionRowSchemaTest {

    // ------------------------------------------------------------------
    // Schema JSON parsing (same minimal pattern as MigrationExecutionTest)
    // ------------------------------------------------------------------

    private data class FieldJson(val columnName: String, val notNull: Boolean)
    private data class EntityJson(
        val tableName: String,
        val createSql: String,
        val fields: List<FieldJson>
    )
    private data class DbJson(val version: Int, val entities: List<EntityJson>)
    private data class RootJson(val database: DbJson)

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

    /**
     * Load the highest-version schema JSON present in the schemas directory,
     * so the guard automatically tracks the current schema instead of going
     * stale when the DB version bumps.
     */
    private fun loadLatestSchema(): RootJson {
        val dir = schemasDir()
        val file = dir.listFiles { f -> f.isFile && f.name.matches(Regex("\\d+\\.json")) }
            ?.maxByOrNull { it.name.removeSuffix(".json").toInt() }
        assertNotNull("No versioned schema JSON found in ${dir.absolutePath}", file)
        return Gson().fromJson(file!!.readText(), RootJson::class.java)
    }

    // ------------------------------------------------------------------
    // DAO SQL extraction (annotation is CLASS-retention, so read the source)
    // ------------------------------------------------------------------

    private fun sourceFile(name: String): File {
        var dir: File? = File(".").canonicalFile
        while (dir != null) {
            val candidate = File(dir, "app/src/main/java/com/substrack/data/$name")
            if (candidate.isFile) return candidate
            dir = dir.parentFile
        }
        throw IllegalStateException("$name not found")
    }

    /** The SQL string of the @Query annotation on [methodName] in [daoFile]. */
    private fun querySql(daoFile: File, methodName: String): String {
        val source = daoFile.readText()
        val methodIdx = source.indexOf("fun $methodName(")
        assertTrue("$methodName must exist in ${daoFile.name}", methodIdx >= 0)
        val queryIdx = source.lastIndexOf("@Query", methodIdx)
        assertTrue("@Query annotation must precede $methodName", queryIdx in 0 until methodIdx)
        val region = source.substring(queryIdx, methodIdx)
        // Collect all double-quoted string literals in the annotation region —
        // handles both a single triple-quoted string and multiple literals
        // concatenated with '+' (as in insertEventRow).
        val literals = Regex("\"\"\"([\\s\\S]*?)\"\"\"|\"([^\"]*)\"")
            .findAll(region)
            .map { it.groupValues[1].ifEmpty { it.groupValues[2] } }
            .toList()
        assertTrue("@Query must contain a string literal", literals.isNotEmpty())
        return literals.joinToString("")
    }

    /** The @Query SQL string of SubscriptionDao.insertSubscriptionRow. */
    private fun insertSubscriptionRowSql(): String =
        querySql(sourceFile("SubscriptionDao.kt"), "insertSubscriptionRow")

    /** The @Query SQL string of SubscriptionEventDao.insertEventRow. */
    private fun insertEventRowSql(): String =
        querySql(sourceFile("SubscriptionEventDao.kt"), "insertEventRow")

    /**
     * Parse the INSERT column list and the VALUES bind-param list from the
     * DAO's SQL. Returns (columns, params) in positional order.
     */
    private fun parseInsert(sql: String, table: String): Pair<List<String>, List<String>> {
        val insertIdx = sql.indexOf("INTO $table")
        assertTrue("SQL must be an INSERT INTO $table, got: $sql", insertIdx >= 0)
        val colStart = sql.indexOf('(', insertIdx)
        val colEnd = sql.indexOf(')', colStart)
        assertTrue("Column list must be parenthesized", colStart >= 0 && colEnd > colStart)
        val columns = splitList(sql.substring(colStart + 1, colEnd))
        val valuesIdx = sql.indexOf("VALUES", colEnd)
        assertTrue("SQL must have a VALUES clause", valuesIdx > colEnd)
        val valStart = sql.indexOf('(', valuesIdx)
        val valEnd = sql.indexOf(')', valStart)
        assertTrue("VALUES list must be parenthesized", valStart >= 0 && valEnd > valStart)
        val params = splitList(sql.substring(valStart + 1, valEnd))
        assertTrue(
            "Each VALUES entry must be a named bind parameter (:name), got: $params",
            params.all { it.startsWith(":") }
        )
        return columns to params
    }

    private fun splitList(s: String): List<String> =
        s.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    // ------------------------------------------------------------------
    // Shared execution harness
    // ------------------------------------------------------------------

    /**
     * Build the real table verbatim from the exported schema's createSql,
     * run the DAO's SQL with representative values, and verify every column
     * persisted exactly.
     */
    private fun assertInsertExecutes(
        sql: String,
        table: String,
        values: Map<String, Any>
    ) {
        val (columns, params) = parseInsert(sql, table)
        assertEquals(
            "Column list and VALUES list must have the same length",
            columns.size, params.size
        )

        val entity = loadLatestSchema().database.entities.first { it.tableName == table }
        val conn = DriverManager.getConnection("jdbc:sqlite::memory:")
        try {
            // Build the real table verbatim from the exported schema.
            conn.createStatement().use {
                it.execute(entity.createSql.replace("\${TABLE_NAME}", entity.tableName))
            }

            // Translate Room's named bind params to JDBC positional ones.
            val positional = sql.replace(Regex(":[A-Za-z]+"), "?")
            conn.prepareStatement(positional).use { st ->
                columns.forEachIndexed { i, col ->
                    val v = values[col]
                        ?: fail("No representative bind value for column '$col' — update the test's value map")
                    when (v) {
                        is Long -> st.setLong(i + 1, v)
                        is Double -> st.setDouble(i + 1, v)
                        is String -> st.setString(i + 1, v)
                        else -> st.setObject(i + 1, v)
                    }
                }
                st.executeUpdate()
            }

            // Read the row back and verify every column persisted exactly.
            conn.createStatement().use { st ->
                val rs = st.executeQuery("SELECT * FROM $table")
                assertTrue("Exactly one row must be inserted", rs.next())
                for (col in columns) {
                    val expected = values[col]!!
                    val actual = rs.getObject(col)
                    // sqlite-jdbc returns Integer for small INTEGER values —
                    // normalize numerically (same caveat as MigrationExecutionTest).
                    if (expected is Number && actual is Number) {
                        // delta overload: assertEquals(String, double, double) is
                        // deprecated in JUnit 4 and always fails without a delta.
                        assertEquals(
                            "Column '$col' must persist",
                            expected.toDouble(), actual.toDouble(), 1e-9
                        )
                    } else {
                        assertEquals("Column '$col' must persist", expected, actual)
                    }
                }
                assertTrue("No more rows expected", !rs.next())
            }
        } finally {
            conn.close()
        }
    }

    /**
     * Drift guard: the raw INSERT column list must stay in sync with the
     * Room entity schema. Any column missing from the INSERT fails at import
     * time with SQLITE_CONSTRAINT_NOTNULL (if NOT NULL) or silently loses
     * data (if nullable); any unknown column fails with 'no such column'.
     *
     * Would have FAILED before the fix: reminder_days_before and
     * reminder_time_hour are NOT NULL in the schema and were absent from the
     * INSERT column list.
     */
    @Test
    fun `insertSubscriptionRow SQL stays in sync with the subscriptions schema`() {
        val (columns, params) = parseInsert(insertSubscriptionRowSql(), "subscriptions")
        val entity = loadLatestSchema().database.entities.first { it.tableName == "subscriptions" }
        val schemaColumns = entity.fields.map { it.columnName }.toSet()
        val notNullColumns = entity.fields.filter { it.notNull }.map { it.columnName }.toSet()

        // 1. Every NOT NULL column must be inserted — omitting one makes every
        //    backup import fail with SQLITE_CONSTRAINT_NOTNULL at runtime.
        val missingNotNull = notNullColumns - columns.toSet()
        assertTrue(
            "insertSubscriptionRow must insert every NOT NULL column of the schema; " +
                "missing: $missingNotNull (SQL columns: $columns)",
            missingNotNull.isEmpty()
        )

        // 2. The INSERT must cover the ENTIRE row (the DAO imports full rows):
        //    a missing nullable column would silently import NULLs.
        val missing = schemaColumns - columns.toSet()
        assertTrue(
            "insertSubscriptionRow must insert every column of the schema; " +
                "missing: $missing (SQL columns: $columns)",
            missing.isEmpty()
        )

        // 3. The INSERT must not reference columns that don't exist in the
        //    schema (typos or dropped columns fail with 'no such column').
        val unknown = columns.toSet() - schemaColumns
        assertTrue("INSERT references unknown columns: $unknown", unknown.isEmpty())

        // 4. Room binds one named param per column; the lists must align.
        assertEquals(
            "Column list and VALUES list must have the same length " +
                "(columns: $columns, params: $params)",
            columns.size, params.size
        )
    }

    /**
     * Execution proof: run the DAO's actual SQL string against a real table
     * built from the exported schema's createSql, bind representative values
     * (including non-default reminder_days_before=30 / reminder_time_hour=14),
     * and read the row back.
     *
     * Would have FAILED before the fix with
     *   NOT NULL constraint failed: subscriptions.reminder_days_before
     * — the exact production failure mode.
     */
    @Test
    fun `insertSubscriptionRow SQL executes against the real schema and persists all values`() {
        // Representative values per column — deliberately non-default for the
        // reminder columns (30 days, 14 o'clock) so the bug class is exercised.
        val values = mapOf(
            "id" to 42L,
            "name" to "Účetní software ČESKÁ",
            "payment_amount" to 249.99,
            "status" to "ACTIVE",
            "start_date" to 1700000000000L,
            "payment_frequency" to "MONTHLY",
            "contract_duration_type" to "MONTHS",
            "contract_duration_value" to 12L,
            "contract_end_date" to 1730000000000L,
            "icon" to "netflix",
            "currency" to "CZK",
            "dismissed_until" to 1710000000000L,
            "last_notified_date" to 1705000000000L,
            "reminders_enabled" to 1L,
            "reminder_type" to "CUSTOM",
            "custom_reminder_days" to 45L,
            "reminder_days_before" to 30L,
            "reminder_time_hour" to 14L,
            "reminder_time_minutes" to 30L,
            "reminder_interval_months" to 6L,
            "reminder_interval_value" to 9L,
            "reminder_interval_unit" to "YEARS"
        )
        assertInsertExecutes(insertSubscriptionRowSql(), "subscriptions", values)
    }

    /**
     * Drift guard for SubscriptionEventDao.insertEventRow — same bug class as
     * insertSubscriptionRow: a raw INSERT OR REPLACE whose column list must
     * stay in sync with the subscription_events entity. A column missing from
     * the INSERT fails at backup-import time with SQLITE_CONSTRAINT_NOTNULL
     * (NOT NULL columns) or silently loses data (nullable columns).
     */
    @Test
    fun `insertEventRow SQL stays in sync with the subscription_events schema`() {
        val (columns, params) = parseInsert(insertEventRowSql(), "subscription_events")
        val entity = loadLatestSchema().database.entities.first { it.tableName == "subscription_events" }
        val schemaColumns = entity.fields.map { it.columnName }.toSet()
        val notNullColumns = entity.fields.filter { it.notNull }.map { it.columnName }.toSet()

        // 1. Every NOT NULL column must be inserted.
        val missingNotNull = notNullColumns - columns.toSet()
        assertTrue(
            "insertEventRow must insert every NOT NULL column of the schema; " +
                "missing: $missingNotNull (SQL columns: $columns)",
            missingNotNull.isEmpty()
        )

        // 2. The INSERT must cover the ENTIRE row: a missing nullable column
        //    (e.g. details) would silently import NULLs.
        val missing = schemaColumns - columns.toSet()
        assertTrue(
            "insertEventRow must insert every column of the schema; " +
                "missing: $missing (SQL columns: $columns)",
            missing.isEmpty()
        )

        // 3. The INSERT must not reference unknown columns.
        val unknown = columns.toSet() - schemaColumns
        assertTrue("INSERT references unknown columns: $unknown", unknown.isEmpty())

        // 4. Room binds one named param per column; the lists must align.
        assertEquals(
            "Column list and VALUES list must have the same length " +
                "(columns: $columns, params: $params)",
            columns.size, params.size
        )
    }

    /**
     * Execution proof for insertEventRow: run the DAO's actual SQL string
     * against a real subscription_events table built from the exported
     * schema's createSql, bind representative values, and read the row back.
     */
    @Test
    fun `insertEventRow SQL executes against the real schema and persists all values`() {
        val values = mapOf(
            "id" to 7L,
            "subscription_id" to 99L,
            "subscription_name" to "Účetní software ČESKÁ",
            "event_type" to "CREATED",
            "timestamp" to 1700000000000L,
            "details" to "imported from backup"
        )
        assertInsertExecutes(insertEventRowSql(), "subscription_events", values)
    }
}