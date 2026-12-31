package dev.omega24.geode.loader;

import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.client.registry.entry.CollapsibleEntryRegistry;
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry;
import me.shedaniel.rei.api.client.registry.screen.ExclusionZones;
import me.shedaniel.rei.api.client.registry.screen.OverlayDecider;
import me.shedaniel.rei.api.client.registry.screen.ScreenRegistry;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.InteractionResult;

/** REI makes its plugins once, so this one stays and asks the code that runs now. */
public final class ReiEntry implements REIClientPlugin {
    private static final REIClientPlugin NOTHING = new REIClientPlugin() {};

    /** Beside which screens the list of REI stands. */
    public interface ListPlace {
        boolean decides(Class<? extends Screen> screen);

        boolean hasList(Screen screen);
    }

    /**
     * REI keeps the one that it was given, so it may not come from code that goes: that would put
     * the list beside every menu.
     */
    private static final OverlayDecider DECIDER =
            new OverlayDecider() {
                @Override
                public <R extends Screen> boolean isHandingScreen(Class<R> screen) {
                    return now() instanceof ListPlace place && place.decides(screen);
                }

                @Override
                public <R extends Screen> InteractionResult shouldScreenBeOverlaid(R screen) {
                    return now() instanceof ListPlace place && !place.hasList(screen)
                            ? InteractionResult.FAIL
                            : InteractionResult.PASS;
                }

                @Override
                public double getPriority() {
                    return 100;
                }
            };

    private static REIClientPlugin now() {
        return HotReloader.mixinCalls.rei() instanceof REIClientPlugin plugin ? plugin : NOTHING;
    }

    @Override
    public double getPriority() {
        return 100;
    }

    @Override
    public void registerEntries(EntryRegistry registry) {
        now().registerEntries(registry);
    }

    @Override
    public void registerCollapsibleEntries(CollapsibleEntryRegistry registry) {
        now().registerCollapsibleEntries(registry);
    }

    @Override
    public void registerCategories(CategoryRegistry registry) {
        now().registerCategories(registry);
    }

    @Override
    public void registerDisplays(DisplayRegistry registry) {
        now().registerDisplays(registry);
    }

    @Override
    public void registerExclusionZones(ExclusionZones zones) {
        now().registerExclusionZones(zones);
    }

    @Override
    public void registerScreens(ScreenRegistry registry) {
        registry.registerDecider(DECIDER);
    }
}
