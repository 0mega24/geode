package dev.omega24.geode.ui.options

import com.mojang.blaze3d.platform.NativeImage
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Setting
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.components.field
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import java.awt.Color as AwtColor

/** A wheel for the colour, a bar for how bright it is, its hex and the colours of the theme, below the row of a setting. */
internal class ColorPicker {
    private enum class Grip { WHEEL, BRIGHT }

    /** The setting that it is open for. */
    var setting: Setting<*>? = null
        private set
    private var grip: Grip? = null

    /** Whether the field had the keyboard in the last frame. When it gets it, all of it is marked, and you write anew. */
    private var isWriting = false

    /** Kept beside the setting: black has no hue, and the mark on the wheel would jump. */
    private var hue = 0f
    private var strength = 0f
    private var bright = 1f

    val box = EditBox(Minecraft.getInstance().font, 0, 0, HEX, TALL, Component.literal("Hex")).apply {
        setBordered(false)
        setMaxLength("#RRGGBB".length)
        setResponder { if (isFocused) typed(it) }
    }

    private fun toggle(setting: Setting<*>) {
        this.setting = if (this.setting === setting) null else setting
        grip = null
    }

    fun close() {
        setting = null
        grip = null
    }

    fun release() {
        grip = null
    }

    /** True when it had the keyboard. */
    fun stopWriting(): Boolean {
        if (!box.isFocused) return false
        Minecraft
            .getInstance()
            .gui
            .screen()
            ?.focused = null
        box.isFocused = false
        return true
    }

    private fun typed(text: String) {
        val hex = "#${text.removePrefix("#")}"
        if (hex.length == "#RRGGBB".length) setting?.set(hex)
    }

    /** The color as it looks and its name; the wheel opens below. */
    fun Canvas.tint(clicks: Clickable, setting: Setting<*>, place: OptionPlace) {
        val now = setting.now()
        val left = place.right - STEPPER
        val isOpen = this@ColorPicker.setting === setting
        with(clicks) { button(now, left, place.line + 1, STEPPER, 14, isOpen) { toggle(setting) } }
        Theme.named(now)?.let { spot(left + 3, place.line + 4, 8, 8, it) }
        if (isOpen) wheel(setting, clicks, place.x + FoldedRows.INSIDE, place.line + OptionList.LINE + 3)
    }

    private fun Canvas.wheel(setting: Setting<*>, clicks: Clickable, x: Int, y: Int) {
        val own = Theme.named(setting.now())
        val now = own ?: (setting.control as Kind.Tint).usual()
        val middle = y + RADIUS
        when (grip) {
            Grip.WHEEL -> turn(clicks.mouseX - x - RADIUS, clicks.mouseY - middle)
            Grip.BRIGHT -> bright = (1 - (clicks.mouseY - y) / (2f * RADIUS)).coerceIn(0f, 1f)
            null -> read(now)
        }
        val mixed = AwtColor.HSBtoRGB(hue, strength, bright)
        if (grip != null && mixed != own) setting.set(Theme.write(mixed))

        graphics.blit(RenderPipelines.GUI_TEXTURED, picture, x, y, 0f, 0f, SIZE, SIZE, SIZE, SIZE)
        val turn = hue * 2 * PI
        mark(
            x + RADIUS + (cos(turn) * strength * RADIUS).roundToInt(),
            middle + (sin(turn) * strength * RADIUS).roundToInt(),
        )
        clicks.spot(x, y, SIZE, SIZE) { grip = Grip.WHEEL }

        val bar = x + SIZE + Space.EDGE
        graphics.fillGradient(bar, y, bar + BAR, y + SIZE, AwtColor.HSBtoRGB(hue, strength, 1f), Theme.BLACK)
        mark(bar + BAR / 2, y + 2 + ((1 - bright) * (SIZE - 5)).roundToInt())
        clicks.spot(bar, y, BAR, SIZE) { grip = Grip.BRIGHT }

        words(setting, clicks, bar + BAR + Space.EDGE, y, now)
    }

    /** The hex, quiet while it is only what the theme has there, the colours of the theme, and the way back. */
    private fun Canvas.words(setting: Setting<*>, clicks: Clickable, x: Int, y: Int, now: Int) {
        fill(x, y, HEX + 2 * Space.APART, TALL + 2, Theme.meter)
        if (!box.isFocused) {
            box.value = Theme.write(now)
        } else if (!isWriting) {
            box.moveCursorToEnd(false)
            box.setHighlightPos(0)
        }
        isWriting = box.isFocused
        box.setTextColor(if (Theme.named(setting.now()) == null) Theme.quiet else Theme.text)
        field(box, x + Space.APART, y + 3, HEX, clicks)
        Theme.names.forEachIndexed { i, name ->
            val (left, top) = x + i % ACROSS * SWATCH to y + TALL + 6 + i / ACROSS * SWATCH
            val isNow = setting.now() == name
            spot(left, top, SWATCH - 2, SWATCH - 2, if (isNow) Theme.title else Theme.meter)
            spot(left + 1, top + 1, SWATCH - 4, SWATCH - 4, Theme.named(name) ?: Theme.text)
            clicks.spot(left, top, SWATCH, SWATCH) { setting.set(name) }
        }
        with(clicks) { button("Default", x, y + SIZE - TALL, HEX + 2 * Space.APART, TALL) { setting.set("reset") } }
    }

    private fun Canvas.mark(x: Int, y: Int) {
        spot(x - 2, y - 2, 5, 5, Theme.BLACK)
        spot(x - 1, y - 1, 3, 3, Theme.text)
    }

    private fun turn(x: Int, y: Int) {
        strength = (hypot(x.toFloat(), y.toFloat()) / RADIUS).coerceAtMost(1f)
        hue = turn(x.toFloat(), y.toFloat())
    }

    private fun read(color: Int) {
        if (AwtColor.HSBtoRGB(hue, strength, bright) == color) return
        val (newHue, newStrength, newBright) =
            AwtColor.RGBtoHSB(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF, null)
        hue = newHue
        strength = newStrength
        bright = newBright
    }

    companion object {
        const val SIZE = 72
        private const val RADIUS = SIZE / 2
        private const val BAR = 8
        private const val HEX = 48
        private const val TALL = 12
        private const val SWATCH = 12
        private const val ACROSS = 5

        /** The wheel has more pixels than it is large, or it would be coarse at a high scale of the menus. */
        private const val SHARP = 4

        /** From 0 to 1, clockwise from the right. */
        private fun turn(x: Float, y: Float) = ((atan2(y, x) / (2 * PI) + 1) % 1).toFloat()

        /** Made when you open the first one. */
        private val picture: Identifier by lazy {
            val all = SIZE * SHARP
            val image = NativeImage(all, all, true)
            val half = all / 2f
            for (y in 0 until all) {
                for (x in 0 until all) {
                    val (right, down) = x + 0.5f - half to y + 0.5f - half
                    val far = hypot(right, down) / half
                    if (far <= 1f) image.setPixel(x, y, AwtColor.HSBtoRGB(turn(right, down), far, 1f))
                }
            }
            Identifier.fromNamespaceAndPath("geode", "color_wheel").also {
                Minecraft.getInstance().textureManager.register(it, DynamicTexture({ it.path }, image))
            }
        }
    }
}
