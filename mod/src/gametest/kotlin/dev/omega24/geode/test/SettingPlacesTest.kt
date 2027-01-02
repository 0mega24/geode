package dev.omega24.geode.test

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.RenamedValues
import dev.omega24.geode.core.SettingPlaces
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext

/** Each setting that some module makes has one place in the order, and a player finds it with words of their own. */
class SettingPlacesTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            context.window(1920, 1056, 3)
            FakeSkyBlock(context, world).sidebar(" §7⏣ §bJungle Temple", PURSE, BITS)
            context.command("light off")
            find(context, "gamma", "light.light")
            context.runOnClient<RuntimeException> { Modules.all().forEach { Modules.set(it.module.id, true) } }
            for ((words, key) in WORDS) find(context, words, key)
            context.on { places() }
            context.on { renamed() }
            context.on { choices() }
            context.on { searches() }
            context.setScreen { null }
        }
    }

    /** Folded rows stand in their Look row, and where a part stands is dragged: neither is a row of its own. */
    private fun places() {
        val failed = Modules.all().filter { it.error != null }.map { "${it.module.id}: ${it.error}" }
        check(failed.isEmpty()) { "these did not start: $failed" }
        val made = Modules.all().flatMap { info -> listOf(info.module.id) + info.settings.map { it.key } }.toSet()
        val placed = SettingPlaces.all.map { it.key }.toSet()
        val wrong = mapOf(
            "without a line in places.txt" to made - placed,
            "in places.txt, but no module makes it" to (placed - made).filterNot(RARE::matches).toSet(),
        ).filterValues { it.isNotEmpty() }
        check(wrong.isEmpty()) { wrong.map { (what, keys) -> "$what:\n${keys.joinToString("\n")}" }.joinToString("\n") }
    }

    /** What a renamed value is called now is one that its setting takes. */
    private fun renamed() {
        val kinds = Modules.all().flatMap { it.settings }.associate { it.key to it.kind }
        val lost = RenamedValues.ALL.names.filterKeys { !RARE.matches(it) }.flatMap { (key, names) ->
            // A key without a dot is that row of each look, such as `theme.values`.
            val rows = kinds.filterKeys { it == key || ('.' !in key && it.endsWith(key, ignoreCase = true)) }
            check(rows.isNotEmpty()) { "no setting has the key $key" }
            rows.flatMap { (row, kind) -> names.values.filter { kind.parse(it) == null }.map { "$row: $it" } }
        }
        check(lost.isEmpty()) { "these are no values: $lost" }
    }

    /** A choice has one or two words, or a reason in [LONG]. */
    private fun choices() {
        val kinds = Modules.all().flatMap { it.settings }.associate { it.key to (it.control as? Kind.Choice) }
        val words = kinds.mapValues { (_, kind) -> kind?.choices.orEmpty().map { kind!!.name(it) } }
        words.filterValues { it.isNotEmpty() }.forEach { (key, all) ->
            println("CHOICES $key = ${all.joinToString(" | ")}")
        }
        val long =
            words.flatMap { (key, all) -> all.filter { it.split(' ').size > 2 && it !in LONG }.map { "$key: $it" } }
        check(long.isEmpty()) { long.joinToString("\n", "These have more than two words:\n") }
    }

    /** What people typed who did not know our names, and what they looked for. */
    private fun searches() {
        val titles = Modules.all().flatMap { info -> info.settings.map { it.key to it.title } }.toMap()
        val typed = recorded("searches.txt").map { it.substringBefore(" = ") to it.substringAfter(" = ") }
        val lost = typed.filter { (key, words) -> key !in SettingPlaces.search(words, titles) }
        val found = 100.0 * (typed.size - lost.size) / typed.size
        println("Searches: %.1f %% of %d in the first 8".format(found, typed.size))
        check(found >= ENOUGH) { "only $found % are in the first 8, not:\n${lost.joinToString("\n")}" }
    }

    /** The row of [key], or the name of its module while that is off and has made no settings. */
    private fun find(context: ClientGameTestContext, words: String, key: String) {
        val row = context.on {
            val info = Modules.all().first { it.module.id == key.substringBefore('.') }
            SettingPlaces.title(info.settings.firstOrNull { it.key == key } ?: info.switch)
        }
        context.setScreen(::SettingsScreen)
        context.input.typeChars(words)
        context.settle()
        Fits.all(context).let { check(row in it) { "'$words' does not find '$row', only: $it" } }
    }

    private companion object {
        /** Only there for those who had it apart from the one for menus, or who have the bars apart. */
        val RARE = Regex("tooltips.petLevel|bars.(health|mana|defense|panel)(Number)?(Looks|Hidden|Least)")

        /** Choices that need a third word, and why. */
        val LONG = emptyMap<String, String>()

        /** In percent. */
        const val ENOUGH = 80

        /** What a player types, and what they look for. First the six tasks of the sketch. */
        val WORDS = listOf(
            "fuel" to "grid.fuel",
            "F5" to "light.front",
            "coopadd" to "protect.coop",
            "emissary" to "paths.emissary",
            "health bar thicker" to "bars.height",
            "streaming" to "privacy.others",
            "too much chat" to "chat.together",
            "gamma" to "light.light",
            "keys and commands" to "keys",
            "commands" to "wheel",
            "recorder" to "recorder",
        )
    }
}
