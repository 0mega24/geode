package dev.omega24.geode

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.together.Fact
import dev.omega24.geode.together.Messages
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import java.io.File

/** The server reads the same samples in its own tests, so both sides mean the same by a message. */
class TogetherTest {
    private val samples = JsonParser.parseString(File("../server/schema/together.sample.json").readText()).asJsonObject

    @TestFactory
    fun `messages of the server`() = listOf<Pair<String, (JsonElement) -> Any>>(
        "told" to Messages::told,
        "word" to Messages::word,
        "token" to Messages::token,
    ).flatMap { (kind, read) ->
        val both = samples["messages"].asJsonObject[kind].asJsonObject
        cases(both, "good", "bad") { message -> runCatching { read(message) }.isSuccess }
    }

    @TestFactory
    fun `only facts of the table`() = cases(samples["facts"].asJsonObject, "known", "unknown") {
        val fact = it.asJsonObject
        Fact(fact["scope"].asString, fact["kind"].asString, fact["key"].asString, fact["value"].asInt).isKnown
    }

    @TestFactory
    fun `what Mojang is told`() = table(
        *samples["joins"]
            .asJsonArray
            .map { it.asJsonObject }
            .map {
                Case(it["address"].asString, it["address"].asString to it["word"].asString, it["join"].asString)
            }.toTypedArray(),
    ) { (address, word) -> Messages.join(address, word) }

    private fun cases(both: JsonObject, yes: String, no: String, rule: (JsonElement) -> Boolean): List<DynamicTest> =
        table(
            *listOf(yes to true, no to false)
                .flatMap { (group, result) ->
                    both[group].asJsonObject.entrySet().map { Case("$group: ${it.key}", it.value, result) }
                }.toTypedArray(),
            rule = rule,
        )
}
