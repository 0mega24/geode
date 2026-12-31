package dev.omega24.geode.loader;

import com.mojang.brigadier.arguments.StringArgumentType;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.ModOrigin;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Starts the rest of Geode, and swaps it while the game runs. */
public final class HotReloader implements ClientModInitializer {
    // The log of a normal game has no logger names, so each line says who speaks: `scripts/live`
    // looks for it.
    private static final Logger LOG = LoggerFactory.getLogger("Geode");
    private static final String MAIN = "dev.omega24.geode.Geode";
    public static volatile MixinCalls mixinCalls = MixinCalls.NONE;

    /** Only types of Java and the game: it outlives the code that wrote it. */
    private static final Map<String, Object> KEPT_ACROSS_RELOAD = new HashMap<>();

    /** Swapped away; a test looks whether they are really gone. */
    public static final List<WeakReference<ClassLoader>> old = new ArrayList<>();

    public static int swaps;
    public static double lastMs;

    private static final FabricLoader FABRIC = FabricLoader.getInstance();
    private static final boolean HAS_REI = FABRIC.isModLoaded("roughlyenoughitems");

    /** New code goes here while the game runs: {@code make live} for the one who builds Geode. */
    public static final Path FILE =
            Path.of(
                    System.getProperty(
                            "geode.code",
                            FABRIC.getGameDir().resolve("geode/live/geode-code.jar").toString()));

    /** The code that runs now, to go back to; null when it came from loose classes. */
    public static byte[] running;

    private static long seen;
    private static long loaded;
    private static int ticks;

    @Override
    public void onInitializeClient() {
        HudElementRegistry.addLast(id("hud"), (graphics, delta) -> mixinCalls.hudLast(graphics));
        HudElementRegistry.addFirst(id("dim"), (graphics, delta) -> mixinCalls.hudFirst(graphics));
        for (var field : VanillaHudElements.class.getFields()) {
            if (field.getType() != Identifier.class) continue;
            try {
                Identifier id = (Identifier) field.get(null);
                HudElementRegistry.replaceElement(
                        id,
                        vanilla ->
                                (graphics, delta) -> {
                                    if (!mixinCalls.covers(id))
                                        mixinCalls.vanilla(
                                                id,
                                                graphics,
                                                () -> vanilla.extractRenderState(graphics, delta));
                                });
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) ->
                dispatcher.register(
                        ClientCommands.literal("geode")
                                .executes(context -> {
                                    mixinCalls.open();
                                    return 1;
                                })
                                .then(
                                        ClientCommands.argument(
                                                        "thing", StringArgumentType.greedyString())
                                                .suggests((context, builder) -> {
                                                    var last =
                                                            builder.createOffset(
                                                                    builder.getStart()
                                                                            + builder.getRemaining()
                                                                                    .lastIndexOf(
                                                                                            ' ')
                                                                            + 1);
                                                    mixinCalls
                                                            .complete(builder.getRemaining())
                                                            .forEach(last::suggest);
                                                    return last.buildFuture();
                                                })
                                                .executes(context -> {
                                                    var answer =
                                                            mixinCalls.command(
                                                                    StringArgumentType.getString(
                                                                                    context,
                                                                                    "thing")
                                                                            .trim());
                                                    if (answer.isError())
                                                        context.getSource()
                                                                .sendError(answer.text());
                                                    else
                                                        context.getSource()
                                                                .sendFeedback(answer.text());
                                                    return answer.isError() ? 0 : 1;
                                                }))));
        ResourceLoader.get(PackType.CLIENT_RESOURCES)
                .registerReloadListener(
                        id("own_art"),
                        (ResourceManagerReloadListener) manager -> mixinCalls.resources(manager));
        ClientTickEvents.END_CLIENT_TICK.register(HotReloader::look);
        // Recordings, rates and the log of the day write their end when they stop.
        ClientLifecycleEvents.CLIENT_STOPPING.register(game -> leave(mixinCalls));
        loaded = seen = stamp(FILE);
        // A newer jar of the mod wins over what was tried before it came.
        Path own = ownJar();
        if (own != null) running = read(own);
        if (own != null && loaded > stamp(own)) swap();
        if (mixinCalls == MixinCalls.NONE) swap(null);
    }

