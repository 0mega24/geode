package dev.omega24.geode.module.backup

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.SafeFile
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Names
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.StorageContents
import java.io.IOException
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.moveTo
import kotlin.io.path.name
import kotlin.io.path.outputStream
import kotlin.io.path.readText

/** A zip with what you have done, as text by the name of its file: `Mango/souls.json`. See docs/design/progress-file.md. */
object ProgressFile {
    const val SETTINGS = "settings.json"
    private const val ABOUT = "geode.json"
    private const val WAYPOINTS = "waypoints.json"
    private const val STORAGE = "storage.json"
    private const val VERSION = 1
    private const val MOST_BYTES = 20_000_000
    private val PROFILE = Regex("""[\p{L} ]+""")
    private val GSON = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    /**
     * Only what somebody has looked at: no name of another player, no account, no chat and no item with its hidden data
     * may be in it. A new file is missing here until then.
     */
    private val KEPT = setOf(
        *arrayOf("goals", "souls", "kills", "sessions", "due", "minions", "museum", "bags", "favourites", "names"),
        *arrayOf("layouts", "mineshafts", "nucleus", "flowstate", "skills", "powder_spent", "scoreboard"),
    ).map { "$it.json" }.toSet()

    fun names(folder: Path): List<String> =
        if (folder.exists()) {
            folder
                .listDirectoryEntries()
                .filter { it.extension == "zip" }
                .map { it.name }
                .sorted()
        } else {
            emptyList()
        }

    /** What of the [profiles] and of all of them goes along. */
    fun files(profiles: Map<String, Path>, data: Path): Map<String, String> {
        val own =
            profiles.filterKeys(PROFILE::matches).flatMap { (name, folder) ->
                KEPT.map { "$name/$it" to folder.resolve(it) }
            }
        return (own + (WAYPOINTS to data.resolve(WAYPOINTS)))
            .filter { it.second.exists() }
            .associate { (name, file) -> name to file.readText() }
    }

    /** How much of each item lies where, on the profile that you play on. Only to read: the pages tell it again. */
    fun storage(): Map<String, String> {
        val name = StorageContents
            .profiles()
            .entries
            .firstOrNull { it.value.name == StorageContents.profile }
            ?.key
        val pages = StorageContents.shelves.groupBy(Names::of).mapValues { (_, all) ->
            all
                .flatMap { it.items }
                .filter { !it.isEmpty }
                .groupingBy(SkyItems::id)
                .fold(0L) { sum, stack -> sum + stack.count }
        }
        return if (name ==
            null
        ) {
            emptyMap()
        } else {
            mapOf("$name/$STORAGE" to GSON.toJson(mapOf("pages" to pages, "sacks" to Sacks.all)))
        }
    }

    fun write(to: Path, files: Map<String, String>, version: String) {
        val about = JsonObject().apply {
            addProperty("version", VERSION)
            addProperty("made", "${Dates.local().toLocalDate()}")
            addProperty("geode", version)
        }
        val part = to.resolveSibling("${to.name}.part")
        ZipOutputStream(part.outputStream()).use { zip ->
            for ((name, text) in mapOf(ABOUT to "$about") + files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(GSON.toJson(JsonParser.parseString(text)).toByteArray())
            }
        }
        part.moveTo(to)
    }

    /** All of it, or an [IOException] that says what is wrong with it. */
    fun read(file: Path): Map<String, String> = try {
        ZipFile(file.toFile()).use { zip ->
            var left = MOST_BYTES
            val all = zip.entries().asSequence().filter { !it.isDirectory }.associate { entry ->
                if (!isKnown(entry.name)) throw IOException("it has a file that is not from Geode")
                val bytes = zip.getInputStream(entry).use { it.readNBytes(left + 1) }
                left -= bytes.size
                if (left < 0) throw IOException("it is too large")
                entry.name to bytes.decodeToString()
            }
            check(all)
            all
        }
    } catch (e: ZipException) {
        throw IOException("it is no file of export", e)
    }

    private fun isKnown(name: String): Boolean {
        if (name in setOf(ABOUT, SETTINGS, WAYPOINTS)) return true
        val (profile, file) = name.split('/').takeIf { it.size == 2 } ?: return false
        return PROFILE.matches(profile) && (file in KEPT || file == STORAGE)
    }

    private fun check(all: Map<String, String>) {
        val version = try {
            all.mapValues { JsonParser.parseString(it.value).asJsonObject }[ABOUT]?.get("version")?.asInt
        } catch (e: JsonParseException) {
            broken(e)
        } catch (e: IllegalStateException) {
            broken(e)
        }
        if (version != VERSION) {
            throw IOException(if (version == null) "it is no file of export" else "it is from a newer Geode")
        }
    }

    private fun broken(e: RuntimeException): Nothing = throw IOException("a file in it is broken", e)

    /** Each file takes the place of the one that is there. */
    fun put(files: Map<String, String>, data: Path, folderOf: (String) -> Path) {
        for ((name, text) in files) {
            val (profile, file) = name.split('/').takeIf { it.size == 2 } ?: listOf("", name)
            when {
                file in KEPT -> SafeFile(folderOf(profile).resolve(file)).write(text)
                file == WAYPOINTS -> SafeFile(data.resolve(file)).write(text)
            }
        }
    }
}
