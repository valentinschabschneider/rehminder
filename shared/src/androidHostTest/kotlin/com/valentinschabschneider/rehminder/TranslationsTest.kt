package com.valentinschabschneider.rehminder

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import org.w3c.dom.Element

/** Fails when a language is incomplete or missing from Android's language setting. */
class TranslationsTest {
    private val folders = File("src/commonMain/composeResources")
        .listFiles { file -> file.name.startsWith("values") }!!
    private val english = strings(folders.single { it.name == "values" })
    private val translations = folders.filter { it.name != "values" }

    @Test
    fun everyLanguageHasTheSameTexts() = translations.forEach {
        assertEquals(english.keys, strings(it).keys, "Texts in ${it.name}")
    }

    @Test
    fun placeholdersMatchEnglish() = translations.forEach { folder ->
        strings(folder).forEach { (name, text) ->
            assertEquals(placeholders(english.getValue(name)), placeholders(text), "${folder.name}: $name")
        }
    }

    @Test
    fun everyLanguageCanBeSelected() {
        val config = parse(File("../androidApp/src/main/res/xml/locales_config.xml"))
        val locales = config.getElementsByTagName("locale")
        val offered = (0 until locales.length).map { (locales.item(it) as Element).getAttribute("android:name") }
        assertEquals(translations.map { it.name.removePrefix("values-") }.toSet() + "en", offered.toSet())
    }

    private fun strings(folder: File): Map<String, String> {
        val root = parse(File(folder, "strings.xml"))
        val nodes = (0 until root.childNodes.length).map { root.childNodes.item(it) }
        return nodes.filterIsInstance<Element>().associate { it.getAttribute("name") to it.textContent }
    }

    private fun placeholders(text: String) = Regex("""%\d+\$[sd]""").findAll(text).map { it.value }.toSet()

    private fun parse(file: File): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
}
