package dev.omega24.geode.test

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mojang.serialization.JsonOps
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.core.HolderLookup
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket
import net.minecraft.network.protocol.game.ClientboundTabListPacket
import net.minecraft.world.item.ItemStack

/** Sends the lines of a recording again from the local world, in the same order at the same distance. */
class Replay(
    private val context: ClientGameTestContext,
    world: TestSingleplayerContext,
    private val fake: FakeSkyBlock,
    lines: List<String>,
) {
    // The game that recorded it may have ended in the middle of a line.
    private val events =
        lines.mapNotNull { runCatching { JsonParser.parseString(it).asJsonObject }.getOrNull() }.filter { it.has("t") }
    private val registries: HolderLookup.Provider =
        world.server.computeOnServer<HolderLookup.Provider, RuntimeException> { it.registryAccess() }
    private var header = Component.empty() as Component
    private var menuCloses = Int.MAX_VALUE
    private var ticks = 0

    val seconds get() = events.last().time / 1000

    /** Plays the seconds [from] to [to], [speed] times as fast. [each] runs after every tick with the second. */
    fun play(from: Int = 0, to: Int = seconds, speed: Int = 1, each: (Int) -> Unit = {}) {
        fake.wait = 0
        // What stood on the screen when that part began.
        for (kind in STATES) events.lastOrNull { it.kind == kind && it.time < from * 1000 }?.let(::send)
        val ahead = ArrayDeque(events.filter { it.time in from * 1000..to * 1000 })
        for (now in from * 1000..to * 1000 step TICK * speed) {
            while (ahead.isNotEmpty() && ahead.first().time <= now) send(ahead.removeFirst())
            if (ticks++ == menuCloses) fake.closeMenu()
            context.waitTick()
            each(now / 1000)
        }
        fake.wait = 3
        context.waitTicks(3)
    }

    /** Sends the last [kind] with [text] in it again; a menu needs exactly this title. False when there is none. */
    fun show(kind: String, text: String = "", back: Int = 0): Boolean {
        val event = events
            .filter {
                it.kind == kind && if (kind == "menu") it.get("title").asString == text else text in it.toString()
            }.let { it.getOrNull(it.lastIndex - back) }
        event?.let(::send)
        return event != null
    }

    /** `{"m": title, "s": slot, "b": 1}` is a slot of the menu one before the last with this title. */
    fun item(at: JsonObject): ItemStack {
        val title = at.get("m")?.asString
        val all =
            events.filter { if (title == null) it.kind == "inventory" else it.kind == "menu" && it.title == title }
        val event = all.getOrNull(all.lastIndex - (at.get("b")?.asInt ?: 0)) ?: return ItemStack.EMPTY
        return shown.getOrPut(event) { items(event) }.getOrElse(at.get("s").asInt) { ItemStack.EMPTY }
    }

    private val shown = HashMap<JsonObject, List<ItemStack>>()
    private val JsonObject.title get() = get("title").asString

    private fun send(event: JsonObject) {
        when (event.kind) {
            "sidebar" -> {
                fake.sidebar(texts(event).drop(1))
            }

            "tab" -> {
                fake.tab(texts(event))
            }

            "chat" -> {
                fake.chat(text(event))
            }

            "actionbar" -> {
                fake.actionBar(text(event))
            }

            "boss" -> {
                fake.boss(text(event))
            }

            "title" -> {
                fake.send(ClientboundSetTitleTextPacket(text(event)))
            }

            "subtitle" -> {
                fake.send(ClientboundSetSubtitleTextPacket(text(event)))
            }

            "header" -> {
                header = text(event)
            }

            "footer" -> {
                fake.send(ClientboundTabListPacket(header, text(event)))
            }

            "inventory" -> {
                items(event).forEachIndexed(fake::give)
            }

            "menu" -> {
                val items = items(event).take(54)
                fake
                    .menu(
                        event.get("title").asString,
                        items.withIndex().associate { it.index to it.value },
                        items.size / 9,
                    )
                menuCloses = ticks + MENU_TICKS
            }
        }
    }

    private fun text(event: JsonObject) = text(event.get("text"))

    private fun text(json: JsonElement): Component =
        ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow()

    private fun texts(event: JsonObject) = event.getAsJsonArray("lines").map(::text)

    /** Items of another game version may not fit; their slot stays empty. */
    private fun items(event: JsonObject): List<ItemStack> {
        val ops = registries.createSerializationContext(JsonOps.INSTANCE)
        return event.getAsJsonArray("items").map {
            // The pictures of Hypixel's own resource pack are only here with -Plooks.
            (it as? JsonObject)?.getAsJsonObject("components")?.run {
                val model = get("minecraft:item_model")?.asString ?: return@run
                if (System.getProperty("geode.looks") == null && !model.startsWith("minecraft:")) {
                    remove("minecraft:item_model")
                }
            }
            if (it.isJsonNull) {
                ItemStack.EMPTY
            } else {
                ItemStack.OPTIONAL_CODEC
                    .parse(ops, it)
                    .result()
                    .orElse(ItemStack.EMPTY)
            }
        }
    }

    private val JsonObject.kind get() = get("kind").asString
    private val JsonObject.time get() = get("t").asInt

    private companion object {
        const val TICK = 50
        const val MENU_TICKS = 10
        val STATES = listOf("sidebar", "tab", "boss", "inventory")
    }
}
