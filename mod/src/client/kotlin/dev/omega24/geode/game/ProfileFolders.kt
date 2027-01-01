package dev.omega24.geode.game

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.SafeFile
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/**
 * Which folder of [root] holds what belongs to a profile. Another account, or a new profile, can have the same name,
 * so the name alone is not enough. The first one keeps the folder with only the name, and no file ever moves.
 */
class ProfileFolders(private val root: Path) {
    private val file = SafeFile(root.resolve("profiles.json"))

    /** By folder, the one that you played on last at the end. */
    private val owners by lazy { file.read { JsonParser.parseString(it).asJsonObject } ?: JsonObject() }

    /** For [account] on the profile [name]. [id] is what Hypixel calls it, and null until Hypixel has told. */
    fun of(name: String, account: String, id: String?): String {
        val mine = owners.keySet().filter { text(it, "account") == account && text(it, "name") == name }
        val known = if (id == null) mine.lastOrNull() else mine.find { text(it, "id") == id }
        val folder = known ?: mine.find { id != null && text(it, "id") == null } ?: free(name, id ?: account)
        own(folder, name, account, id ?: text(folder, "id"))
        return folder
    }

    /** The folder of each profile of [account] by its name, and those from before there were owners. */
    fun all(account: String): Map<String, String> {
        val old =
            root.listDirectoryEntries().filter { it.isDirectory() && !owners.has(it.name) }.associate {
                it.name to it.name
            }
        val mine = owners.keySet().filter { text(it, "account") == account }
        return old + mine.mapNotNull { folder -> text(folder, "name")?.let { it to folder } }
    }

    /** The name, or when it has an owner the name with the start of [key]. */
    private fun free(name: String, key: String) =
        if (!owners.has(name)) name else "$name-${key.filter(Char::isLetterOrDigit).take(SHORT)}"

    private fun own(folder: String, name: String, account: String, id: String?) {
        val owner = JsonObject().apply {
            addProperty("name", name)
            addProperty("account", account)
            if (id != null) addProperty("id", id)
        }
        if (owners.keySet().lastOrNull() == folder && owners[folder] == owner) return
        owners.remove(folder)
        owners.add(folder, owner)
        file.write(Gson().toJson(owners))
    }

    private fun text(folder: String, key: String) = owners.getAsJsonObject(folder)?.get(key)?.asString

    private companion object {
        const val SHORT = 8
    }
}
