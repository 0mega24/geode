package dev.omega24.geode.module.links

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Style
import java.net.URI
import java.util.Optional

/** Links that you can click, and the picture behind one. After ChatLinks of Firmament (GPL-3.0). */
class Main : Module() {
    override val page = Page.CHAT
    override val title = "Links and pictures"
    override val help = "Links in chat open with a click. The host of a picture sees your address, so that is off"

    override fun Scope.start() {
        val pictures by switch("pictures", "Show a picture when you point at its line", false)
        val hosts by setting(
            "hosts",
            "Hosts of pictures",
            "i.imgur.com, cdn.discordapp.com, media.discordapp.net",
            Kind.Text,
        )
        val cache = Pictures()
        onStop(cache::close)
        Chats.heard.listen { if ("https://" in it.plain) it.shown = clickable(it.shown) }
        Incoming.hud.listen { graphics ->
            if (!pictures || !ChatBox.isOpen || !ChatBox.isOurs) return@listen
            val game = Minecraft.getInstance()
            val mouse = game.mouseHandler
            val message = ChatBox.at(mouse.getScaledYPos(game.window)) ?: return@listen
            val url = LINK.find(message.string)?.value ?: return@listen
            if (isPicture(url, hosts)) cache.get(url)?.let { draw(graphics, it) }
        }
    }

    private fun draw(graphics: GuiGraphicsExtractor, picture: Pictures.Picture) {
        val most = minOf(graphics.guiWidth() / 2f / picture.width, graphics.guiHeight() / 2f / picture.height, 1f)
        val width = (picture.width * most).toInt()
        val height = (picture.height * most).toInt()
        val x = graphics.guiWidth() - width - MARGIN
        graphics.fill(x - 1, MARGIN - 1, x + width + 1, MARGIN + height + 1, Theme.cardEdge)
        graphics.blit(
            RenderPipelines.GUI_TEXTURED,
            picture.id,
            x,
            MARGIN,
            0f,
            0f,
            width,
            height,
            picture.width,
            picture.height,
            picture.width,
            picture.height,
        )
    }

    private fun clickable(text: Component): Component {
        val out = Component.empty()
        text.visit(
            { style, part ->
                var at = 0
                for (found in LINK.findAll(part)) {
                    val address = runCatching { URI(found.value) }.getOrNull()
                    // Hypixel's own links stay as they are.
                    if (address == null || style.clickEvent != null) continue
                    out.append(Component.literal(part.substring(at, found.range.first)).setStyle(style))
                    val link = style
                        .withUnderlined(true)
                        .withClickEvent(ClickEvent.OpenUrl(address))
                        .withHoverEvent(HoverEvent.ShowText(Component.literal(found.value)))
                    out.append(Component.literal(found.value).setStyle(link))
                    at = found.range.last + 1
                }
                out.append(Component.literal(part.substring(at)).setStyle(style))
                Optional.empty<Unit>()
            },
            Style.EMPTY,
        )
        return out
    }

    companion object {
        private const val MARGIN = 8
        private val LINK = Regex("""https://[\w.-]+\.[a-zA-Z]{2,}(?:/[^\s§]*[^\s§.,!?)])?""")
        private val PICTURE = Regex("""\.(?:png|jpe?g|gif)$""", RegexOption.IGNORE_CASE)

        fun isPicture(url: String, hosts: String): Boolean {
            val address = runCatching { URI(url) }.getOrNull() ?: return false
            // Without a user or a port, "https://i.imgur.com@evil.example" cannot pass for a known host.
            if (address.userInfo != null || address.port != -1 || address.path == null) return false
            return PICTURE.containsMatchIn(address.path) && hosts.split(',').any { it.trim() == address.host }
        }
    }
}
