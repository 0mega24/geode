package dev.omega24.geode.game

import dev.omega24.geode.core.readNumber
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack
import java.util.Locale

/** The hidden data that Hypixel puts on an item. A copy: changes do not reach the item. */
@Suppress("DEPRECATION")
val ItemStack.hidden: CompoundTag? get() = get(DataComponents.CUSTOM_DATA)?.copyTag()

/** Such as `ASPECT_OF_THE_END`; empty for things that are not from SkyBlock. */
val ItemStack.skyId: String get() = hidden?.getStringOr("id", "").orEmpty()

/** This one item, for things that do not stack. */
val ItemStack.uuid: String get() = hidden?.getStringOr("uuid", "").orEmpty()

val ItemStack.lore: List<String> get() = get(DataComponents.LORE)?.lines()?.map { it.plain }.orEmpty()

val ItemStack.plainName: String get() = hoverName.plain

/** How full a drill is, from 0 to 1; null for all that has no fuel. The lore has `Fuel: 9,280/25k`. */
val ItemStack.fuel: Float? get() {
    val left = hidden?.getInt("drill_fuel")?.orElse(null) ?: return null
    val most = lore.firstNotNullOfOrNull { FUEL.find(it) }?.groupValues ?: return null
    val whole = readNumber(most[1] + most[2])?.toFloat() ?: return null
    return if (whole > 0) (left / whole).coerceIn(0f, 1f) else null
}
private val FUEL = Regex("""^Fuel: [\d,]+/([\d,.]+)(k?)$""")

/** `XIV` or `14` as a number; null for anything else. */
fun roman(text: String): Int? {
    text.toIntOrNull()?.let { return it }
    val values = text.map { ROMAN[it] ?: return null }
    if (values.isEmpty()) return null
    return values.zip(values.drop(1) + 0).sumOf { (now, next) -> if (now < next) -now else now }
}

private val ROMAN = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100, 'D' to 500, 'M' to 1000)

/** `1,240`, `38.5k` or `14.2M`: never more than five signs. */
fun short(number: Double): String {
    val size = kotlin.math.abs(number)
    val (by, sign) = when {
        size >= 999.5e6 -> 1e9 to "B"
        size >= 999.5e3 -> 1e6 to "M"
        size >= 1e4 -> 1e3 to "k"
        else -> return "%,.0f".format(Locale.ROOT, number)
    }
    val value = number / by
    return (if (kotlin.math.abs(value) < 99.95) "%.1f" else "%.0f").format(Locale.ROOT, value).removeSuffix(".0") + sign
}
