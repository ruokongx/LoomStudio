package dev.loomstudio.mixin;

import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 暴露 {@link Slot} 的 final 字段 x/y 的写入能力，用于在自定义织布机界面里搬迁槽位。
 * （26.3 中 Slot.x/y 为 public final，无法直接赋值。）
 */
@Mixin(Slot.class)
public interface SlotAccessor {

    @Mutable
    @Accessor("x")
    void loomstudio$setX(int x);

    @Mutable
    @Accessor("y")
    void loomstudio$setY(int y);
}
