import net.fabricmc.loom.task.prod.ClientProductionRunTask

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

dependencies {
    minecraft("com.mojang:minecraft:$minecraft")
    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")
    implementation("net.fabricmc:fabric-language-kotlin:${property("kotlin_loader_version")}")

    // The released Fabric API leaves the test module out, so a full-pack run needs it by name.
    "productionRuntimeMods"(fabricApi.module("fabric-client-gametest-api-v1", property("fabric_api_version") as String))

    testImplementation(kotlin("test"))
    testImplementation(sourceSets["client"].output)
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
    val values = mapOf("version" to version, "minecraft" to minecraft, "loader" to project.property("loader_version"))
    inputs.properties(values)
    filesMatching("fabric.mod.json") { expand(values) }
}

tasks.test { useJUnitPlatform() }

tasks.jar {
    from("../LICENSE")
    from(bundleModules) { into("geode-modules") }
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
    useXVFB = false
    programArgs.addAll("--width", "1920", "--height", "1080")
    runDir = layout.projectDirectory.dir("run/pack")
}
