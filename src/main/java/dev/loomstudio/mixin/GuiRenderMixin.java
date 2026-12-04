package dev.loomstudio.mixin;

import dev.loomstudio.client.MaterialHud;
import dev.loomstudio.client.PlacementAssistHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 26.1：HUD 在 Gui#extractRenderState 中绘制。 */
@Mixin(Gui.class)
public abstract class GuiRenderMixin {

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void loomstudio$materialHud(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
        MaterialHud.render(graphics);
        PlacementAssistHud.render(graphics);
    }
}
