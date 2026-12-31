package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.MixinEvents
import dev.omega24.geode.loader.LiveHooks
import dev.omega24.geode.mixin.SignAccessor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.gui.Hud
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3

/** Hooks that come and go while the game runs, and each known place: it is heard, and a no leaves it out. */
class HookTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            running(context)
            known(context, world, fake)
        }
    }

    private fun running(context: ClientGameTestContext) {
        check(LiveHooks.isThere()) { "the game runs without the agent" }
        val errors = ArrayList<Throwable>()
        lateinit var first: Scope
        lateinit var second: Scope
        var one = 0
        var two = 0
        var other = 0
        context.on {
            first = Scope("first", onFail = errors::add)
            second = Scope("second", onFail = errors::add)
            first.hook(HUD, CROSSHAIR) { _, _ -> null.also { one++ } }
            second.hook(HUD, CROSSHAIR) { _, _ -> null.also { two++ } }
            second.hook(HUD, "extractSelectedItemName") { _, _ -> null.also { other++ } }
        }
        waitFor(context, { "asked $one, $two and $other" }) { one > 0 && two > 0 && other > 0 }
        context.on { second.stop() }
        val before = two
        val from = one
        waitFor(context, { "the first hook went with the second" }) { one > from + 2 }
        check(two == before) { "the hook stayed behind after its scope" }
        context.on {
            check(LiveHooks.count(HUD) == 1L)
            // Neither may reach the game: a method that is not there, and an answer of the wrong kind.
            first.hook(HUD, "noSuchMethod") { _, _ -> null }
            first.hook(HUD, "isHidden") { _, _ -> "a text" }
            it.gui.hud.isHidden
            check(errors.isEmpty()) { "$errors" }
            first.hook(HUD, "extractSelectedItemName") { _, _ -> error("on purpose") }
        }
        waitFor(context, { "the mistake of a hook was not told" }) { errors.isNotEmpty() }
        context.on {
            first.stop()
            check(LiveHooks.count(HUD) == 0L)
        }
    }

    private fun known(context: ClientGameTestContext, world: TestSingleplayerContext, fake: FakeSkyBlock) {
        val scope = Scope("known")
        val heard = HashMap<String, Int>()
        var allows = true

        fun hear(what: String) = allows.also { heard.merge(what, 1, Int::plus) }
        context.on {
            with(scope) {
                MixinEvents.menuBack.listen { hear("menu") }
                MixinEvents.blockSaid.listen { if (it.now.block == Blocks.GOLD_BLOCK && it.was.isAir) hear("block") }
                MixinEvents.dust.listen { hear("dust") }
                MixinEvents.sent.listen { if (it is ServerboundContainerClosePacket) hear("sent") }
                MixinEvents.blockUse.listen { hear("use") }
                MixinEvents.held.listen { if (it == 4) hear("held") }
                MixinEvents.fog.listen { fog ->
                    hear("fog")
                    fog.color.set(1f, 0f, 0f, 1f)
                }
                MixinEvents.head.listen { hear("head") }
                MixinEvents.skull.listen { hear("skull") }
            }
        }
        val at = context.on { it.player!!.blockPosition().relative(it.player!!.direction, 3) }
        world.server.runCommand("setblock ${at.x} ${at.y} ${at.z} gold_block")
        world.server.runCommand("setblock ${at.x} ${at.y + 1} ${at.z} skeleton_skull")
        world.server.runCommand(
            "summon armor_stand ${at.x + 1} ${at.y} ${at.z} {NoGravity:1b,equipment:{head:{id:\"minecraft:player_head\"}}}",
        )
        fake.select(4)
        fake.menu("A menu", mapOf(0 to FakeSkyBlock.item(Items.STONE, "STONE", "Stone")))
        val shown = setOf("menu", "block", "held", "fog", "head", "skull")
        waitFor(context, { "heard only $heard" }) { heard.keys.containsAll(shown) }
        context.takeScreenshot("hooks-yes")
        context.on { it.player!!.closeContainer() }
        check("sent" in heard) { "heard only $heard" }

        allows = false
        val dust = context.on {
            it.particleEngine.clearParticles()
            it.level!!.addDestroyBlockEffect(at, Blocks.GOLD_BLOCK.defaultBlockState())
            heard["dust"]
        }
        context.settle()
        val bits = context.on { it.particleEngine.countParticles().substringAfterLast(' ') }
        check(dust == 1 && bits == "0") { "dust was asked $dust times and has $bits bits" }
        val use = context.on { it.gameMode!!.useItemOn(it.player!!, InteractionHand.MAIN_HAND, hit(at)) }
        check(heard["use"] == 1 && use == InteractionResult.FAIL) { "the block was used: $use" }
        fake.menu("Without a picture", emptyMap())
        context.takeScreenshot("hooks-no")
        fake.closeMenu()
        context.on { scope.stop() }
        sign(context, world, at.above(2))
    }

    /** What was typed can be read, and written. */
    private fun sign(context: ClientGameTestContext, world: TestSingleplayerContext, at: BlockPos) {
        world.server.runCommand("setblock ${at.x} ${at.y} ${at.z} oak_sign")
        context.settle()
        context.on { it.gameMode!!.useItemOn(it.player!!, InteractionHand.MAIN_HAND, hit(at)) }
        waitFor(context, { "the sign did not open" }) { context.on { it.gui.screen() is AbstractSignEditScreen } }
        context.input.typeChars("2*64")
        context.settle()
        val lines = context.on { game ->
            val sign = game.gui.screen() as SignAccessor
            check(sign.`geode$lines`()[0] == "2*64") { "typed ${sign.`geode$lines`().toList()}" }
            sign.`geode$write`("128")
            sign.`geode$lines`().toList()
        }
        check(lines[0] == "128") { "the sign has $lines" }
        context.input.pressKey(InputConstants.KEY_ESCAPE)
        context.settle()
    }

    private fun hit(at: BlockPos) = BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false)

    private companion object {
        val HUD = Hud::class.java
        const val CROSSHAIR = "extractCrosshair"
    }
}
