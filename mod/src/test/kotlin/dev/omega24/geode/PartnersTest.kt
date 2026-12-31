package dev.omega24.geode

import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.module.mobs.Partners
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class PartnersTest {
    @TempDir
    lateinit var folder: Path

    private fun line(text: String, names: String?) = Component.literal(text).withStyle { style ->
        names?.let { style.withHoverEvent(HoverEvent.ShowText(Component.literal("Co-op partners:").append(it))) }
            ?: style
    }

    /** The form is that of 28 December 2026, the names are not. */
    @Test
    fun `knows the co-op of each profile from the line that greets you`() {
        var profile = "Coconut"

        fun partners() = Partners(ProfileFile("coop.json", { folder }) { profile })
        val partners = partners()
        assertEquals(emptySet(), partners.names)
        partners.read(line("§aYou are playing on profile: §eCoconut§b (Co-op)", "\n- [MVP+] Partner_One\n- PartnerTwo"))
        assertEquals(setOf("Partner_One", "PartnerTwo"), partners.names)
        // The next one is named after the change, so this would be written for the wrong one.
        partners.read(line("§aYour profile was changed to: §eApple§b (Co-op)", ""))
        assertEquals(setOf("Partner_One", "PartnerTwo"), partners.names)
        profile = "Apple"
        partners.read(line("§aYou are playing on profile: §eApple", null))
        assertEquals(emptySet(), partners.names)
        profile = "Coconut"
        assertEquals(setOf("Partner_One", "PartnerTwo"), partners().names)
    }
}
