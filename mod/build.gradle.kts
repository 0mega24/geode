import net.fabricmc.loom.task.prod.ClientProductionRunTask
import java.awt.BasicStroke
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.Line2D
import java.awt.image.BufferedImage
import java.security.MessageDigest
import java.util.zip.ZipFile
import javax.imageio.ImageIO

plugins {
    id("net.fabricmc.fabric-loom") version "1.19.7"
    kotlin("jvm") version "2.5.0"
}

val minecraft = property("minecraft_version") as String
// Same limits as the Prism instance, so memory numbers mean something.
val gameLimits = listOf("-Xmx4G", "-XX:+UseZGC")

base.archivesName = "geode-$minecraft"

loom {
    splitEnvironmentSourceSets()
    mods.register("geode") { sourceSet(sourceSets["client"]) }
    runs.configureEach {
        vmArgs(gameLimits)
        // `make modules` in a second terminal then updates the running game.
        if (name == "clientGameTest") {
            // Tests bring their own item data. -Pneu=<zip> tries the full data instead.
            vmArgs("-Dgeode.offline=true")
            (findProperty("neu") as String?)?.let { vmArgs("-Dgeode.neu=$it") }
            // -Pjfr=<file> records what the game does, for `make profile`.
            (findProperty("jfr") as String?)?.let {
                vmArgs(
                    "-Dgeode.jfr=true",
                    // Geode needs little, so it takes many samples to see where.
                    "-XX:StartFlightRecording=filename=$it,settings=profile," +
                        "jdk.CPUTimeSample#enabled=true,jdk.CPUTimeSample#throttle=1ms,jdk.ExecutionSample#enabled=false",
                    "-XX:FlightRecorderOptions=stackdepth=128",
                )
            }
            // -Ponly=RecipesTest runs one test class.
            (findProperty("only") as String?)?.let { vmArgs("-Dgeode.only=$it") }
            // -Pwindow=2576x1440 is the size of the real window, which a film takes.
            (findProperty("window") as String?)?.split("x")?.let { (width, height) ->
                programArgs("--width", width, "--height", height)
            }
            // -Ponly=ReplayTest -Preplay=<recording> -Pfrom=60 -Pto=120 plays a part of a recording.
            for (name in listOf("replay", "from", "to", "film", "studio", "records", "looks")) {
                (findProperty(name) as String?)?.let { vmArgs("-Dgeode.$name=$it") }
            }
        }
        vmArgs("-Dgeode.kit=${layout.buildDirectory.file("kit/kit.jar").get().asFile}")
        vmArgs("-Dgeode.modules=${layout.buildDirectory.dir("modules").get().asFile}")
    }
}

fabricApi {
    configureTests {
        createSourceSet = true
        modId = "geode-test"
        enableGameTests = false
        eula = true
    }
}

repositories {
    exclusiveContent {
        forRepository { maven("https://api.modrinth.com/maven") }
        filter { includeGroup("maven.modrinth") }
    }
    exclusiveContent {
        forRepository { maven("https://maven.shedaniel.me") }
        filter { includeGroup("me.shedaniel.cloth") }
    }
}

dependencies {
    minecraft("com.mojang:minecraft:$minecraft")
    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")
    implementation("net.fabricmc:fabric-language-kotlin:${property("kotlin_loader_version")}")

    // The same files as in the pack. The mod also runs without them.
    for (mod in listOf("rei:26.3.825+fabric", "architectury-api:22.1.9+fabric", "cloth-config:26.3.172+fabric")) {
        "clientCompileOnly"("maven.modrinth:$mod")
        "clientRuntimeOnly"("maven.modrinth:$mod")
        "gametestCompileOnly"("maven.modrinth:$mod")
    }
    // Points and rectangles of REI; the cloth-config jar has it inside.
    "clientCompileOnly"("me.shedaniel.cloth:basic-math:0.6.1")

    // The released Fabric API leaves the test module out, so a full-pack run needs it by name.
    "productionRuntimeMods"(fabricApi.module("fabric-client-gametest-api-v1", property("fabric_api_version") as String))

    testImplementation(kotlin("test"))
    testImplementation(sourceSets["client"].output)
}

