package com.substrack.res

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Static-completeness check for the notification body templates used by
 * NotificationHelper.buildReminderMessage: every locale file must define all
 * six resources with the right element type, non-empty text, and the positional
 * format arguments the code passes:
 *
 *  - notification_message_ended (string):      %1$s (name), %2$s (nextDate)
 *  - notification_message_final (string):      %1$s (name), %2$s (nextDate)
 *  - notification_message_soon (plurals):      %1$s (name), %2$d (daysLeft), %3$s (nextDate)
 *  - notification_message_7    (plurals):      %1$s (name), %2$d (daysLeft)
 *  - notification_message_14   (plurals):      %1$s (name), %2$d (daysLeft)
 *  - notification_message_general (plurals):   %1$s (name), %2$d (daysLeft), %3$s (nextDate)
 *  - notification_message_periodic (string):   %1$s (name), exactly once
 *
 * Plain JVM test — reads the res XML files directly, no Android Context needed.
 */
class NotificationMessageResourcesTest {

    private val locales = listOf("values", "values-cs", "values-de", "values-hu", "values-it", "values-pl")

    private data class Resource(
        val type: String,           // "string" or "plurals"
        val texts: List<String>,    // string text, or all plural item texts
        val quantities: List<String> // plural quantity forms (empty for strings)
    )

    /** Resolve app/src/main/res/<locale>/strings.xml robustly (module dir or repo root cwd). */
    private fun stringsFile(locale: String): File {
        for (candidate in listOf(
            File("src/main/res/$locale/strings.xml"),
            File("app/src/main/res/$locale/strings.xml")
        )) {
            if (candidate.isFile) return candidate
        }
        var dir: File? = File(".").canonicalFile
        while (dir != null) {
            val candidate = File(dir, "app/src/main/res/$locale/strings.xml")
            if (candidate.isFile) return candidate
            dir = dir.parentFile
        }
        fail("Cannot locate app/src/main/res/$locale/strings.xml from ${File(".").absolutePath}")
        throw AssertionError("unreachable")
    }

    private fun parse(locale: String): Map<String, Resource> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            isXIncludeAware = false
        }
        val doc = factory.newDocumentBuilder().parse(stringsFile(locale))
        val root = doc.documentElement
        check(root.tagName == "resources") { "$locale: unexpected root <${root.tagName}>" }

        val result = mutableMapOf<String, Resource>()
        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node !is Element) continue
            val name = node.getAttribute("name")
            if (name.isBlank()) continue
            when (node.tagName) {
                "string" -> result[name] = Resource("string", listOf(node.textContent), emptyList())
                "plurals" -> {
                    val items = (0 until node.childNodes.length)
                        .map { node.childNodes.item(it) }
                        .filterIsInstance<Element>()
                        .filter { it.tagName == "item" }
                    result[name] = Resource(
                        "plurals",
                        items.map { it.textContent },
                        items.map { it.getAttribute("quantity") }
                    )
                }
            }
        }
        return result
    }

    private fun requireNonBlankAndArgs(res: Map<String, Resource>, name: String, vararg args: String) {
        val r = res[name]
        if (r == null) fail("$name is missing")
        val resource = r!!
        assertTrue("$name must not be empty", resource.texts.all { it.isNotBlank() })
        for (text in resource.texts) {
            for (arg in args) {
                assertTrue(
                    "$name must use format argument $arg (the code passes positional args); got: $text",
                    text.contains(arg)
                )
            }
        }
    }

    private fun requireString(res: Map<String, Resource>, name: String, vararg args: String) {
        val r = res[name]
        if (r == null) fail("$name is missing")
        assertEquals("$name must be a <string> (code uses resources.getString)", "string", r!!.type)
        requireNonBlankAndArgs(res, name, *args)
    }

    private fun requirePlurals(res: Map<String, Resource>, name: String, vararg args: String) {
        val r = res[name]
        if (r == null) fail("$name is missing")
        assertEquals("$name must be <plurals> (code uses resources.getQuantityString)", "plurals", r!!.type)
        assertTrue("$name must have at least one item", r.texts.isNotEmpty())
        requireNonBlankAndArgs(res, name, *args)
    }

    @Test
    fun `periodic message string exists with exactly one name argument`() {
        // Periodic reminders (sub.hasPeriodicReminders()) use
        // R.string.notification_message_periodic via getString(id, name) —
        // a plain <string> with exactly one positional argument %1$s.
        for (locale in locales) {
            val res = parse(locale)
            val name = "notification_message_periodic"

            val r = res[name]
            if (r == null) fail("$locale/$name is missing")
            assertEquals(
                "$locale/$name must be a <string> (code uses resources.getString)",
                "string",
                r!!.type
            )
            assertTrue("$locale/$name must not be empty", r.texts.all { it.isNotBlank() })

            for (text in r.texts) {
                val occurrences = text.split("%1\$s").size - 1
                assertEquals(
                    "$locale/$name must contain exactly one %1\$s argument; got: $text",
                    1,
                    occurrences
                )
            }
        }
    }

    @Test
    fun `all six notification message templates exist in every locale`() {
        for (locale in locales) {
            val res = parse(locale)

            // Strings — resources.getString(id, name, nextDate)
            requireString(res, "notification_message_ended", "%1\$s", "%2\$s")
            requireString(res, "notification_message_final", "%1\$s", "%2\$s")

            // Plurals — resources.getQuantityString(id, daysLeft, ...)
            requirePlurals(res, "notification_message_soon", "%1\$s", "%2\$d", "%3\$s")
            requirePlurals(res, "notification_message_7", "%1\$s", "%2\$d")
            requirePlurals(res, "notification_message_14", "%1\$s", "%2\$d")
            requirePlurals(res, "notification_message_general", "%1\$s", "%2\$d", "%3\$s")
        }
    }

    @Test
    fun `quantity plurals cover one and other forms`() {
        // Android's plural resolution requires an "other" form; the 1..N days
        // ranges also hit "one" (singular). Locales with extra forms (few/many)
        // are fine as long as one+other are present.
        val plurals = listOf(
            "notification_message_soon",
            "notification_message_7",
            "notification_message_14",
            "notification_message_general"
        )
        for (locale in locales) {
            val res = parse(locale)
            for (name in plurals) {
                val quantities = res.getValue(name).quantities
                assertTrue("$locale/$name missing 'one' form; got $quantities", quantities.contains("one"))
                assertTrue("$locale/$name missing 'other' form; got $quantities", quantities.contains("other"))
            }
        }
    }
}