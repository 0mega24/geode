package dev.omega24.geode

import dev.omega24.geode.game.WornEquipment
import dev.omega24.geode.hud.ScrollingText
import dev.omega24.geode.module.boss.Slayer
import dev.omega24.geode.module.damage.Splash
import dev.omega24.geode.module.music.Song
import org.junit.jupiter.api.TestFactory

/** What parts of the HUD read out of a line. */
class HudReadTest {
    @TestFactory
    fun `the player line is a song only while it plays`() = table(
        "Playing\tA, B\tOne\ttwo" gives Song("A, B", "Onetwo"),
        "Playing\t\t§cPodcast" gives Song("", "cPodcast"),
        "" gives null,
        "Paused\tA\tB" gives null,
        "Playing\tA\t" gives null,
        "No players found" gives null,
        rule = Song::read,
    )

    @TestFactory
    fun `equipment is found in each menu that shows it`() = table(
        ("(1/3) Loadouts" to null) gives listOf(10, 19, 28, 37),
        ("(1/2) Equipment Sets" to 38) gives listOf(2, 11, 20, 29),
        ("(1/2) Equipment Sets" to null) gives null,
        ("Chest" to 38) gives null,
    ) { (title, worn) -> WornEquipment.slots(title) { it == worn } }

    @TestFactory
    fun `the health of a slayer boss is read`() = table(
        "☠ Sven Packmaster III 1.25M/2M❤" gives (1_250_000.0 to 2_000_000.0),
        "☠ Revenant Horror IV 640k❤" gives (640_000.0 to 0.0),
        "☠ Voidgloom Seraph IV 45 Hits" gives (45.0 to 0.0),
        "03:12" gives null,
        rule = Slayer::health,
    )

    @TestFactory
    fun `damage gets short and names stay`() = table(
        "§712,345,678" gives "12.3M",
        "§f✧§e1§6,§c234§f✧" gives "✧1,234✧",
        "§f✧§e1§6,§c234§f✧§7⚔§c❤" gives "✧1,234✧⚔❤",
        "§71,234§d✷" gives "1,234✷",
        "§aGoblin §c1,200❤" gives null,
    ) { Splash.shorten(it)?.replace(Regex("§."), "") }

    /** 50 pixels too long: it waits, goes there, waits and comes back. */
    @TestFactory
    fun `a long line scrolls to its end and back`() = table(
        0L gives 0f,
        1500L gives 0f,
        2500L gives 25f,
        3500L gives 50f,
        5000L gives 50f,
        6000L gives 25f,
        6999L gives 0.025f,
        7000L gives 0f,
        9500L gives 25f,
    ) { ScrollingText.gone(50, it) }
}
