package dev.omega24.geode.module.wiki

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.data.SkyItem
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.data.Web
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.CompletableFuture
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** The SkyBlock Wiki. A page that you read stays on the disk for two days, so the wiki is not asked again and again. */
object Wiki {
    private const val SITE = "https://hypixelskyblock.minecraft.wiki"

    /** As many books of one enchantment may come before the next item. */
    private const val LEVELS = 10
    private const val KEPT = 48 * 60 * 60 * 1000L
    private val folder = dataDir.resolve("wiki")

    /** The pages that you read last, the newest first. */
    val lately = ArrayDeque<String>()

    fun opened(title: String) {
        lately.remove(title)
        lately.addFirst(title)
        if (lately.size > 6) lately.removeLast()
    }

    /** Items whose name fits what you type, without asking the wiki at each key. */
    fun guess(typed: String, most: Int) = SkyItems.catalog
        ?.find(typed, most * LEVELS)
        .orEmpty()
        .map { page(it) to it.id }
        .distinctBy { it.first }
        .take(most)
        .map { (page, id) -> page to SkyItems.stack(id) }

    /** All levels of an enchantment are on one page. */
    fun page(item: SkyItem) = name(if (item.isBook) item.name.substringBeforeLast(' ') else item.name, item.isPet)

    /** Without the reforge, stars and level, which are not a part of the page's name. */
    fun name(shown: String, isPet: Boolean) = shown.replace(EXTRA, "").trim() + if (isPet) " Pet" else ""

    private val EXTRA = Regex("""§.|\[Lvl [^]]+]|[^\p{L}\p{N}' -]""")

    /** Where the browser finds [what]. */
    fun address(what: String) = "$SITE/w/Special:Search?search=${encode(what)}"

    /** The page called [what], or else the one that the search finds first. An old copy is better than none. */
    fun find(what: String): CompletableFuture<WikiPage> = CompletableFuture.supplyAsync {
        // Names of pages may hold signs that a file cannot have.
        val file = folder.resolve(encode(what.lowercase()) + ".json")
        val old = if (file.exists()) file.readText() else null
        val isNew = old != null && System.currentTimeMillis() - file.getLastModifiedTime().toMillis() < KEPT
        if (old != null && (isNew || Web.isOff)) return@supplyAsync read(old)
        try {
            val new = load(what) ?: load(search(what)) ?: throw IOException("the wiki has nothing about $what")
            folder.createDirectories()
            file.writeText(new)
            read(new)
        } catch (error: IOException) {
            read(old ?: throw error)
        }
    }

    private fun read(text: String): WikiPage {
        val page = json(text).getAsJsonObject("parse")
        return WikiPage.read(page.get("title").asString, page.get("text").asString)
    }

    /** Null when the wiki has no page with this name. */
    private fun load(name: String) = Web
        .text("$SITE/api.php?action=parse&page=${encode(name)}&prop=text&redirects=1&format=json&formatversion=2")
        .takeIf { json(it).has("parse") }

    private fun search(what: String): String {
        val text = Web.text("$SITE/api.php?action=query&list=search&srsearch=${encode(what)}&srlimit=1&format=json")
        val found = json(text).getAsJsonObject("query")?.getAsJsonArray("search")
        if (found == null || found.isEmpty) throw IOException("the wiki has nothing about $what")
        return found[0].asJsonObject.get("title").asString
    }

    private fun json(text: String): JsonObject = JsonParser.parseString(text).asJsonObject

    private fun encode(text: String) = URLEncoder.encode(text, Charsets.UTF_8)
}
