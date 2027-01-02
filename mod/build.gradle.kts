import net.fabricmc.loom.task.prod.ClientProductionRunTask
import net.ltgt.gradle.errorprone.errorprone
import java.security.MessageDigest

plugins {
    id("net.fabricmc.fabric-loom") version "1.19.7"
    kotlin("jvm") version "2.5.0"
    id("net.ltgt.errorprone") version "5.2.0"
}

val minecraft = property("minecraft_version") as String
val hypixelApi = property("hypixel_mod_api_version") as String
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
        // Hooks that come while the game runs. Never in the pack of players.
        vmArgs("-Dgeode.dev=true", "-Djdk.attach.allowAttachSelf=true", "-XX:+EnableDynamicAgentLoading")
        vmArgs("-Dgeode.agent=${layout.buildDirectory.file("code/agent.jar").get().asFile}")
        vmArgs("-Dgeode.code=${layout.buildDirectory.file("code/geode-code.jar").get().asFile}")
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
    exclusiveContent {
        forRepository { maven("https://repo.hypixel.net/repository/Hypixel/") }
        filter { includeGroup("net.hypixel") }
    }
}

dependencies {
    minecraft("com.mojang:minecraft:$minecraft")
    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")
    implementation("net.fabricmc:fabric-language-kotlin:${property("kotlin_loader_version")}")

    // The newer texts of Skytils are packed with it, and Java has none. It only unpacks (MIT, brotli-LICENSE.txt).
    "clientImplementation"("org.brotli:dec:0.1.2")
    include("org.brotli:dec:0.1.2")

    // Place and party as Hypixel says them (MIT, the licence is in the jar).
    "clientImplementation"("maven.modrinth:hypixel-mod-api:$hypixelApi")
    include("maven.modrinth:hypixel-mod-api:$hypixelApi")
    // Its packets are a jar inside that jar: the game finds them there, the compiler does not.
    for (use in listOf("clientCompileOnly", "gametestCompileOnly", "testImplementation")) {
        use("net.hypixel:mod-api:${hypixelApi.substringBefore('+')}")
    }

    // The keys of shared goals (Apache-2.0), and what it needs of Google's messages (BSD-3). Gson is in the game.
    for (library in listOf("com.google.crypto.tink:tink:1.24.0", "com.google.protobuf:protobuf-java:4.33.6")) {
        "clientImplementation"(library) { isTransitive = false }
        testImplementation(library) { isTransitive = false }
        include(library)
    }

    // The same files as in the pack. The mod also runs without them.
    for (mod in listOf("rei:26.3.825+fabric", "architectury-api:22.1.9+fabric", "cloth-config:26.3.172+fabric")) {
        "clientCompileOnly"("maven.modrinth:$mod")
        "clientRuntimeOnly"("maven.modrinth:$mod")
        "gametestCompileOnly"("maven.modrinth:$mod")
    }
    // Only its sign is ours; the test games run without it.
    "clientCompileOnly"("maven.modrinth:replaymod:26.3-2.6.28")
    // Points and rectangles of REI; the cloth-config jar has it inside.
    "clientCompileOnly"("me.shedaniel.cloth:basic-math:0.6.1")

    // The released Fabric API leaves the test module out, so a full-pack run needs it by name.
    "productionRuntimeMods"(fabricApi.module("fabric-client-gametest-api-v1", property("fabric_api_version") as String))

    testImplementation(kotlin("test"))
    testImplementation(sourceSets["client"].output)
}

// Texts and numbers of Hypixel stand beside the code, so that a running game can take new ones.
tasks.named<ProcessResources>("processClientResources") {
    from("../data/values") { into("geode-values") }
    from("../data/themes") { into("geode-themes") }
    from("../data/settings") { into("geode-settings") }
    from("../server/schema/facts.json") { into("geode-together") }
}

// Each folder in modules/ becomes its own jar. The game can load, swap and drop these while it runs;
// the release jar carries them inside.
val moduleFolders = file("modules").listFiles()!!.filter { it.isDirectory }.sorted()

// A game loads all jars that it finds there, also that of a module that is gone or belongs to another branch.
val dropOldModules by tasks.registering(Delete::class) {
    delete(
        fileTree(layout.buildDirectory.dir("modules")) {
            include("*.jar")
            exclude(moduleFolders.map { "${it.name}.jar" })
        },
    )
}

val moduleJars = moduleFolders.map { folder ->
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
        dependsOn(dropOldModules)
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
    // A lateinit of a module is set at its start, so it cannot be a val.
    compilerOptions.freeCompilerArgs.addAll(
        "-Wextra",
        "-Xwarning-level=CAN_BE_VAL_LATEINIT:disabled",
        "-progressive",
        "-Xreturn-value-checker=check",
    )
}

tasks.withType<ProcessResources>().configureEach {
    // The commit stands behind the version, so the settings screen tells which build runs.
    val commit = providers
        .exec { commandLine("git", "describe", "--always", "--dirty", "--exclude=*") }
        .standardOutput.asText
        .get()
        .trim()
    // What a running game cannot take: two builds with the same number differ only in the code that can be swapped.
    val fixed = fileTree("src/client") { include("java/**", "resources/**") } + files("gradle.properties")
    val restart = MessageDigest.getInstance("SHA-256").run {
        fixed.files.sorted().forEach { update(it.readBytes()) }
        digest().take(6).joinToString("") { "%02x".format(it) }
    }
    val values =
        mapOf(
            "restart" to restart,
            "version" to "$version+$commit",
            "minecraft" to minecraft,
            "loader" to project.property("loader_version"),
        )
    inputs.properties(values)
    filesMatching(listOf("fabric.mod.json", "geode-build")) { expand(values) }
}

