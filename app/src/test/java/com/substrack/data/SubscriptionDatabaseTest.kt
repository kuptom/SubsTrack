package com.substrack.data

import androidx.room.Room
import androidx.room.migration.Migration
import com.substrack.viewmodel.StubContext
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Ignore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier

/**
 * Tests for the Room layer that are feasible WITHOUT per-version schema JSONs.
 *
 * Limitations (by design, see task notes):
 * - Only `app/schemas/com.substrack.data.SubscriptionDatabase/16.json` exists;
 *   older versions were never exported, so `MigrationTestHelper` cannot run the
 *   real migrations against a real SQLite database here. Instead we verify the
 *   migration chain structurally (contiguous 1..N coverage, ending at the latest
 *   exported schema version).
 * - The @Database annotation has CLASS retention, so its `version` is not
 *   readable via reflection at runtime; the latest exported schema JSON is used
 *   as the reference version instead.
 */
class SubscriptionDatabaseTest {

    /**
     * All Migration objects exposed on the companion object, discovered by reflection.
     * The `val MIGRATION_*` properties are compiled as getter-only methods (no backing
     * fields — verified via javap), so we scan declared methods by return type.
     */
    private fun companionMigrations(): List<Migration> {
        val companion = SubscriptionDatabase::class.java.getDeclaredField("Companion").get(null)
        return companion.javaClass.declaredMethods
            .filter { Migration::class.java.isAssignableFrom(it.returnType) }
            .map { it.invoke(companion) as Migration }
    }

    /** Locate the exported schemas directory, tolerating different test working directories. */
    private fun schemasDir(): File {
        val relative = File("schemas/com.substrack.data.SubscriptionDatabase")
        val relativeAlt = File("app/schemas/com.substrack.data.SubscriptionDatabase")
        for (candidate in listOf(relative, relativeAlt)) {
            if (candidate.isDirectory) return candidate
        }
        // Walk up from the working directory (Gradle test cwd is usually the module dir).
        val cwd = System.getProperty("user.dir") ?: "."
        var dir: File? = File(cwd)
        while (dir != null) {
            val a = File(dir, "app/schemas/com.substrack.data.SubscriptionDatabase")
            if (a.isDirectory) return a
            val b = File(dir, "schemas/com.substrack.data.SubscriptionDatabase")
            if (b.isDirectory) return b
            dir = dir.parentFile
        }
        fail("Exported Room schemas directory not found from working dir $cwd")
        throw AssertionError("unreachable")
    }

    /** Latest exported schema version = highest `<version>.json` filename in the schemas dir. */
    private fun latestExportedSchemaVersion(): Int {
        val dir = schemasDir()
        val versions = (dir.listFiles()?.toList() ?: emptyList())
            .filter { it.isFile && it.name.endsWith(".json") }
            .mapNotNull { it.name.removeSuffix(".json").toIntOrNull() }
        assertTrue(
            "no exported schema JSONs found in ${dir.path}",
            versions.isNotEmpty()
        )
        return versions.max()
    }

    @Test
    fun `migration chain is contiguous and covers every version 1 to latest`() {
        val migrations = companionMigrations()
        assertTrue(
            "expected migrations to be exposed on SubscriptionDatabase.Companion, found none",
            migrations.isNotEmpty()
        )

        val ordered = migrations.sortedBy { it.startVersion }

        // No gaps, no overlaps, no duplicates: step i must be (i+1 -> i+2).
        for (i in ordered.indices) {
            val m = ordered[i]
            assertEquals(
                "migration #$i (${m.javaClass.simpleName}) must start at version ${i + 1} " +
                    "(chain must be contiguous from 1)",
                i + 1,
                m.startVersion
            )
            assertEquals(
                "migration ${m.javaClass.simpleName} must end exactly at startVersion + 1",
                m.startVersion + 1,
                m.endVersion
            )
        }

        // The chain must reach exactly the latest exported schema version.
        val latest = latestExportedSchemaVersion()
        assertEquals(
            "migration chain ends at version ${ordered.last().endVersion} " +
                "but the latest exported schema is version $latest",
            latest,
            ordered.last().endVersion
        )
    }

