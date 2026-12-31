package dev.omega24.geode.rei

import dev.architectury.event.EventResult
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.log
import dev.omega24.geode.data.Recipe
import dev.omega24.geode.data.SkyItem
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Menus
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.loader.SwappableListener
import me.shedaniel.math.Rectangle
import me.shedaniel.math.impl.PointHelper
import me.shedaniel.rei.api.client.REIRuntime
import me.shedaniel.rei.api.client.config.ConfigManager
import me.shedaniel.rei.api.client.config.ConfigObject
import me.shedaniel.rei.api.client.gui.screen.DisplayScreen
import me.shedaniel.rei.api.client.plugins.REIClientPlugin
import me.shedaniel.rei.api.client.registry.category.CategoryRegistry
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry
import me.shedaniel.rei.api.client.registry.display.DynamicDisplayGenerator
import me.shedaniel.rei.api.client.registry.entry.CollapsibleEntryRegistry
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry
import me.shedaniel.rei.api.client.registry.screen.ExclusionZones
import me.shedaniel.rei.api.client.registry.screen.OverlayDecider
import me.shedaniel.rei.api.client.registry.screen.ScreenRegistry
import me.shedaniel.rei.api.client.view.ViewSearchBuilder
import me.shedaniel.rei.api.common.entry.EntryStack
import me.shedaniel.rei.api.common.plugins.PluginManager
import me.shedaniel.rei.api.common.util.EntryStacks
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.ItemStack
import java.util.Optional

/**
 * Puts the SkyBlock items and recipes in REI. REI itself finds this class, so the game also runs without REI.
 * While there is no item data, REI stays as it is.
 */
class ReiPlugin(scope: Scope) : REIClientPlugin {
    private val catalog get() = SkyItems.catalog
    private val categories = Recipe.RecipeKind.entries.map(::RecipeCategory)

    init {
        SkyItems.showRecipe = { ViewSearchBuilder.builder().addRecipesFor(EntryStacks.of(it)).open() }
        SkyItems.listSettings = { ConfigManager.getInstance().getConfigScreen(it) }
        SkyItems.listed = {
            val screen = Minecraft.getInstance().gui.screen()
            // While you type in REI's search box the keys are letters.
            if (screen == null || REIRuntime.getInstance().searchTextField?.isFocused == true) {
                null
            } else {
                ScreenRegistry.getInstance().getFocusedStack(screen, PointHelper.ofMouse())?.value as? ItemStack
            }
        }
        Hud.hasList = {
            val screen = Minecraft.getInstance().gui.screen()
            screen != null && hasList(screen) && REIRuntime.getInstance().isOverlayVisible
        }
        SwappableListener.of(ScreenEvents.AFTER_INIT).register { _, screen, _, _ ->
            if (screen is AbstractContainerScreen<*>) {
                ScreenKeyboardEvents.allowKeyPress(screen).register { _, event -> !looksUp(screen, event) }
            }
            if (screen !is DisplayScreen) return@register
            ScreenKeyboardEvents.allowKeyPress(screen).register { _, event -> !Menus.press(event, null) }
        }
        SkyItems.changed.listen(scope) {
            // Before you join a world there is nothing to fill.
            if (Minecraft.getInstance().level != null) Rei.reload()
        }
        // REI starts when the server sends its recipes, and Hypixel sends none.
        GameEvents.world.listen(scope) {
            val isEmpty = EntryRegistry.getInstance().size() == 0
            if (it != null && isEmpty && !PluginManager.areAnyReloading()) Rei.reload()
        }
    }

    /** Its keys for recipes and uses, in the menus where the list of REI does not stand and REI hears no key. */
    private fun looksUp(screen: AbstractContainerScreen<*>, event: KeyEvent): Boolean {
        if (hasList(screen) || catalog == null || (screen.focused as? EditBox)?.isFocused == true) return false
        val stack = Menus.pointed?.item?.takeIf { !it.isEmpty } ?: return false
        val keys = ConfigObject.getInstance()
        val search = ViewSearchBuilder.builder()
        when {
            keys.recipeKeybind.matchesKey(event.key(), event.keycode()) -> search.addRecipesFor(EntryStacks.of(stack))
            keys.usageKeybind.matchesKey(event.key(), event.keycode()) -> search.addUsagesFor(EntryStacks.of(stack))
            else -> return false
        }
        return search.open()
    }

