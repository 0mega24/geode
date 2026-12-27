package dev.omega24.geode.data

import dev.omega24.geode.core.log
import java.io.IOException
import java.net.http.HttpResponse
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** Keeps the newest copy of the NotEnoughUpdates data as one zip in [folder]. All of it blocks. */
class NeuRepo(private val folder: Path) {
    private val zip = folder.resolve("neu.zip")
    private val version = folder.resolve("neu.version")

    fun read(): Catalog? =
        if (!zip.exists()) {
            null
        } else {
            try {
                Catalog.read(zip)
            } catch (e: IOException) {
                log.warn("The saved item data is broken and will be downloaded again", e)
                version.deleteIfExists()
                null
            }
        }

    /** Returns the new data, or null when we have the newest already or the internet does not answer. */
    fun update(): Catalog? {
        if (Web.isOff) return null
        val part = folder.createDirectories().resolve("neu.zip.part")
        return try {
            // This answer is the version alone instead of the whole commit.
            val newest = Web.get(NEWEST, HttpResponse.BodyHandlers.ofString(), "application/vnd.github.sha").trim()
            if (!SHA.matches(newest)) throw IOException("an odd version: ${newest.take(80)}")
            if (zip.exists() && version.exists() && version.readText() == newest) return null
            Web.get("$DOWNLOAD/$newest", HttpResponse.BodyHandlers.ofFile(part))
            // Read it before it takes the place of the old one, so a bad download breaks nothing.
            val catalog = Catalog.read(part)
            if (catalog.items.size < FEWEST) throw IOException("only ${catalog.items.size} items")
            part.moveTo(zip, StandardCopyOption.REPLACE_EXISTING)
            version.writeText(newest)
            log.info("New item data: {} items, version {}", catalog.items.size, newest.take(7))
            catalog
        } catch (e: IOException) {
            log.warn("No new item data: {}", e.toString())
            null
        } finally {
            part.deleteIfExists()
        }
    }

    private companion object {
        const val REPO = "NotEnoughUpdates/NotEnoughUpdates-REPO"
        const val NEWEST = "https://api.github.com/repos/$REPO/commits/master"
        const val DOWNLOAD = "https://codeload.github.com/$REPO/zip"
        const val FEWEST = 1000
        val SHA = Regex("[0-9a-f]{40}")
    }
}
