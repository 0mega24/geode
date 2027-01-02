package dev.omega24.geode.loader;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.client.resources.palette.PalettedTextureManager;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.phys.Vec3;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/** All that the game asks Geode. What is not answered stays as in the plain game. */
public interface MixinCalls {
    MixinCalls NONE = new MixinCalls() {};

    /** The game keeps these states, so the key may not come from code that goes. */
    RenderStateDataKey<Integer> BODY = RenderStateDataKey.create(() -> "geode body");

    record Answer(Component text, boolean isError) {}

    record Hand(float x, float y, float z, float size, int swingTicks) {}

    record Outline(int color, float width) {}

    /** What the item list and its recipe pages are made of. */
    enum ItemListElement {
        CARD,
        PANEL,
        FIELD,
        BUTTON,
        TAB,
        SLOT,
        LIGHT
    }

    default void start(Map<String, Object> keptAcrossReload) {}

    default SpareMixinCalls spare() {
        return SpareMixinCalls.NONE;
    }

    default void stop(Map<String, Object> keptAcrossReload) {}

    default @Nullable Object rei() {
        return null;
    }

    /** Whether REI looks like Geode; then these things of the list are ours. */
    default boolean listIsOurs() {
        return false;
    }

    /** Draws a part of REI our way; false leaves it to REI. */
    default boolean listDraws(
            GuiGraphicsExtractor graphics,
            ItemListElement part,
            int x,
            int y,
            int width,
            int height,
            boolean isLit) {
        return false;
    }

    /**
     * The ground of an item in an open group; [joins] has a bit for each side where the group goes
     * on: left, right, up, down.
     */
    default void listGroup(GuiGraphicsExtractor graphics, int x, int y, int size, int joins) {}

    default void listArrow(
            GuiGraphicsExtractor graphics, int x, int y, int size, boolean isNext, boolean isLit) {}

    default int listTextColor() {
        return -1;
    }

    /** So much at the bottom of the screen is not for the list. */
    default int listBottom() {
        return 0;
    }

    /**
     * From the edge of the card to the search field at its bottom; 0 leaves it where REI has it.
     */
    default int listGap() {
        return 0;
    }

    default long itemKey(ItemStack stack) {
        return 0;
    }

    default Answer command(String line) {
        return new Answer(Component.literal("Geode did not load"), true);
    }

    default List<String> complete(String line) {
        return List.of();
    }

    default void open() {}

    default void hudFirst(GuiGraphicsExtractor graphics) {}

    default void hudLast(GuiGraphicsExtractor graphics) {}

    default void underTooltip(GuiGraphicsExtractor graphics) {}

    default boolean covers(Identifier vanilla) {
        return false;
    }

    /** Draws a part of the game's own HUD, maybe in another place. */
    default void vanilla(Identifier vanilla, GuiGraphicsExtractor graphics, Runnable draw) {
        draw.run();
    }

    default void packet(Packet<?> packet) {}

    default void press(boolean begins) {}

    default boolean down(KeyEvent event) {
        return false;
    }

    default void up(KeyEvent event) {}

    default boolean down(MouseButtonInfo button) {
        return false;
    }

    default void up(MouseButtonInfo button) {}

    default boolean hidesLetter() {
        return false;
    }

    default void used(Player player, InteractionHand hand) {}

    default void usedBlock(BlockPos at) {}

    default boolean keeps(ItemStack stack, int slot) {
        return false;
    }

    default void slotBehind(GuiGraphicsExtractor graphics, Slot slot) {}

    default void slotOver(GuiGraphicsExtractor graphics, Slot slot) {}

    default boolean slotUse(
            @Nullable Slot slot, ItemStack carried, ContainerInput input, int button) {
        return false;
    }

    default boolean slotKey(KeyEvent event, @Nullable Slot slot) {
        return false;
    }

    default @Nullable Screen dress(@Nullable Screen screen) {
        return screen;
    }

    /** Whether this page of ours threw something before. */
    default boolean isBroken(Screen screen) {
        return false;
    }

    default void broke(Screen screen, Throwable error) {}

    default boolean holds(@Nullable Screen screen) {
        return false;
    }

    default void opens(Runnable open) {
        open.run();
    }

    default boolean delaysClose() {
        return false;
    }

    default boolean wasClosed() {
        return false;
    }

    default int guiScale(@Nullable Screen screen, int normal) {
        return normal;
    }

    default float motion(Slot slot) {
        return -1;
    }

    default void motionLight(GuiGraphicsExtractor graphics, Slot slot, float time) {}

    default void motionMove(GuiGraphicsExtractor graphics, Slot slot, float time) {}

    default double @Nullable [] keptCursor() {
        return null;
    }

    default boolean wheel(double by) {
        return false;
    }

    default boolean turn(double x, double y) {
        return false;
    }

    default Vec3 camera(Vec3 at) {
        return at;
    }

    default float zoom() {
        return 1;
    }

    default int glows(Entity entity) {
        return 0;
    }

    default void resources(ResourceManager manager) {}

    default void body(Entity entity, EntityRenderState state) {}

    default int bodyColor(EntityRenderState state, int tint) {
        return tint;
    }

    default Identifier bodyTexture(EntityRenderState state, Identifier texture) {
        return texture;
    }

