package dev.omega24.geode.together

import com.google.gson.JsonArray
import com.google.gson.JsonElement

// Reads JSON that a stranger wrote: what has another form than asked for is an IllegalArgumentException.

private const val MOST_MEMBERS = 8

internal val ACCOUNT = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")

internal fun JsonElement.whole() =
    takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asString?.toLongOrNull()

internal fun JsonElement.list(name: String, most: Int) = field(name).list(most)

internal fun JsonElement.list(most: Int): JsonArray {
    require(isJsonArray && asJsonArray.size() <= most) { "a bad list" }
    return asJsonArray
}

internal fun texts(json: JsonElement, most: Int) = json.list(most).map {
    require(it.isJsonPrimitive) { "a list with something else" }
    it.asString
}

internal fun <T> JsonElement.byAccount(name: String, read: (JsonElement) -> T): Map<String, T> {
    val all = field(name)
    require(all.isJsonObject && all.asJsonObject.size() <= MOST_MEMBERS) { "bad $name" }
    return all.asJsonObject.asMap().mapValues { (account, one) ->
        require(ACCOUNT.matches(account)) { "a member is no account" }
        read(one)
    }
}

internal fun <E : Enum<E>> JsonElement.oneOf(all: List<E>, name: String): E {
    val word = text(name)
    return requireNotNull(all.find { it.name.lowercase() == word }) { "bad $name" }
}

internal fun JsonElement.field(name: String): JsonElement {
    require(isJsonObject) { "no object" }
    return requireNotNull(asJsonObject[name]) { "$name is missing" }
}

internal fun JsonElement.text(name: String, form: Regex? = null): String {
    val value = field(name)
    require(value.isJsonPrimitive && value.asJsonPrimitive.isString) { "$name is no text" }
    return value.asString.also { require(form == null || form.matches(it)) { "bad $name" } }
}
