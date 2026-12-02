package dev.loomstudio.mixin;

import dev.loomstudio.client.LoomStudioScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.LoomScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 26.1 专用：该版本 {@code setScreen} 还在 {@link Minecraft} 上（26.2+ 移到了
 * {@code net.minecraft.client.gui.Gui}）。由 {@link LoomStudioMixinPlugin} 按版本启用，
 * 26.2/26.3 上不会应用。
 */
@Mixin(Minecraft.class)
public abstract class MinecraftScreenMixin {

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void loomstudio$replaceLoomScreen(Screen screen, CallbackInfo ci) {
        if (screen instanceof LoomScreen loomScreen && !(screen instanceof LoomStudioScreen)) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                LoomStudioScreen custom = new LoomStudioScreen(
                    loomScreen.getMenu(), mc.player.getInventory(), loomScreen.getTitle());
                mc.setScreenAndShow(custom);
                ci.cancel();
            }
        }
    }
}
