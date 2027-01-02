package dev.omega24.geode.module.together

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import dev.omega24.geode.core.SafeFile
import java.net.URI
import java.net.URISyntaxException
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists

/** The server as a player writes it; `https://` may be left out. Null for what is none, or would send all of it open. */
fun serverOf(text: String): URI? {
    val line = text.trim().lowercase().removeSuffix("/")
    val uri = try {
        URI(if ("://" in line) line else "https://$line")
    } catch (_: URISyntaxException) {
        return null
    }
    val isHere = uri.scheme == "http" && uri.host in HERE
    val isOnlyServer = uri.userInfo == null && uri.path.isNullOrEmpty() && uri.query == null && uri.fragment == null
    return uri.takeIf { it.host != null && isOnlyServer && (isHere || it.scheme == "https") }
}

private val HERE = setOf("localhost", "127.0.0.1", "[::1]")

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
        folder.toFile().let { closed -> check(closed.setExecutable(false, false) && closed.setExecutable(true, true)) }
        all = file.read { JsonParser.parseString(it).asJsonObject } ?: JsonObject()
    }

    /** A newer question than the one that you said yes to is asked again. */
    val isAllowed @Synchronized get() = (all[YES]?.asInt ?: 0) >= QUESTION

    val token: String? @Synchronized get() = all[TOKEN]?.asString

    @Synchronized
    operator fun get(name: String): JsonElement? = all[name]

    @Synchronized
    fun allow(now: Long) = set(mapOf(YES to JsonPrimitive(QUESTION), "at" to JsonPrimitive(now)))

    fun keep(token: String) = set(mapOf(TOKEN to JsonPrimitive(token)))

    @Synchronized
    fun set(new: Map<String, JsonElement>) {
        if (isGone || new.all { (name, value) -> all[name] == value }) return
        new.forEach(all::add)
        file.write("$all\n")
    }

    /** Nothing of it is left on this PC but the copy that you wanted, and a thread that is late brings nothing back. */
    @Synchronized
    fun forget() {
        isGone = true
        val _ = path.deleteIfExists()
    }

    private companion object {
        const val YES = "yes"
        const val TOKEN = "token"

        /** Higher when the window asks for more than before. */
        const val QUESTION = 1
    }
}
