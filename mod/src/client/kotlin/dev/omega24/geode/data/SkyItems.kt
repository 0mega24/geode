package dev.omega24.geode.data

import com.google.common.collect.ImmutableMultimap
import com.google.gson.JsonParser
import com.mojang.authlib.GameProfile
import com.mojang.authlib.properties.Property
import com.mojang.authlib.properties.PropertyMap
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.log
import dev.omega24.geode.core.plain
import dev.omega24.geode.game.GameEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.util.datafix.fixes.ItemStackTheFlatteningFix
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.item.component.DyedItemColor
import net.minecraft.world.item.component.ItemLore
import net.minecraft.world.item.component.ResolvableProfile
import net.minecraft.world.item.component.TooltipDisplay
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

/** The SkyBlock items as stacks that the game can draw, and the way back from a stack to its SkyBlock id. */
object SkyItems {
    /** The items or how they look have changed. */
    val changed = Signal<Unit>()

    /** Null until it is loaded, and while no module wants it. */
    @Volatile
    var catalog: Catalog? = null
        private set

    /** Opens the recipes of an item; null without a recipe viewer. */
    var showRecipe: ((ItemStack) -> Unit)? = null

    /** The settings of the item list, over the screen to go back to; null without a recipe viewer. */
    var listSettings: ((Screen?) -> Screen)? = null

    /** What the mouse points at in the item list; null without a recipe viewer. */
    var listed: (() -> ItemStack?)? = null

    private val stacks = ConcurrentHashMap<String, ItemStack>()
    private var round = 0
    private var hadPack = false

    /** Loads the saved data and then looks for newer data, both beside the game. */
    fun open(scope: Scope) {
        val mine = ++round
        CompletableFuture
            .runAsync {
                val repo = NeuRepo(dataDir)
                Perf.work("Reading the items", repo::read)?.let { publish(it, mine) }
                repo.update()?.let { publish(it, mine) }
            }.exceptionally {
                log.error("The item data did not load", it)
                null
            }
        // Hypixel's own pack brings the looks of its items, and it may come after us.
        scope.run {
            var ticks = 0
            GameEvents.tick.listen {
                if (++ticks % 20 == 0 && catalog != null && hasModel(PROBE) != hadPack) renew()
            }
        }
        scope.onStop {
            round++
            catalog = null
            renew()
        }
    }

    private fun publish(new: Catalog, mine: Int) =
        Minecraft.getInstance().execute {
            if (mine != round) return@execute
            catalog = new
            renew()
        }

    private fun renew() {
        hadPack = hasModel(PROBE)
        stacks.clear()
        changed.send(Unit)
    }

    /** Without colours and without the sign in front of a gem, which only Hypixel's own font has. */
    fun name(id: String) = catalog
        ?.items
        ?.get(id)
        ?.name
        ?.plain
        ?.replace(SIGN, "") ?: id

    /** Give each user its own copy. */
    fun stack(id: String): ItemStack = stacks.computeIfAbsent(id) { make(it) }

    fun stack(amount: Amount): ItemStack {
        if (amount.id == Catalog.COINS) return coins(amount.count)
        val stack = stack(amount.id).copyWithCount(amount.count.coerceIn(1, MOST).toInt())
        if (amount.note.isNotEmpty()) {
            val lore = stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()
            stack.set(DataComponents.LORE, ItemLore(amount.note.lines().map(::line) + lore))
        }
        return stack
    }

    /** The item with this name, or paper with the name when the data does not know it. */
    fun named(name: String, count: Int): ItemStack {
        val id = catalog?.idOf(name)
        val stack = if (id == null) named(ItemStack(Items.PAPER), "", name) else stack(id)
        return stack.copyWithCount(count.coerceIn(1, MOST.toInt()))
    }

    private fun coins(count: Long) =
        ItemStack(Items.GOLD_NUGGET).apply { set(DataComponents.CUSTOM_NAME, line("§6${grouped(count)} Coins")) }

    /** The id as the data writes it; empty for something that is not from SkyBlock. */
    fun id(stack: ItemStack): String {
        val data = stack.get(DataComponents.CUSTOM_DATA)?.copyTag() ?: return ""
        val id = data.getStringOr("id", "")

        fun first(key: String, end: String = ""): String {
            val inside = data.getCompoundOrEmpty(key)
            val name = inside.keySet().firstOrNull() ?: return id
            return "${name.uppercase()}$end;${inside.getIntOr(name, 0)}"
        }
        return when (id) {
            "PET" -> pet(data.getStringOr("petInfo", "")) ?: id
            "ENCHANTED_BOOK" -> first("enchantments")
            "RUNE", "UNIQUE_RUNE" -> first("runes", "_RUNE")
            "POTION" -> potion(data) ?: id
            "ATTRIBUTE_SHARD" -> catalog?.shard(stack.hoverName.string) ?: id
            else -> id.replace(':', '-')
        }
    }