tasks.test {
    useJUnitPlatform()
    inputs.dir("../server/schema")
}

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

// The start line of a test game, one word a line, for `scripts/game`. It starts games from a copy of this build.
// Left out is the file behind the @: it holds only the classpath, and is made when the game task itself runs.
tasks.register("gameCommand") {
    val run = tasks.named<JavaExec>("runClientGameTest").get()
    dependsOn(run.taskDependencies, gametestJar, codeJar, agentJar, "generateDLIConfig")
    notCompatibleWithConfigurationCache("it asks another task for its command")
    doLast {
        val java = run.javaLauncher.get().executablePath
        val options = run.allJvmArgs.filter { !it.startsWith("@") } + listOf("-cp", run.classpath.asPath)
        val words = listOf(java) + options + run.mainClass.get() + run.argumentProviders.flatMap { it.asArguments() }
        val build = layout.buildDirectory.asFile.get()
        build.resolve("game-command").writeText(words.joinToString("\n"))
        build.resolve("game-libs").writeText(System.getenv("GAME_LIBS"))
    }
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
    (findProperty("only") as String?)?.let { jvmArgs.add("-Dgeode.only=$it") }
    // -Pstart ends the run at the main menu, -Pjvm="..." tries other options of Java: both for scripts/load.
    if (project.hasProperty("start")) jvmArgs.add("-Dgeode.start=true")
    (findProperty("jvm") as String?)?.let { jvmArgs.addAll(it.split(" ")) }
    useXVFB = false
    programArgs.addAll("--width", "1920", "--height", "1080")
    runDir = layout.projectDirectory.dir("run/pack")
    // Whether the game records, and asks when it leaves a server, is a setting of the pack.
    val from = file("../pack/config/replaymod.json")
    val to = file("run/pack/config/replaymod.json")
    // Accepted above for the tests; RecordTest starts a server too.
    val eula = file("run/pack/eula.txt")
    doFirst {
        from.copyTo(to, overwrite = true)
        eula.writeText("eula=true\n")
    }
}

// All but the loader and the mixins as one jar, which a running game can take. The modules are inside, because
// they copy constants of the rest when they are built: both must always come together.
val codeJar by tasks.registering(Jar::class) {
    archiveFileName = "geode-code.jar"
    destinationDirectory = layout.buildDirectory.dir("code")
    from(sourceSets["client"].output) {
        exclude("dev/omega24/geode/loader/**", "dev/omega24/geode/mixin/**", "assets/**")
    }
    from(bundleModules) { into("geode-modules") }
}
tasks.matching { it.name == "runClientGameTest" }.configureEach { dependsOn(codeJar) }

val agent = sourceSets.create("agent")
val agentJar by tasks.registering(Jar::class) {
    archiveFileName = "agent.jar"
    destinationDirectory = layout.buildDirectory.dir("code")
    from(agent.output)
    manifest.attributes("Agent-Class" to "geodeagent.Agent", "Can-Retransform-Classes" to true)
}
tasks.matching { it.name == "runClient" || it.name == "runClientGameTest" }.configureEach { dependsOn(agentJar) }

dependencies { "errorprone"("com.google.errorprone:error_prone_core:2.54.0") }
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.addAll(listOf("-Xlint:all,-classfile,-path,-processing", "-Werror"))
    options.errorprone.allErrorsAsWarnings.set(true)
    // The game calls a mixin, so the compiler sees no caller. `==` is meant: it is the same object or not.
    options.errorprone.disable("UnusedMethod", "UnusedVariable", "ReferenceEquality", "AddNullMarkedToClass")
    options.errorprone.disable("StaticAssignmentOfThrowable", "OperatorPrecedence")
}

// Rules that need types; detekt 1 of the dev shell cannot read classes of Kotlin 2.5.
val detektTypes by configurations.creating
dependencies { detektTypes("dev.detekt:detekt-cli:2.0.0-alpha.8") }
tasks.register<JavaExec>("detektTypes") {
    val client = sourceSets["client"]
    val sources = client.kotlin.srcDirs + file("modules").listFiles()!!.map { it.resolve("kotlin") }
    val types = client.compileClasspath + client.output
    val config = file("../detekt-types.yml")
    val known = file("../detekt-types-baseline.xml")
    dependsOn("clientClasses")
    inputs.files(sources, types, config, known)
    val report = layout.buildDirectory
        .file("detekt-types.xml")
        .get()
        .asFile
    outputs.file(report)
    classpath = detektTypes
    mainClass = "dev.detekt.cli.Main"
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    val again = project.hasProperty("newBaseline")
    doFirst { if (again && !known.exists()) known.writeText("<SmellBaseline><CurrentIssues/></SmellBaseline>") }
    argumentProviders.add {
        listOf(
            "--analysis-mode",
            "full",
            "--parallel",
            "--config",
            "$config",
            "--baseline",
            "$known",
            "--jvm-target",
            "25",
            "--jdk-home",
            System.getProperty("java.home"),
            "--classpath",
            types.filter { it.exists() }.asPath,
            "--input",
            sources.filter { it.exists() }.joinToString(":"),
            "--report",
            "checkstyle:$report",
        ) + if (again) listOf("--create-baseline") else emptyList()
    }
}