    private fun hasList(screen: Screen) =
        screen !is CoversHud && screen is AbstractContainerScreen<*> && Menus.hasList(screen)

    // After REI's own plugin, whose vanilla items we take out.
    override fun getPriority() = 100.0

    override fun registerEntries(registry: EntryRegistry) {
        val catalog = catalog ?: return
        registry.removeEntryIf { true }
        val order =
            compareBy<SkyItem> { it.isBeing }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name.replace(CODES, "") }
        registry.addEntries(
            catalog.items.values
                .sortedWith(order)
                .map { entry(it.id) },
        )
    }

    override fun registerCollapsibleEntries(registry: CollapsibleEntryRegistry) {
        val catalog = catalog ?: return
        for ((parent, children) in catalog.groups) {
            val all = (listOf(parent) + children).filter { it in catalog.items }
            if (all.size < 2) continue
            val path = parent.lowercase().replace(NOT_IN_PATH, "_")
            registry.group(
                Identifier.fromNamespaceAndPath("geode", "group/$path"),
                Component.literal(catalog.items.getValue(all[0]).name),
                all.map(::entry),
            )
        }
    }

    override fun registerCategories(registry: CategoryRegistry) {
        if (catalog == null) return
        for (category in categories) {
            registry.add(category)
            // You cannot craft from here, and REI would show a "!" for that. It has no way to leave it out.
            registry.setPlusButtonArea(category.categoryIdentifier) { Rectangle(-99, -99, 10, 10) }
        }
        // Vanilla recipes are wrong on SkyBlock.
        registry.registerVisibilityPredicate {
            if (it is RecipeCategory) EventResult.pass() else EventResult.interruptFalse()
        }
    }

    override fun registerDisplays(registry: DisplayRegistry) {
        if (catalog == null) return
        for (category in categories) {
            registry
                .registerDisplayGenerator(category.categoryIdentifier, Finder(category.kind))
        }
    }

    /** The strip at the bottom stays while a menu is open. */
    override fun registerExclusionZones(zones: ExclusionZones) =
        zones.register(AbstractContainerScreen::class.java) { screen ->
            val height = Hud.STRIP_HEIGHT
            if (Hud.hasStrip) listOf(Rectangle(0, screen.height - height, screen.width, height)) else emptyList()
        }

    /** Our own screens over the whole window have no room for the list, and most menus have no use for it. */
    override fun registerScreens(registry: ScreenRegistry) = registry.registerDecider(object : OverlayDecider {
        override fun <R : Screen> isHandingScreen(screen: Class<R>) =
            CoversHud::class.java.isAssignableFrom(screen) ||
                AbstractContainerScreen::class.java.isAssignableFrom(screen)

        override fun <R : Screen> shouldScreenBeOverlaid(screen: R): InteractionResult =
            if (hasList(screen)) {
                InteractionResult.PASS
            } else {
                InteractionResult.FAIL
            }

        override fun getPriority() = 100.0
    })

    /** Looks recipes up when you ask, so opening the game does not build thousands of them. */
    private class Finder(private val kind: Recipe.RecipeKind) : DynamicDisplayGenerator<RecipeDisplay> {
        override fun getRecipeFor(entry: EntryStack<*>) = find(entry) { SkyItems.catalog?.recipesFor(it) }

        override fun getUsageFor(entry: EntryStack<*>) = find(entry) { SkyItems.catalog?.usesOf(it) }

        private fun find(entry: EntryStack<*>, look: (String) -> List<Recipe>?): Optional<List<RecipeDisplay>> {
            val stack = entry.value as? ItemStack ?: return Optional.empty()
            val found = look(SkyItems.id(stack))?.filter { it.kind == kind }.orEmpty()
            return if (found.isEmpty()) Optional.empty() else Optional.of(found.map(::RecipeDisplay))
        }
    }

    private companion object {
        val CODES = Regex("§.")
        val NOT_IN_PATH = Regex("[^a-z0-9/._-]")

        fun entry(id: String): EntryStack<ItemStack> = EntryStacks.of(SkyItems.stack(id))
    }
}