    private fun potion(data: CompoundTag): String? {
        val name = data.getStringOr("potion", "").ifEmpty { return null }
        return "POTION_${name.uppercase()};${data.getIntOr("potion_level", 0)}"
    }

    private fun pet(info: String): String? =
        try {
            val json = JsonParser.parseString(info).asJsonObject
            "${json["type"].asString};${TIERS.indexOf(json["tier"].asString)}"
        } catch (_: RuntimeException) {
            null
        }

    private fun make(id: String): ItemStack {
        val item = catalog?.items?.get(id) ?: return named(ItemStack(Items.PAPER), id, id)
        // The data has item names from before Minecraft 1.13.
        val name = ItemStackTheFlatteningFix.updateItem(item.vanilla, item.damage) ?: item.vanilla
        val base = Identifier.tryParse(name)?.let { BuiltInRegistries.ITEM.getOptional(it).orElse(null) }
        val stack = named(ItemStack(base ?: Items.PAPER), id, item.name)
        stack.set(DataComponents.LORE, ItemLore(item.lore.map(::line)))
        MODEL.find(item.nbt)?.let { found ->
            Identifier.tryParse(found.groupValues[1])?.takeIf(::hasModel)?.let {
                stack.set(DataComponents.ITEM_MODEL, it)
            }
        }
        COLOR.find(item.nbt)?.let { stack.set(DataComponents.DYED_COLOR, DyedItemColor(it.groupValues[1].toInt())) }
        // Hypixel hides what the game itself says of leather, a potion or a sword.
        stack.set(
            DataComponents.TOOLTIP_DISPLAY,
            GAMES.fold(TooltipDisplay.DEFAULT) { all, part -> all.withHidden(part, true) },
        )
        if ("ench:[" in item.nbt) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true)
        TEXTURE.find(item.nbt)?.let {
            stack.set(DataComponents.PROFILE, skin(id, it.groupValues[1]))
        }
        return stack
    }

    private fun skin(name: String, value: String): ResolvableProfile {
        val skin = PropertyMap(ImmutableMultimap.of("textures", Property("textures", value)))
        return ResolvableProfile.createResolved(GameProfile(UUID.nameUUIDFromBytes(name.toByteArray()), "", skin))
    }

    /** A head with the picture that Mojang keeps under [texture]. */
    fun head(texture: String): ItemStack {
        val json = """{"textures":{"SKIN":{"url":"http://textures.minecraft.net/texture/$texture"}}}"""
        return ItemStack(Items.PLAYER_HEAD).apply {
            set(DataComponents.PROFILE, skin(texture, Base64.getEncoder().encodeToString(json.toByteArray())))
        }
    }

    /** The head of somebody who is here. */
    fun head(of: GameProfile) = ItemStack(Items.PLAYER_HEAD).apply {
        set(DataComponents.PROFILE, ResolvableProfile.createResolved(of))
    }

    private fun named(stack: ItemStack, id: String, name: String) =
        stack.apply {
            set(DataComponents.CUSTOM_NAME, line(name))
            set(DataComponents.CUSTOM_DATA, CustomData.of(CompoundTag().apply { putString("id", id) }))
        }

    private fun line(text: String): Component = Component.literal(text).withStyle { it.withItalic(false) }

    private fun hasModel(id: Identifier): Boolean {
        // The saved data can be there before the game has any model; asking then is a crash.
        if (!Minecraft.getInstance().isGameLoadFinished) return false
        val models = Minecraft.getInstance().modelManager
        return models.getItemModel(id) !== models.getItemModel(NO_MODEL)
    }

    private const val MOST = 9999L
    private val GAMES =
        listOf(DataComponents.ATTRIBUTE_MODIFIERS, DataComponents.DYED_COLOR, DataComponents.POTION_CONTENTS)
    private val TIERS = listOf("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC")
    private val SIGN = Regex("""^[^\p{L}\d\[]+""")
    private val MODEL = Regex("""ItemModel:"([^"]+)"""")
    private val COLOR = Regex("""[{,]color:(\d+)""")
    private val TEXTURE = Regex("""Value:"([A-Za-z0-9+/=]+)"""")
    private val PROBE = Identifier.fromNamespaceAndPath("hypixel_skyblock", "item/uncategorized/aspect_of_the_end")
    private val NO_MODEL = Identifier.fromNamespaceAndPath("geode", "none")
}
