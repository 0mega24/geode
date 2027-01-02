package dev.omega24.geode.module.together

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import dev.omega24.geode.core.SafeFile
import dev.omega24.geode.core.log
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.listDirectoryEntries

/** The server as a player writes it; `https://` may be left out. Null for what is none, or would send all of it open. */
fun serverOf(text: String): URI? {
    val line = text.trim().lowercase().removeSuffix("/")
    val whole = if ("://" in line) line else "https://$line"
    return whole.takeIf(SERVER::matches)?.let(::URI)?.takeIf { it.host != null }
}

/** Without locks only to this PC. */
private val SERVER = Regex("""(https://[a-z0-9.-]+|http://(localhost|127\.0\.0\.1|\[::1]))(:\d{1,5})?""")

/** Only you get in, where the file system can say that; on Windows your own folder is closed already. */
private fun close(folder: Path) {
    try {
        Files.getFileAttributeView(folder, PosixFileAttributeView::class.java)?.setPermissions(OWNER)
    } catch (e: IOException) {
        log.warn("{} stays open to other users of this PC", folder, e)
    }
}

private val OWNER = PosixFilePermissions.fromString("rwx------")

/**
 * What belongs to one server: your yes, the sign-in, the keys of this PC and the goals. Another server begins with
 * nothing of it. The threads of the line write here too.
 */
class Kept(folder: Path, server: URI) {
    private val name = server.authority.replace(Regex("[^a-z0-9.-]"), "_")
    private val path = folder.resolve("$name.json")

    /** For your own copy of what the server has. */
    val copy: Path = folder.resolve("$name-copy.json")
    private val file = SafeFile(path, "Shared goals start again")
    private var all: JsonObject
    private var isGone = false

    init {
        folder.createDirectories()
        close(folder)
        all = file.read { JsonParser.parseString(it).asJsonObject } ?: JsonObject()
    }

    /** A newer question than the one that you said yes to is asked again. */
    val isAllowed @Synchronized get() = (all[YES]?.asInt ?: 0) >= QUESTION

    val token: String? @Synchronized get() = all[TOKEN]?.asString

    /** The company before the server that the window named. */
    val behind: String @Synchronized get() = all[BEHIND]?.asString.orEmpty()

    /** What [forget] leaves here: your copy, and what could not be read and was moved aside. */
    fun rest(): List<Path> = path.parent
        .listDirectoryEntries("$name-{copy,broken-*}.json")
        .sorted()

    @Synchronized
    operator fun get(name: String): JsonElement? = all[name]

    @Synchronized
    fun allow(now: Long) = set(mapOf(YES to JsonPrimitive(QUESTION), "at" to JsonPrimitive(now)))

    /** Your yes was for less. */
    fun askAgain(behind: String) = set(mapOf(YES to JsonPrimitive(0), BEHIND to JsonPrimitive(behind)))

    fun keep(token: String) = set(mapOf(TOKEN to JsonPrimitive(token)))

    @Synchronized
    fun set(new: Map<String, JsonElement>) {
        if (isGone || new.all { (name, value) -> all[name] == value }) return
        new.forEach(all::add)
        file.write("$all\n")
    }

    /** Nothing of it is left on this PC but the [rest], and a thread that is late brings nothing back. */
    @Synchronized
    fun forget() {
        isGone = true
        all = JsonObject()
        val _ = path.deleteIfExists()
    }

    private companion object {
        const val YES = "yes"
        const val TOKEN = "token"
        const val BEHIND = "behind"

        /** Higher when the window asks for more than before. */
        const val QUESTION = 1
    }
}