    default Optional<ResourceKey<EquipmentAsset>> armor(
            ItemStack stack, Optional<ResourceKey<EquipmentAsset>> sent) {
        return sent;
    }

    default boolean chatIsOurs() {
        return false;
    }

    default int chatHeight(int height) {
        return height;
    }

    default int chatWidth(int width) {
        return width;
    }

    default int chatBottom(int bottom) {
        return bottom;
    }

    default boolean chatPeeks() {
        return false;
    }

    default boolean chatShows(GuiMessage message) {
        return true;
    }

    default GuiMessage chatMark(GuiMessage message) {
        return message;
    }

    default boolean chatHasBoxes() {
        return false;
    }

    default void chatUpper(Runnable draw) {
        draw.run();
    }

    default List<GuiMessage.Line> chatPart(List<GuiMessage.Line> lines) {
        return lines;
    }

    default int chatScroll(int lines) {
        return lines;
    }

    /** Whether the message took the place of an older one, so that no line comes. */
    default boolean chatTakesPlace(GuiMessage message) {
        return false;
    }

    default boolean chatPushes(GuiMessage message) {
        return true;
    }

    default float chatSlide(GuiMessage.Line line) {
        return 0;
    }

    default float chatInput() {
        return 0;
    }

    default boolean chatHasMenu() {
        return false;
    }

    default int chatKept(int most) {
        return most;
    }

    default int dye(ItemStack stack, int color) {
        return color;
    }

    default Component itemName(ItemStack stack, Component name) {
        return name;
    }

    default boolean glint(ItemStack stack, boolean glint) {
        return glint;
    }

    default @Nullable Identifier itemModel(ItemStack stack, @Nullable Identifier model) {
        return model;
    }

    default @Nullable ArmorTrim trim(ItemStack stack, @Nullable ArmorTrim trim) {
        return trim;
    }

    default PalettedTextureManager.Handle trimTexture(
            ItemStack stack,
            EquipmentClientInfo.LayerType layer,
            PalettedTextureManager.Handle usual) {
        return usual;
    }

    default boolean isSameItem(ItemStack old, ItemStack now) {
        return false;
    }

    default String words(String text) {
        return text;
    }

    default FormattedCharSequence words(FormattedCharSequence text) {
        return text;
    }

    default boolean changesWords() {
        return false;
    }

    /** What somebody types shows as it is. */
    default FormattedCharSequence asWritten(FormattedCharSequence text) {
        return text;
    }

    /** The rows of a message in the chat, which [split] makes. */
    default List<FormattedCharSequence> chatRows(
            GuiMessage message, Function<GuiMessage, List<FormattedCharSequence>> split) {
        return split.apply(message);
    }

    /**
     * The picture that a font cuts its letters from; [plain] is what stands in the file. Asked on
     * other threads.
     */
    default NativeImage letters(ResourceManager manager, Identifier file, NativeImage plain) {
        return plain;
    }

    /** The letters that finished text was made of are gone. */
    default void newLetters() {}

    default boolean isFlat() {
        return false;
    }

    default float menuDim() {
        return -1;
    }

    default int menuBlur() {
        return 0;
    }

    default boolean drawMenuBlur(RenderTarget main, GraphicsResourceAllocator pool) {
        return false;
    }

    default boolean hidesEffects() {
        return false;
    }

    /** Whether the line above the hotbar has a shadow. */
    default boolean hasLineShadow() {
        return true;
    }

    default float titleSize() {
        return 1;
    }

    /** How much of the height of the screen a tooltip may take. */
    default int tooltipRoom(int screenHeight) {
        return screenHeight;
    }

    default float tooltipSize(int room, int height) {
        return 1;
    }

    /** All three in the pixels of the tooltip, which can be smaller than those of the screen. */
    default int tooltipTop(int room, int height, int y) {
        return y;
    }

    default boolean tooltipWheel(double by) {
        return false;
    }

    /** In each frame with the mouse over an item list of more than one page. */
    default void listScrolls() {}

    /** Draws the tooltip our way; false leaves it to the game. */
    default boolean tooltipDraws(
            GuiGraphicsExtractor graphics,
            List<ClientTooltipComponent> lines,
            ClientTooltipPositioner positioner,
            int x,
            int y) {
        return false;
    }

    default boolean hides(Entity entity) {
        return false;
    }

    default boolean hides(ParticleOptions particle) {
        return false;
    }

    default boolean mutes(SoundInstance sound) {
        return false;
    }

    default float loudness(SoundInstance sound) {
        return 1;
    }

    default float light() {
        return 0;
    }

    default long skyTime() {
        return -1;
    }

    default boolean clearFluids() {
        return false;
    }

    default float fire() {
        return 1;
    }

    /** What comes after {@code now}, where the game would take {@code next}. */
    default CameraType view(CameraType now, CameraType next) {
        return next;
    }

    default @Nullable Hand hand() {
        return null;
    }

    default @Nullable Float swing(float partialTicks) {
        return null;
    }

    default @Nullable Outline outline() {
        return null;
    }

    default float nameSize() {
        return 1;
    }

    /** The name that is drawn over {@code entity}, and where it hangs, may change in its state. */
    default void nameTag(Entity entity, EntityRenderState state) {}

    default boolean showsOwnName() {
        return false;
    }

    default float ownSize() {
        return 1;
    }
}