    @Test
    fun `MIGRATION_15_16 exists on the companion and covers 15 to 16`() {
        val migrations = companionMigrations()
        val m = migrations.firstOrNull { it.startVersion == 15 && it.endVersion == 16 }
        assertNotNull(
            "MIGRATION_15_16 (is_active -> status) must be exposed on SubscriptionDatabase.Companion; " +
                "found: ${migrations.map { "${it.startVersion}->${it.endVersion}" }}",
            m
        )
        // The "chain reaches the latest exported schema version" invariant is covered
        // dynamically by the contiguous-chain tests; 15→16 is no longer the last step
        // (MIGRATION_16_17 adds the subscription_events table).
    }

    @Test
    fun `MIGRATION_15_16 SQL replaces is_active with the three-state status column`() {
        // The migration body cannot be executed on the plain JVM (no real SQLite — see the
        // @Ignore'd in-memory test above), so the SQL statements are verified structurally
        // against the source, following the same technique as the recovery-path guards.
        val src = stripComments(databaseSourceText())
        val migrationStart = src.indexOf("val MIGRATION_15_16")
        assertTrue("MIGRATION_15_16 declaration not found in SubscriptionDatabase.kt", migrationStart >= 0)
        // Slice ends at the NEXT migration declaration (or the MIGRATIONS array), so
        // later migrations (e.g. MIGRATION_18_19, which legitimately uses ADD COLUMN)
        // are not accidentally included in this structural check.
        val bodyEnd = src.indexOf("val MIGRATION_", migrationStart + "val MIGRATION_15_16".length)
            .let { if (it >= 0) it else src.indexOf("private val MIGRATIONS", migrationStart) }
        assertTrue("end of MIGRATION_15_16 body not found in SubscriptionDatabase.kt", bodyEnd > migrationStart)
        val body = src.substring(migrationStart, bodyEnd)

        // Table-rebuild approach (MIGRATION_10_11 pattern). ALTER TABLE ... DROP COLUMN
        // requires SQLite 3.35+ (Android API 34+) and would crash migrations on older
        // devices, triggering the destructive-recovery path (data loss) — so the migration
        // must NOT use ADD/DROP COLUMN at all.
        assertFalse(
            "migration must not use ALTER TABLE ... DROP COLUMN (needs SQLite 3.35+/API 34+)",
            body.contains("DROP COLUMN")
        )
        assertFalse(
            "migration must not use ALTER TABLE ... ADD COLUMN (needs SQLite 3.35+/API 34+)",
            body.contains("ADD COLUMN")
        )
        // The original table must NOT be renamed: notification_history's FK references
        // `subscriptions` by name and SQLite rewrites FK references on RENAME.
        assertFalse(
            "migration must not rename the original subscriptions table (FK safety)",
            body.contains("ALTER TABLE subscriptions RENAME")
        )

        assertTrue(
            "migration must create the replacement table subscriptions_new",
            body.contains("CREATE TABLE subscriptions_new")
        )
        assertTrue(
            "migration must copy rows into subscriptions_new",
            body.contains("INSERT INTO subscriptions_new")
        )
        assertTrue(
            "migration must map legacy is_active=0 rows to TERMINATED, is_active=1 to ACTIVE",
            body.contains("CASE WHEN is_active = 0 THEN 'TERMINATED' ELSE 'ACTIVE' END")
        )
        assertTrue(
            "migration must drop the old subscriptions table",
            body.contains("DROP TABLE subscriptions")
        )
        assertTrue(
            "migration must rename subscriptions_new into subscriptions",
            body.contains("ALTER TABLE subscriptions_new RENAME TO subscriptions")
        )

        // Statement order: CREATE new → INSERT…SELECT → DROP old → RENAME new into place.
        val createIdx = body.indexOf("CREATE TABLE subscriptions_new")
        val insertIdx = body.indexOf("INSERT INTO subscriptions_new")
        val dropIdx = body.indexOf("DROP TABLE subscriptions")
        val renameIdx = body.indexOf("ALTER TABLE subscriptions_new RENAME TO subscriptions")
        assertTrue("CREATE subscriptions_new must come first", createIdx in 0 until insertIdx)
        assertTrue("INSERT must run before DROP TABLE subscriptions", insertIdx in 0 until dropIdx)
        assertTrue("DROP TABLE must run before RENAME", dropIdx in 0 until renameIdx)

        // Column parity with the v16 schema (16.json): every column must appear in the body.
        val v16Columns = listOf(
            "id", "name", "payment_amount", "status", "start_date",
            "payment_frequency", "contract_duration_type", "contract_duration_value",
            "contract_end_date", "icon", "currency", "dismissed_until",
            "last_notified_date", "reminders_enabled", "reminder_type", "custom_reminder_days"
        )
        for (column in v16Columns) {
            assertTrue(
                "migration must carry the v16 column '$column'",
                body.contains(column)
            )
        }
    }