    private static Path ownJar() {
        var origin = FABRIC.getModContainer("geode").orElseThrow().getOrigin();
        if (origin.getKind() != ModOrigin.Kind.PATH) return null;
        return origin.getPaths().stream().filter(Files::isRegularFile).findFirst().orElse(null);
    }

    private static byte[] read(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            LOG.error("Geode loader: {} cannot be read", file, e);
            return null;
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("geode", path);
    }

    /**
     * Twice a second; a file that is still being written changes again, so it waits for one still
     * look.
     */
    private static void look(Minecraft game) {
        if (++ticks % 10 != 0) return;
        long now = stamp(FILE);
        if (now == seen && now != loaded && now != 0) {
            // A second reload of REI inside the first one loses half of its items.
            if (HAS_REI && ReiBusy.isReloading()) return;
            loaded = now;
            swap();
        }
        seen = now;
    }

    private static long stamp(Path file) {
        try {
            return Files.getLastModifiedTime(file).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }

    /**
     * On the main thread, between two pictures. Code that does not start leaves the old one
     * running.
     */
    public static boolean swap() {
        byte[] jar = read(FILE);
        return jar != null && swap(jar);
    }

    private static MixinCalls make(byte[] jar) throws Exception {
        ClassLoader loader =
                jar == null ? HotReloader.class.getClassLoader() : new HotReloadClassLoader(jar);
        return Class.forName(MAIN, true, loader)
                .asSubclass(MixinCalls.class)
                .getDeclaredConstructor()
                .newInstance();
    }

    /** Null is the code that the game itself loaded. */
    public static boolean swap(byte[] jar) {
        long from = System.nanoTime();
        MixinCalls before = mixinCalls;
        MixinCalls next;
        try {
            // All that can be wrong with the jar shows here, while the old code still runs.
            next = make(jar);
        } catch (Exception | LinkageError e) {
            LOG.error("Geode loader: The new code did not load; the old one stays", e);
            return false;
        }
        leave(before);
        try {
            mixinCalls = next;
            next.start(KEPT_ACROSS_RELOAD);
        } catch (Exception | LinkageError e) {
            LOG.error("Geode loader: The new code did not start; back to the old one", e);
            leave(next);
            if (before == MixinCalls.NONE) return false;
            try {
                MixinCalls again = make(running);
                mixinCalls = again;
                again.start(KEPT_ACROSS_RELOAD);
            } catch (Exception | LinkageError worse) {
                LOG.error("Geode loader: The old code did not start either; Geode is off", worse);
                leave(mixinCalls);
            }
            return false;
        }
        if (jar != null) running = jar;
        if (before != MixinCalls.NONE) swaps++;
        if (before.getClass().getClassLoader() instanceof HotReloadClassLoader gone)
            old.add(new WeakReference<>(gone));
        lastMs = (System.nanoTime() - from) / 1e6;
        LOG.info("Geode loader: Swap {}: {} ms", swaps, lastMs);
        return true;
    }

    /**
     * Starts the running code as in a new game. {@code between} runs while none of it is there. The
     * first start is a cold one; REI takes its plugin only from code that was swapped in.
     */
    public static boolean fresh(Runnable between) {
        leave(mixinCalls);
        KEPT_ACROSS_RELOAD.clear();
        between.run();
        boolean isCold = swap(running);
        return isCold && swap(running);
    }

    private static void leave(MixinCalls mixinCalls) {
        try {
            mixinCalls.stop(KEPT_ACROSS_RELOAD);
        } catch (Exception | LinkageError e) {
            LOG.error("Geode loader: Old code did not clean up", e);
        }
        SwappableListener.clear();
        LiveHooks.clear();
        HotReloader.mixinCalls = MixinCalls.NONE;
    }
}
