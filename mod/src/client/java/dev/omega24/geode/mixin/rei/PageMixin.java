package dev.omega24.geode.mixin.rei;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import dev.omega24.geode.loader.HotReloader;
import dev.omega24.geode.loader.Joined;

import me.shedaniel.math.Point;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.compat.GuiGraphics;
import me.shedaniel.rei.api.client.gui.widgets.Button;
import me.shedaniel.rei.api.client.gui.widgets.Label;
import me.shedaniel.rei.api.client.gui.widgets.Widget;
import me.shedaniel.rei.impl.client.gui.widget.entrylist.EntryListStackEntry;
import me.shedaniel.rei.impl.client.gui.widget.entrylist.PaginatedEntryListWidget;

import net.minecraft.client.Minecraft;
import net.minecraft.client.ScrollWheelHandler;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A page of the list: which items of a group touch, and the arrows and the number above them. */
@Mixin(value = PaginatedEntryListWidget.class, remap = false)
abstract class PageMixin {
    @Shadow protected List<EntryListStackEntry> entries;
    @Shadow private Button rightButton;
    @Unique private final ScrollWheelHandler geode$wheel = new ScrollWheelHandler();

    /** Here and not while it is drawn, because it stays the same until the page changes. */
    @Inject(method = "updateEntries", at = @At("TAIL"))
    private void geode$join(int size, boolean isZoomed, CallbackInfo info) {
        Map<Point, Object> groups = new HashMap<>();
        for (EntryListStackEntry entry : entries) {
            if (entry.getCollapsedStack() != null)
                groups.put(entry.getBounds().getLocation(), entry.getCollapsedStack());
        }
        for (EntryListStackEntry entry : entries) {
            Object group = entry.getCollapsedStack();
            if (group == null) continue;
            Point at = entry.getBounds().getLocation();
            int joins = groups.get(new Point(at.x - size, at.y)) == group ? 1 : 0;
            if (groups.get(new Point(at.x + size, at.y)) == group) joins |= 2;
            if (groups.get(new Point(at.x, at.y - size)) == group) joins |= 4;
            if (groups.get(new Point(at.x, at.y + size)) == group) joins |= 8;
            ((Joined) entry).geode$joins(joins);
        }
    }

    /** REI turns one page for each event: a touchpad sends many small ones, a fast wheel a large one. */
    @WrapMethod(method = "mouseScrolled")
    private boolean geode$wheel(
            double x, double y, double sideways, double by, Operation<Boolean> turn) {
        if (Minecraft.getInstance().hasControlDown()) return turn.call(x, y, sideways, by);
        int pages = geode$wheel.onMouseScroll(0, by).y;
        for (int i = 0; i < Math.abs(pages); i++) {
            turn.call(x, y, 0.0, (double) Integer.signum(pages));
        }
        return true;
    }

    @WrapOperation(
            method = "renderEntries",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lme/shedaniel/rei/api/client/gui/widgets/Widget;render(Lme/shedaniel/rei/api/client/gui/compat/GuiGraphics;IIF)V"))
    private void geode$page(
            Widget widget,
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float delta,
            Operation<Void> draw) {
        if (HotReloader.mixinCalls.listIsOurs()) {
            // What is neither is a picture of an arrow.
            if (!(widget instanceof Button) && !(widget instanceof Label)) return;
            if (widget instanceof Label label) {
                label.setShadow(false);
                label.setColor(HotReloader.mixinCalls.listTextColor());
            }
        }
        draw.call(widget, graphics, mouseX, mouseY, delta);
        if (HotReloader.mixinCalls.listIsOurs() && widget instanceof Button button) {
            Rectangle at = button.getBounds();
            HotReloader.mixinCalls.listArrow(
                    graphics,
                    at.x,
                    at.y,
                    at.width,
                    button == rightButton,
                    button.containsMouse(mouseX, mouseY));
        }
    }
}
