package dev.omega24.geode.core

import net.fabricmc.loader.api.FabricLoader
import org.slf4j.LoggerFactory
import java.nio.file.Path

val log = LoggerFactory.getLogger("Geode")!!

/** Settings and theme: small text files that belong in git. */
val configDir: Path by lazy { FabricLoader.getInstance().configDir.resolve("geode") }

/** Module jars and data that Geode collects while you play. */
val dataDir: Path by lazy { FabricLoader.getInstance().gameDir.resolve("geode") }
