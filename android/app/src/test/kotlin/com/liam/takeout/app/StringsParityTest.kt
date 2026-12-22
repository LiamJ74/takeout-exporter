package com.liam.takeout.app

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StringsParityTest {
    private fun load(dir: String): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/$dir/strings.xml"))
        val nodes = doc.getElementsByTagName("string")
        val pairs = (0 until nodes.length).map {
            val n = nodes.item(it)
            n.attributes.getNamedItem("name").nodeValue to n.textContent
        }
        val names = pairs.map { it.first }
        assertEquals(names.toSet().size, names.size, "duplicate name in $dir/strings.xml")
        return pairs.toMap()
    }

    @Test
    fun sameKeys() = assertEquals(load("values").keys, load("values-en").keys)

    /** Every translation must carry exactly the base keys and the same printf placeholders (%1$d, %2$s…). */
    @Test
    fun everyLocaleMatchesBaseKeysAndPlaceholders() {
        val base = load("values")
        val holes = Regex("%\\d\\$[sd]")
        val locales = File("src/main/res").listFiles { f ->
            f.isDirectory && f.name.startsWith("values-") && File(f, "strings.xml").exists()
        }!!.sortedBy { it.name }
        assertTrue(locales.size >= 2, "expected the translations to be present")
        for (dir in locales) {
            val loc = load(dir.name)
            assertEquals(base.keys, loc.keys, "${dir.name}: keys differ from base")
            for ((k, v) in loc) assertEquals(
                holes.findAll(base.getValue(k)).map { it.value }.sorted().toList(),
                holes.findAll(v).map { it.value }.sorted().toList(),
                "${dir.name}/$k: placeholders differ from base",
            )
        }
    }

    @Test
    fun noBrandTokens() {
        // Text may name Google to explain the app's purpose (moving Google Photos); it must not
        // impersonate Google (no logo — guarded by IconNeutralTest) nor claim unrelated brands.
        val banned = listOf("gmail", "youtube")
        for (dir in listOf("values", "values-en")) for ((k, v) in load(dir)) {
            val s = "$k $v".lowercase()
            assertTrue(banned.none { it in s }, "$dir/$k contains a banned brand token")
        }
    }
}
