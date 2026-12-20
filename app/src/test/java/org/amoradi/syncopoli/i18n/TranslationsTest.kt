package org.amoradi.syncopoli.i18n

import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Checks every translation against the English strings: nothing missing or left over, the same
 * placeholders, and the plural forms each language needs. Catches what breaks a translated screen
 * at run time (a crash on a missing %1$s) before it reaches a phone.
 */
class TranslationsTest {
    private val res = File("src/main/res")

    /** For plurals, [items] holds each quantity's placeholders. */
    private data class Entry(val placeholders: Set<String>, val items: Map<String, Set<String>>?)

    private fun load(dir: File): Map<String, Entry> {
        val out = mutableMapOf<String, Entry>()
        dir.listFiles { f -> f.name.startsWith("strings") && f.name.endsWith(".xml") }.orEmpty().forEach { f ->
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f)
            val nodes = doc.documentElement.childNodes
            for (i in 0 until nodes.length) {
                val e = nodes.item(i) as? Element ?: continue
                if (e.getAttribute("translatable") == "false") continue
                val name = e.getAttribute("name")
                out[name] = when (e.tagName) {
                    "plurals" -> {
                        val list = e.getElementsByTagName("item")
                        val items = (0 until list.length).associate {
                            val item = list.item(it) as Element
                            item.getAttribute("quantity") to placeholders(item.textContent).toSet()
                        }
                        Entry(items.values.flatten().toSet(), items)
                    }
                    else -> Entry(placeholders(e.textContent).toSet(), null)
                }
            }
        }
        return out
    }

    private fun placeholders(s: String) =
        Regex("""%(\d+\$)?[-#+ 0,(]*\d*(\.\d+)?[sdf]""").findAll(s.replace("%%", "")).map { it.value }.toList()

    private val languages get() = res.listFiles { f -> f.isDirectory && Regex("values-[a-z]{2}(-r[A-Z]{2})?").matches(f.name) }.orEmpty()

    /** Plural forms each language uses (CLDR), as Android picks them. */
    private val pluralForms = mapOf(
        "cs" to setOf("one", "few", "many", "other"),
        "ru" to setOf("one", "few", "many", "other"),
        "uk" to setOf("one", "few", "many", "other"),
        "ja" to setOf("other"),
        "fr" to setOf("one", "many", "other"),
        "es" to setOf("one", "many", "other"),
        "it" to setOf("one", "many", "other"),
        "pt" to setOf("one", "many", "other"),
    ).withDefault { setOf("one", "other") }

    /** Languages whose "one" form also covers numbers other than 1 (21, 31...). */
    private val oneCoversMore = setOf("ru", "uk")

    @Test
    fun everyLanguageIsCompleteAndMatchesTheEnglishPlaceholders() {
        val english = load(File(res, "values"))
        assertTrue("no English strings found", english.size > 50)
        val problems = mutableListOf<String>()
        for (dir in languages) {
            val lang = dir.name.removePrefix("values-").substringBefore("-r")
            val t = load(dir)
            if (t.isEmpty()) continue
            (english.keys - t.keys).forEach { problems += "${dir.name}: missing $it" }
            (t.keys - english.keys).forEach { problems += "${dir.name}: not in English: $it" }
            for ((name, en) in english) {
                val tr = t[name] ?: continue
                if (tr.placeholders != en.placeholders) problems += "${dir.name}: $name has ${tr.placeholders}, English has ${en.placeholders}"
                if (en.items != null) {
                    val need = pluralForms.getValue(lang)
                    if (tr.items?.keys != need) problems += "${dir.name}: $name has plural forms ${tr.items?.keys}, needs $need"
                    // Every form keeps the count, except "one" where it only means 1 ("Every hour").
                    // In Russian and Ukrainian "one" also covers 21, 31..., so the number must stay.
                    tr.items?.forEach { (q, ph) ->
                        val mayDrop = q == "one" && lang !in oneCoversMore && ph.isEmpty()
                        if (ph != en.placeholders && !mayDrop) problems += "${dir.name}: $name[$q] has $ph, English has ${en.placeholders}"
                    }
                }
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