    @Test
    fun `no migration uses DROP COLUMN or RENAME COLUMN (SQLite version safety)`() {
        // ALTER TABLE ... DROP COLUMN needs SQLite 3.35+ (Android API 34+) and
        // RENAME COLUMN needs SQLite 3.25+ (API 24+). minSdk is 21, so any migration
        // using them crashes on older devices and triggers the destructive-recovery
        // path (data loss). Every migration must use the table-rebuild pattern instead
        // (CREATE subscriptions_new -> INSERT..SELECT -> DROP TABLE -> RENAME TO).
        // `RENAME TO` (table rename) is fine; only `RENAME COLUMN` is banned.
        val src = stripComments(databaseSourceText())
        assertFalse(
            "no migration may use ALTER TABLE ... DROP COLUMN (needs SQLite 3.35+/API 34+)",
            src.contains("DROP COLUMN")
        )
        assertFalse(
            "no migration may use ALTER TABLE ... RENAME COLUMN (needs SQLite 3.25+/API 24+)",
            src.contains("RENAME COLUMN")
        )
    }

    @Test
    fun `migration chain starts at version 1`() {
        val migrations = companionMigrations()
        assertEquals(1, migrations.minOf { it.startVersion })
    }

    @Test
    fun `no duplicate migration versions`() {
        val migrations = companionMigrations()
        val versions = migrations.map { it.startVersion to it.endVersion }
        assertEquals(
            "duplicate migration steps detected: $versions",
            versions.size,
            versions.distinct().size
        )
    }

    @Test
    fun `exported schema JSON exists and its version field matches the filename`() {
        val dir = schemasDir()
        val version = latestExportedSchemaVersion()
        val schemaFile = File(dir, "$version.json")
        assertTrue(
            "expected exported schema ${schemaFile.path} to exist; " +
                "dir contains: ${dir.list()?.joinToString()}",
            schemaFile.isFile
        )

        // Lightweight check without pulling in a JSON parser: the Room exporter writes
        // `"version": N` near the top of the file.
        val text = schemaFile.readText()
        val match = Regex("\"version\"\\s*:\\s*(\\d+)").find(text)
        assertTrue("could not find a \"version\" field in ${schemaFile.name}", match != null)
        assertEquals(
            "schema JSON version field does not match its filename ($version.json)",
            version,
            match!!.groupValues[1].toInt()
        )
    }

