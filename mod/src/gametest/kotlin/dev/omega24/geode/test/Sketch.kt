package dev.omega24.geode.test

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.client.entity.ClientMannequin
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack

/**
 * Draws a menu that does not exist yet from a list of parts, with the real font, theme and items, for options to
 * choose from. `sketch <file>` in the studio takes a picture of each page in the file.
 */
class Sketch(private val ops: JsonArray, private val isDim: Boolean, private val find: (JsonObject) -> ItemStack) :
    Screen(Component.empty()) {
    private val dolls = HashMap<JsonElement, Doll>()
    private val stacks = HashMap<JsonElement, ItemStack>()

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        if (isDim) extractTransparentBackground(graphics)
        val canvas = Canvas(graphics, font, minecraft.window.guiScale, delta)
        for (op in ops) canvas.draw(op.asJsonArray)
    }

    private fun JsonArray.int(i: Int) = get(i).asInt

    private fun JsonArray.color(i: Int, usual: Int): Int {
        val text = if (i < size() && !get(i).isJsonNull) get(i).asString else return usual
        if (text.startsWith("#")) return text.drop(1).toLong(16).toInt()
        val (name, alpha) = (text.split('/') + "").take(2)
        val color = COLORS.getValue(name)()
        return if (alpha.isEmpty()) color else ARGB.color(alpha.toInt(), color)
    }

    private fun Canvas.draw(op: JsonArray) {
        val (x, y) = op.get(1).asFloat to op.get(2).asFloat
        when (op.get(0).asString) {
            "tile" -> {
                at(x, y) {
                    val edge = op.color(6, Theme.cardEdge)
                    tile(op.int(3), op.int(4), op.color(5, Theme.panel), edge, op.color(8, edge), op.int(7))
                }
            }

            "fill" -> {
                fill(op.int(1), op.int(2), op.int(3), op.int(4), op.color(5, Theme.slot))
            }

            "spot" -> {
                spot(op.int(1), op.int(2), op.int(3), op.int(4), op.color(5, Theme.slot))
            }

            "layer" -> {
                graphics.nextStratum()
            }

            "text" -> {
                val text = Theme.paint(op.get(3).asString)
                val scale = op.get(4).asFloat
                val back = when (op.get(5).asString) {
                    "r" -> font.width(text) * scale
                    "c" -> font.width(text) * scale / 2
                    else -> 0f
                }
                at(x - back, y, scale) { text(text, 0, 0, op.color(6, Theme.text)) }
            }

            "item" -> {
                val stack = stack(op.get(4))
                at(x, y, op.get(3).asFloat) {
                    graphics.item(stack, 0, 0)
                    if (stack.count > 1) graphics.itemDecorations(font, stack, 0, 0)
                }
            }

            "rarity" -> {
                Rarity.of(stack(op.get(5)))?.let {
                    spot(op.int(1), op.int(2), op.int(3), op.int(4), ARGB.color(64, it.color))
                }
            }

            "meter" -> {
                meter(op.int(1), op.int(2), op.int(3), op.get(4).asFloat, op.color(5, Theme.aqua))
            }

            "doll" -> {
                dolls
                    .getOrPut(op) { Doll(op.get(5).asJsonArray.map(::stack)) }
                    .draw(graphics, op.int(1), op.int(2), op.int(3), op.int(4))
            }
        }
    }

    private fun stack(json: JsonElement) = stacks.getOrPut(json) {
        if (json.isJsonNull) return@getOrPut ItemStack.EMPTY
        val item = json.asJsonObject
        item.get("i")?.let {
            val stack = ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(it.asString)))
            return@getOrPut stack.copyWithCount(item.get("n")?.asInt ?: 1)
        }
        item.get("id")?.let { return@getOrPut SkyItems.stack(it.asString) }
        find(item)
    }

    override fun isPauseScreen() = false

    private class Doll(private val armor: List<ItemStack>) :
        ClientMannequin(Minecraft.getInstance().level!!, Minecraft.getInstance().playerSkinRenderCache()) {
        init {
            id = nextId--
        }

        override fun getItemBySlot(slot: EquipmentSlot) = when (slot) {
            EquipmentSlot.HEAD -> armor.getOrNull(0)
            EquipmentSlot.CHEST -> armor.getOrNull(1)
            EquipmentSlot.LEGS -> armor.getOrNull(2)
            EquipmentSlot.FEET -> armor.getOrNull(3)
            else -> null
        } ?: ItemStack.EMPTY

        override fun getSkin() = Minecraft.getInstance().player!!.skin

        override fun shouldShowName() = false

        override fun belowNameDisplay(): Component? = null

        fun draw(graphics: GuiGraphicsExtractor, x: Int, y: Int, width: Int, height: Int) {
            val size = minOf(width * 30 / 46, height * 30 / 68)
            val (toX, toY) = x + width * 0.8f to y + height * 0.3f
            InventoryScreen.extractEntityInInventoryFollowsMouse(
                graphics,
                x,
                y,
                x + width,
                y + height,
                size,
                0.0625f,
                toX,
                toY,
                this,
            )
        }
    }

    private companion object {
        var nextId = -50_000
        val COLORS = mapOf(
            "card" to { Theme.card },
            "panel" to { Theme.panel },
            "edge" to { Theme.cardEdge },
            "slot" to { Theme.slot },
            "selected" to { Theme.selected },
            "accent" to { Theme.accent },
            "top" to { Theme.selectedTop },
            "bottom" to { Theme.selectedBottom },
            "meter" to { Theme.meter },
            "strip" to { Theme.strip },
            "text" to { Theme.text },
            "quiet" to { Theme.quiet },
            "dark" to { Theme.dark },
            "title" to { Theme.title },
            "coins" to { Theme.coins },
            "green" to { Theme.green },
            "aqua" to { Theme.aqua },
            "red" to { Theme.red },
            "pink" to { Theme.pink },
            "blue" to { Theme.blue },
            "purple" to { Theme.purple },
            "health" to { Theme.health },
            "mana" to { Theme.mana },
            "defense" to { Theme.defense },
            "xp" to { Theme.experience },
        )
    }
}
