package dev.loomstudio.mixin;

import dev.loomstudio.client.LoomStudioScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.LoomScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 打开织布机时，在 {@link Gui#setScreen} 处把原版 LoomScreen 替换为自定义织布工坊界面。
 *
 * <p>必须在 HEAD 拦截并 cancel，避免原版 LoomScreen 的 {@code removed()} 被调用
 * （它会触发 {@code menu.removed(player)} 清空容器）。
 */
@Mixin(Gui.class)
public abstract class GuiMixin {

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void loomstudio$replaceLoomScreen(Screen screen, CallbackInfo ci) {
        if (screen instanceof LoomScreen loomScreen && !(screen instanceof LoomStudioScreen)) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                LoomStudioScreen custom = new LoomStudioScreen(
                    loomScreen.getMenu(), mc.player.getInventory(), loomScreen.getTitle());
                // 26.1~26.3 都存在 Minecraft#setScreenAndShow；Gui#setScreen 在 26.1 还不存在，
                // 具体挂哪个类由 LoomStudioMixinPlugin 按版本决定。
                mc.setScreenAndShow(custom);
                ci.cancel();
            }
        }
    }
}