    @Test
    @Ignore(
        "Room in-memory databases cannot run in plain JVM unit tests: the stub android.jar " +
            "ContextWrapper/SQLite throw 'Stub!' RuntimeExceptions and no Robolectric is on " +
            "the classpath (same finding as ProbeInMemoryTest). Kept for reference; enabling " +
            "it requires adding Robolectric to testImplementation."
    )
    fun `in-memory database opens and Subscription insert-query-delete round-trips`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(StubContext(), SubscriptionDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.subscriptionDao()
            val subscription = Subscription(
                name = "Room smoke test",
                paymentAmount = 99.0,
                status = SubscriptionStatus.ACTIVE
            )
            val id = dao.insert(subscription)
            assertTrue("insert should return a positive row id, got $id", id > 0)

            val loaded = dao.getSubscriptionById(id)
            assertEquals("Room smoke test", loaded?.name)
            assertEquals(99.0, loaded?.paymentAmount!!, 0.0001)

            dao.delete(loaded)
            assertEquals(null, dao.getSubscriptionById(id))
        } finally {
            db.close()
        }
    }

    //region Recovery-path structural guards (pure JVM, no Robolectric)
    //
    // NOTE / documented limitation: the actual failure-and-rebuild behaviour of
    // buildWithRecovery() (createAndOpen throws -> backupDatabaseFile -> deleteDatabase ->
    // rebuild -> IllegalStateException) CANNOT be exercised on the plain JVM: it needs a real
    // Android Context and SQLite, while the stub android.jar throws "Stub!" RuntimeExceptions
    // and Robolectric is not on the classpath. Full recovery coverage requires an instrumented
    // test. What IS verifiable on the JVM is the structure that makes the recovery path correct:
    // a single MIGRATIONS array (the registration point of createAndOpen), the eager DB open,
    // the backupDatabaseFile step, and the absence of the old onDestructiveMigration callback.
    //region reflection helpers

    private fun companionInstance(): Any =
        SubscriptionDatabase::class.java.getDeclaredField("Companion").get(null)!!

    /**
     * Reads the private `val MIGRATIONS` companion property. A private companion val has a
     * backing field which (depending on Kotlin version/visibility inlining) lands either as an
     * instance field on the Companion object or as a private static field on the outer class;
     * both are probed, with a getter-method fallback by return type (Array of Migration).
     */
    private fun readMigrationsArray(): Array<*> {
        val companion = companionInstance()
        val fields = (SubscriptionDatabase::class.java.declaredFields + companion.javaClass.declaredFields)
            .filter { it.name == "MIGRATIONS" }
        for (f in fields) {
            f.isAccessible = true
            val receiver = if (Modifier.isStatic(f.modifiers)) null else companion
            val value = f.get(receiver)
            if (value is Array<*>) return value
        }
        // Fallback: a (possibly private) getter method returning Array<Migration>.
        val getter = (SubscriptionDatabase::class.java.declaredMethods + companion.javaClass.declaredMethods)
            .firstOrNull { m ->
                m.returnType.isArray &&
                    m.returnType.componentType != null &&
                    Migration::class.java.isAssignableFrom(m.returnType.componentType!!)
            }
        if (getter != null) {
            getter.isAccessible = true
            val value = getter.invoke(companion)
            if (value is Array<*>) return value
        }
        fail("no MIGRATIONS backing field or getter found on SubscriptionDatabase/Companion")
        throw AssertionError("unreachable")
    }
    //endregion

    private fun databaseSourceText(): String {
        val relative = listOf(
            "app/src/main/java/com/substrack/data/SubscriptionDatabase.kt",
            "src/main/java/com/substrack/data/SubscriptionDatabase.kt"
        )
        val cwd = System.getProperty("user.dir") ?: "."
        var dir: File? = File(cwd)
        while (dir != null) {
            for (rel in relative) {
                val f = File(dir, rel)
                if (f.isFile) return f.readText()
            }
            dir = dir.parentFile
        }
        fail("SubscriptionDatabase.kt source not found from working dir $cwd")
        throw AssertionError("unreachable")
    }

    /** Removes block comments and line comments so guard assertions only see code. */
    private fun stripComments(source: String): String =
        source
            .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
            .lineSequence()
            .filterNot { it.trimStart().startsWith("//") }
            .joinToString("\n")

    @Test
    fun `MIGRATIONS array is contiguous and reaches the latest schema version`() {
        val raw = readMigrationsArray()
        // Derive the expected count from the latest exported schema version so the
        // test does not break on every future migration (chain is 1->2 .. (n-1)->n,
        // i.e. n-1 migrations for version n).
        val latest = latestExportedSchemaVersion()
        assertEquals(
            "MIGRATIONS array must hold exactly ${latest - 1} migrations (1->2 .. ${latest - 1}->${latest})",
            latest - 1,
            raw.size
        )

        raw.forEachIndexed { i, element ->
            assertTrue(
                "MIGRATIONS[$i] must be a Migration, got ${element?.javaClass?.name}",
                element is Migration
            )
            val m = element as Migration
            assertEquals(
                "MIGRATIONS[$i] must be the ${i + 1}->${i + 2} migration in order " +
                    "(got ${m.startVersion}->${m.endVersion})",
                i + 1,
                m.startVersion
            )
            assertEquals(i + 2, m.endVersion)
        }

        // The chain must end exactly at the latest exported schema version.
        assertEquals(
            "MIGRATIONS must reach the latest exported schema version",
            latest,
            (raw.last() as Migration).endVersion
        )
    }

    @Test
    fun `every companion migration is the very same instance registered in MIGRATIONS`() {
        // Closes the gap flagged in review: a companion migration that is declared but
        // forgotten in the array/addMigrations call must fail the test loudly.
        val array = readMigrationsArray()
        val companions = companionMigrations()
        assertEquals(
            "MIGRATIONS array and companion migration declarations disagree in count",
            companions.size,
            array.size
        )
        for (m in companions) {
            assertTrue(
                "companion migration ${m.javaClass.simpleName} (${m.startVersion}->${m.endVersion}) " +
                    "is not registered in the MIGRATIONS array",
                array.any { it === m }
            )
        }
    }

    @Test
    fun `recovery helpers getDatabase, buildWithRecovery, createAndOpen and backupDatabaseFile exist`() {
        val companion = companionInstance()
        val methods = SubscriptionDatabase::class.java.declaredMethods + companion.javaClass.declaredMethods
        for (name in listOf("getDatabase", "buildWithRecovery", "createAndOpen", "backupDatabaseFile")) {
            assertNotNull(
                "expected companion method '$name' (recovery path) to exist",
                methods.firstOrNull { it.name == name }
            )
        }
        // getDatabase must stay public; the recovery helpers must be private implementation details.
        val getDatabase = methods.first { it.name == "getDatabase" }
        assertTrue("getDatabase should be public", java.lang.reflect.Modifier.isPublic(getDatabase.modifiers))
        for (name in listOf("buildWithRecovery", "createAndOpen", "backupDatabaseFile")) {
            val m = methods.first { it.name == name }
            assertTrue(
                "$name should be private (recovery is an implementation detail of getDatabase)",
                java.lang.reflect.Modifier.isPrivate(m.modifiers)
            )
        }
    }

    @Test
    fun `source registers migrations exactly once via addMigrations and force-opens the database`() {
        val src = stripComments(databaseSourceText())
        assertEquals(
            "expected exactly one addMigrations call (the single MIGRATIONS registration point " +
                "in createAndOpen)",
            1,
            Regex("addMigrations\\(").findAll(src).count()
        )
        assertTrue(
            "createAndOpen must register migrations from the shared MIGRATIONS array",
            src.contains("addMigrations(*MIGRATIONS)")
        )
        assertTrue(
            "createAndOpen must force-open the DB (db.openHelper.writableDatabase) so Room's " +
                "schema/identity validation runs inside buildWithRecovery's try-catch " +
                "(build() alone is lazy and never throws)",
            src.contains("openHelper.writableDatabase")
        )
    }

    @Test
    fun `source keeps the file backup, drops the destructive-migration callback and fails loudly`() {
        val src = stripComments(databaseSourceText())
        assertTrue(
            "backupDatabaseFile (best-effort .bak copy before destructive rebuild) must exist",
            src.contains("fun backupDatabaseFile")
        )
        assertTrue(
            "backupSubscriptions must still be present (kept for potential future use)",
            src.contains("fun backupSubscriptions")
        )
        assertFalse(
            "the onDestructiveMigration callback must be gone: it fired after tables were " +
                "already dropped, so the backup would be empty",
            src.contains("onDestructiveMigration")
        )
        assertTrue(
            "the recovery path must delete the database file before rebuilding",
            src.contains("deleteDatabase(\"subscription_database\")")
        )
        assertTrue(
            "final unrecoverable failure must surface a clear IllegalStateException message",
            src.contains("could not be rebuilt")
        )
    }
    //endregion
}