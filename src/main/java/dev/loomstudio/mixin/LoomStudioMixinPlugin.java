package dev.loomstudio.mixin;

import java.util.List;
import java.util.Set;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * 按 Minecraft 版本选择 Mixin：
 * <ul>
 *   <li>26.1：{@code setScreen} 在 {@code Minecraft} 上 → {@link MinecraftScreenMixin}</li>
 *   <li>26.2+：{@code setScreen} 移到了 {@code Gui} 上 → {@link GuiMixin}</li>
 * </ul>
 * 其它 Mixin（SlotAccessor）在 26.1~26.3 都可用。
 */
public final class LoomStudioMixinPlugin implements IMixinConfigPlugin {

    private boolean is261;

    @Override
    public void onLoad(String mixinPackage) {
        String version = FabricLoader.getInstance()
            .getModContainer("minecraft")
            .map(container -> container.getMetadata().getVersion().getFriendlyString())
            .orElse("");
        this.is261 = version.equals("26.1") || version.startsWith("26.1.");
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith("MinecraftScreenMixin")) {
            return this.is261;
        }
        if (mixinClassName.endsWith("GuiMixin")) {
            return !this.is261;
        }
        if (mixinClassName.endsWith("GuiRenderMixin")) {
            return this.is261;
        }
        if (mixinClassName.endsWith("HudRenderMixin")) {
            return !this.is261;
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
