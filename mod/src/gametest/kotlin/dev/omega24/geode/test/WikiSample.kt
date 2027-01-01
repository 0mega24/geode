package dev.omega24.geode.test

import com.google.gson.JsonObject
import dev.omega24.geode.core.dataDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

/** A page as the wiki sends it: a box with facts, a table, a tree of parts and a recipe. */
object WikiSample {
    const val NAME = "Aspect of the End"

    /** Puts it where the mod keeps the pages that it has read, and says which folder that is. */
    fun write(): Path {
        fun link(name: String) = "<a href='/w/${name.replace(' ', '_')}'>$name</a>"

        fun fact(name: String, value: String) =
            "<div class='infobox-row-label'>$name</div><div class='infobox-row-value'>$value</div>"

        fun item(count: String, name: String) =
            "<span class='spriteicon'><a href='/w/${name.replace(' ', '_')}'><img src='a.png' /></a></span> " +
                "<span class='color-green'>$count</span>&#160;${link(name)}"

        fun slot(name: String, count: Int) = "<span class='invslot'><span class='invslot-item' " +
            "data-minetip-title='$name'><img alt='$name.png' /><span class='invslot-stacksize'>$count</span></span></span>"
        val html = "<div class='infobox'><div class='infobox-header'>Item Metadata</div>" +
            "<div class='infobox-row-label'>Item ID</div><div class='infobox-row-value'>" +
            "<code>ASPECT_OF_THE_END_WITH_A_VERY_LONG_NAME</code></div>" +
            (1..14).joinToString("") { fact("Fact $it", "$it") } + "</div>" +
            "<h3>Shop Purchase</h3><table class='wikitable'><tr><th>Merchant</th><th>Cost</th><th>Stock</th></tr>" +
            "<tr><td>${item("", "Tomioka")}</td><td>${item("1", "Enchanted Diamond")}<br />" +
            "${item("16", "Enchanted Eye of Ender")}</td><td>5</td></tr></table>" +
            "<h3>Crafting</h3>" +
            "<div class='mcui'><div class='mcui-row'>${slot("Glacite Jewel", 16)}</div>" +
            "<div class='mcui-row'>${slot("Diamond", 32)}</div>" +
            "<div class='mcui-output'>${slot("Aspect of the End", 1)}</div></div>" +
            "<h3>Forging Tree</h3><ul><li>${item("1", "Bejeweled Handle")}<ul><li>${item("3", "Glacite Jewel")}" +
            "</li><li>${item("20,480", "Diamond")}</li></ul></li></ul>"
        val page = JsonObject().apply {
            addProperty("title", "Aspect of the End")
            addProperty("text", html.replace('\'', '"'))
        }
        val folder = dataDir.resolve("wiki").createDirectories()
        folder.resolve("aspect+of+the+end.json").writeText(JsonObject().apply { add("parse", page) }.toString())
        return folder
    }
}