// The smooth font is drawn from the game's own letters at build time, so no Mojang texture is in this repo.
// Each letter pixel becomes a round pen stroke to its neighbours. A cell of 48 is sharp at GUI scale 2, 3 and 4.
val smoothFont by tasks.registering {
    val jars = sourceSets["client"].compileClasspath.filter { it.name.startsWith("minecraft-clientOnly") }
    val out = layout.buildDirectory.dir("smooth-font")
    inputs.files(jars)
    outputs.dir(out)
    doLast {
        val path = "assets/minecraft/textures/font/ascii.png"
        val old = ZipFile(jars.singleFile).use { zip -> ImageIO.read(zip.getInputStream(zip.getEntry(path))) }
        val size = 6
        val new = BufferedImage(old.width * size, old.height * size, BufferedImage.TYPE_INT_ARGB)
        val pen = new.createGraphics()
        pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        pen.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        pen.color = Color.WHITE
        pen.stroke = BasicStroke(size.toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        for (cellY in 0 until 16) {
            for (cellX in 0 until 16) {
                val left = cellX * 8
                val top = cellY * 8

                fun on(x: Int, y: Int) = x in 0..7 && y in 0..7 && old.getRGB(left + x, top + y) ushr 24 != 0

                fun middle(at: Int) = (at + 0.5) * size
                // A stroke must not run into the next letter's cell.
                pen.setClip(left * size, top * size, 8 * size, 8 * size)
                for (y in 0..7) {
                    for (x in 0..7) {
                        if (!on(x, y)) continue

                        fun line(toX: Int, toY: Int) =
                            pen
                                .draw(
                                    Line2D
                                        .Double(
                                            middle(left + x),
                                            middle(top + y),
                                            middle(left + toX),
                                            middle(top + toY),
                                        ),
                                )
                        line(x, y)
                        if (on(x + 1, y)) line(x + 1, y)
                        if (on(x, y + 1)) line(x, y + 1)
                        for (side in listOf(-1, 1)) {
                            if (on(x + side, y + 1) && !on(x + side, y) && !on(x, y + 1)) line(x + side, y + 1)
                        }
                    }
                }
            }
        }
        pen.dispose()
        val file = out.get().file("resourcepacks/smooth-font/$path").asFile
        file.parentFile.mkdirs()
        ImageIO.write(new, "png", file)
    }
}
sourceSets["client"].resources.srcDir(smoothFont)

// Texts and numbers of Hypixel stand beside the code, so that a running game can take new ones.
tasks.named<ProcessResources>("processClientResources") {
    from("../data/values") { into("geode-values") }
    from("../data/themes") { into("geode-themes") }
}

// Each folder in modules/ becomes its own jar. The game can load, swap and drop these while it runs;
// the release jar carries them inside.
val moduleJars = file("modules").listFiles()!!.filter { it.isDirectory }.sorted().map { folder ->
    val set = sourceSets.create("module-${folder.name}") {
        kotlin.setSrcDirs(listOf(folder.resolve("kotlin")))
        java.setSrcDirs(emptyList<File>())
        resources.setSrcDirs(listOf(folder.resolve("resources")))
        compileClasspath += sourceSets["client"].compileClasspath + sourceSets["client"].output
    }
    sourceSets.test {
        compileClasspath += set.output
        runtimeClasspath += set.output
    }
    tasks.register<Jar>("${folder.name}Jar") {
        archiveBaseName = folder.name
        archiveVersion = ""
        destinationDirectory = layout.buildDirectory.dir("modules")
        manifest.attributes("Geode-Module" to folder.name)
        from(set.output)
    }
}

val bundleModules by tasks.registering(Sync::class) {
    from(moduleJars)
    into(layout.buildDirectory.dir("bundled/geode-modules"))
    val names = moduleJars.map { "${it.name.removeSuffix("Jar")}.jar" }
    inputs.property("names", names)
    doLast { destinationDir.resolve("list").writeText(names.joinToString("\n")) }
}

configurations.testImplementation { extendsFrom(configurations["clientImplementation"]) }
sourceSets.test {
    compileClasspath += sourceSets["client"].compileClasspath
    runtimeClasspath += sourceSets["client"].runtimeClasspath
}

kotlin {
    jvmToolchain(25)
    compilerOptions.allWarningsAsErrors = providers.gradleProperty("warningsAsErrors").isPresent
}

tasks.withType<ProcessResources>().configureEach {
    // The commit stands behind the version, so the settings screen tells which build runs.
    val commit = providers
        .exec { commandLine("git", "describe", "--always", "--dirty", "--exclude=*") }
        .standardOutput.asText
        .get()
        .trim()
    // What a running game cannot take: two builds with the same number differ only in the kit.
    val fixed = fileTree("src/client") { include("java/**", "resources/**") } + files("gradle.properties")
    val engine = MessageDigest.getInstance("SHA-256").run {
        fixed.files.sorted().forEach { update(it.readBytes()) }
        digest().take(6).joinToString("") { "%02x".format(it) }
    }
    val values =
        mapOf(
            "engine" to engine,
            "version" to "$version+$commit",
            "minecraft" to minecraft,
            "loader" to project.property("loader_version"),
        )
    inputs.properties(values)
    filesMatching(listOf("fabric.mod.json", "geode-build")) { expand(values) }
}

tasks.test { useJUnitPlatform() }

tasks.jar {
    from("../LICENSE")
    from(bundleModules) { into("geode-modules") }
}

// Both read the module jars from the build folder, so old jars there would mean testing old code.
tasks.matching { it.name == "runClient" || it.name == "runClientGameTest" }.configureEach { dependsOn(moduleJars) }

// Tests show REI as it looks in the pack.
tasks.matching { it.name == "runClientGameTest" }.configureEach {
    val from = file("../pack/config/roughlyenoughitems")
    val to = layout.buildDirectory
        .dir("run/clientGameTest/config/roughlyenoughitems")
        .get()
        .asFile
    doFirst { from.copyRecursively(to, overwrite = true) }
}

val gametestJar by tasks.registering(Jar::class) {
    archiveClassifier = "test"
    from(sourceSets["gametest"].output)
}

// The real game with the whole pack. -PwithoutGeode gives the baseline, -PonlyMods=a,b picks mods by file name.
tasks.register<ClientProductionRunTask>("runPack") {
    val only = (findProperty("onlyMods") as String?)?.split(",")
    val pack = fileTree(file("${System.getProperty("user.home")}/.cache/geode/mods")) { include("*.jar") }
    mods.from(pack.filter { jar -> only == null || only.any { jar.name.startsWith(it, ignoreCase = true) } })
    mods.from(gametestJar, configurations["productionRuntimeMods"])
    // Loom always adds the Geode jar, so the baseline has the loader skip it.
    if (project.hasProperty("withoutGeode")) jvmArgs.add("-Dfabric.debug.disableModIds=geode")
    jvmArgs.addAll(gameLimits)
    // Without a window for errors, a broken mod set ends the run at once instead of waiting for a click.
    jvmArgs.addAll("-Djava.awt.headless=true")
    jvmArgs.addAll("-Dfabric.client.gametest", "-Dfabric.client.gametest.disableNetworkSynchronizer=true")
    (findProperty("bench") as String?)?.let { jvmArgs.add("-Dgeode.bench=$it") }
    // -Pstart ends the run at the main menu, -Pjvm="..." tries other options of Java: both for scripts/load.
    if (project.hasProperty("start")) jvmArgs.add("-Dgeode.start=true")
    (findProperty("jvm") as String?)?.let { jvmArgs.addAll(it.split(" ")) }
    useXVFB = false
    programArgs.addAll("--width", "1920", "--height", "1080")
    runDir = layout.projectDirectory.dir("run/pack")
}

// All but the engine and the mixins as one jar, which a running game can take. The modules are inside, because
// they copy constants of the rest when they are built: both must always come together.
val kitJar by tasks.registering(Jar::class) {
    archiveFileName = "kit.jar"
    destinationDirectory = layout.buildDirectory.dir("kit")
    from(sourceSets["client"].output) {
        exclude("dev/omega24/geode/engine/**", "dev/omega24/geode/mixin/**", "assets/**", "resourcepacks/**")
    }
    from(bundleModules) { into("geode-modules") }
}
tasks.matching { it.name == "runClientGameTest" }.configureEach { dependsOn(kitJar) }
