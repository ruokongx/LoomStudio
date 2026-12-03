package dev.loomstudio.mixin;

import dev.loomstudio.client.WorldBannerScanner;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 世界扫描模式下按 Esc 取消选区，不打开暂停菜单。 */
@Mixin(KeyboardHandler.class)
public abstract class WorldScanKeyboardMixin {

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void loomstudio$scanEscape(long window, int key, KeyEvent event, CallbackInfo ci) {
        if (WorldBannerScanner.isActive() && event.isEscape()) {
            WorldBannerScanner.cancel();
            ci.cancel();
        }
    }
}
