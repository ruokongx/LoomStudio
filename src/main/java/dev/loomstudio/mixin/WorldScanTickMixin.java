package dev.loomstudio.mixin;

import dev.loomstudio.client.MaterialHud;
import dev.loomstudio.client.PlacementAssistHud;
import dev.loomstudio.client.WorldBannerScanner;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 世界扫描模式下每 tick 更新屏幕提示，并处理异常退出。 */
@Mixin(Minecraft.class)
public abstract class WorldScanTickMixin {

    @Inject(method = "tick", at = @At("HEAD"))
    private void loomstudio$scanTick(CallbackInfo ci) {
        Minecraft mc = (Minecraft) (Object) this;
        WorldBannerScanner.tick(mc);
        MaterialHud.tick(mc);
        PlacementAssistHud.tick(mc);
    }
}
