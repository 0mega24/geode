package dev.omega24.geode.module.tabs

import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.contents.objects.PlayerSprite
import net.minecraft.world.item.component.ResolvableProfile

/** The same line, with what a click does below what shows when you point at it. */
fun Component.withCommands(above: Style = Style.EMPTY): Component {
    val whole = style.applyTo(above)
    val isNew = style.clickEvent != null || style.hoverEvent != null
    val hover = if (isNew) hover(whole) else null
    return MutableComponent.create(contents).apply {
        style = if (hover == null) this@withCommands.style else this@withCommands.style.withHoverEvent(hover)
        this@withCommands.siblings.forEach { append(it.withCommands(whole)) }
    }
}

private fun hover(style: Style): HoverEvent? {
    val does = when (val click = style.clickEvent) {
        is ClickEvent.RunCommand -> click.command
        is ClickEvent.SuggestCommand -> click.command
        is ClickEvent.OpenUrl -> click.uri.toString()
        else -> return null
    }
    val old = when (val hover = style.hoverEvent) {
        null -> return HoverEvent.ShowText(Theme.paint("§fClick: $does"))
        is HoverEvent.ShowText -> hover.value
        else -> return null
    }
    if (does in old.string) return null
    return HoverEvent.ShowText(Component.empty().append(old).append(Theme.paint("\n§fClick: $does")))
}

/**
 * The line behind the head of [name]. Only somebody in your lobby has one: for others the game would have to ask
 * Mojang.
 */
fun Component.withHead(name: String): Component {
    val profile = Minecraft
        .getInstance()
        .connection
        ?.getPlayerInfo(name)
        ?.profile ?: return this
    val head = Component.`object`(PlayerSprite(ResolvableProfile.createResolved(profile), true), Component.empty())
    return Component
        .empty()
        .append(head)
        .append(" ")
        .append(this)
}
