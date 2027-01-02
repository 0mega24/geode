package dev.omega24.geode

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.together.Fact
import dev.omega24.geode.together.GoalCounting
import dev.omega24.geode.together.Messages
import dev.omega24.geode.together.OwnedItems
import dev.omega24.geode.together.PartyRun
import dev.omega24.geode.together.Ping
import dev.omega24.geode.together.SeenChest
import dev.omega24.geode.together.Wanted
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import java.io.File

/** The server reads the same samples in its own tests, so both sides mean the same by a message. */
class TogetherTest {
    private val samples = JsonParser.parseString(File("../server/schema/together.sample.json").readText()).asJsonObject

    @TestFactory
    fun `messages of the server`() = listOf<Pair<String, (JsonElement) -> Any>>(
        "told" to Messages::told,
        "ping" to Messages::ping,
        "goal" to Messages::lockedGoal,
        "wanted" to { json -> Messages.wanted(json) },
        "goals" to Messages::goalIds,
        "answer" to Messages::answer,
        "word" to Messages::word,
        "token" to Messages::token,
    ).flatMap { (kind, read) ->
        val both = samples["messages"].asJsonObject[kind].asJsonObject
        cases(both, "good", "bad") { message -> runCatching { read(message) }.isSuccess }
    }

    @TestFactory
    fun `what we send is what the server reads`() = table(
        Case("here", Messages.here(PartyRun("m12AB", setOf(ANNA, BEN))), sample("here")),
        Case("seen", Messages.seen(listOf(Fact("dungeon", "secret", "Deathmite/3", 1))), sample("seen")),
        Case("place", Messages.place(Ping(ANNA, -120, 69, 34, 0)), sample("place")),
        Case(
            "wanted",
            Messages.json(
                Wanted(GoalCounting.GAINED, mapOf(TITANIUM to 512), setOf(ANNA, BEN), 1_798_700_000_000),
            ),
            sample("wanted"),
        ),
        Case("pc", Messages.json(Messages.card(sample("pc"))), sample("pc")),
        Case(
            "report",
            Messages.report(
                OwnedItems(
                    1_798_700_000_000,
                    mapOf(TITANIUM to 140),
                    mapOf("c".repeat(32) to SeenChest(1_798_600_000_000, mapOf(TITANIUM to 64))),
                ),
            ),
            sample("report"),
        ),
    ) { it }

    private fun sample(kind: String) =
        samples["messages"]
            .asJsonObject[kind]
            .asJsonObject["good"]
            .asJsonObject["plain"]
            .asJsonObject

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

    private companion object {
        const val TITANIUM = "ENCHANTED_TITANIUM"
        const val ANNA = "00000000-0000-4000-8000-00000000000a"
        const val BEN = "00000000-0000-4000-8000-00000000000b"
    }

    private fun cases(both: JsonObject, yes: String, no: String, rule: (JsonElement) -> Boolean): List<DynamicTest> =
        table(
            *listOf(yes to true, no to false)
                .flatMap { (group, result) ->
                    both[group].asJsonObject.entrySet().map { Case("$group: ${it.key}", it.value, result) }
                }.toTypedArray(),
            rule = rule,
        )
}
