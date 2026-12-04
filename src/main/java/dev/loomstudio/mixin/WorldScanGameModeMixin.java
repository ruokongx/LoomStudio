package dev.loomstudio.mixin;

import dev.loomstudio.client.PlacementAssistHud;
import dev.loomstudio.client.WorldBannerScanner;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 世界扫描模式下拦截攻击/使用方块，点击只记录坐标，不破坏方块、不开容器、不攻击实体。
 */
@Mixin(MultiPlayerGameMode.class)
public abstract class WorldScanGameModeMixin {

    @Inject(method = "startDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void loomstudio$scanLeftClick(BlockPos pos, Direction side, CallbackInfoReturnable<Boolean> cir) {
        if (WorldBannerScanner.isActive()) {
            WorldBannerScanner.onBlockClick(pos, side);
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "continueDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void loomstudio$scanContinueDestroy(BlockPos pos, Direction side, CallbackInfoReturnable<Boolean> cir) {
        if (WorldBannerScanner.isActive()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void loomstudio$scanRightClick(LocalPlayer player, InteractionHand hand, BlockHitResult hit,
                                           CallbackInfoReturnable<InteractionResult> cir) {
        PlacementAssistHud.prepareUse(player.getItemInHand(hand));
        if (WorldBannerScanner.isActive()) {
            WorldBannerScanner.onBlockClick(hit.getBlockPos(), hit.getDirection());
            // 必须返回 Success：PASS 会让 Minecraft.startUseItem 继续尝试副手，
            // 同一次右键会触发两次 useItemOn，直接把同一个方块当成第二个角。
            cir.setReturnValue(InteractionResult.SUCCESS);
        }
    }

    @Inject(method = "useItemOn", at = @At("RETURN"))
    private void loomstudio$assistPlaceBanner(LocalPlayer player, InteractionHand hand, BlockHitResult hit,
                                              CallbackInfoReturnable<InteractionResult> cir) {
        if (!WorldBannerScanner.isActive() && cir.getReturnValue() != null
            && cir.getReturnValue().consumesAction()) {
            PlacementAssistHud.commitUse(player.isCreative());
        }
    }

    @Inject(method = "useItem", at = @At("HEAD"), cancellable = true)
    private void loomstudio$scanUseItem(Player player, InteractionHand hand,
                                        CallbackInfoReturnable<InteractionResult> cir) {
        if (WorldBannerScanner.isActive()) {
            cir.setReturnValue(InteractionResult.SUCCESS);
        }
    }

    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void loomstudio$scanAttack(Player player, Entity target, CallbackInfo ci) {
        if (WorldBannerScanner.isActive()) {
            ci.cancel();
        }
    }

    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void loomstudio$scanInteract(Player player, Entity target,
                                         net.minecraft.world.phys.EntityHitResult hit, InteractionHand hand,
                                         CallbackInfoReturnable<InteractionResult> cir) {
        if (WorldBannerScanner.isActive()) {
            cir.setReturnValue(InteractionResult.SUCCESS);
        }
    }
}
