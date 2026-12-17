package dev.opensesame.mixin;

import dev.opensesame.SensorKeywords;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
abstract class LevelDestroyBlockMixin {

    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z",
            at = @At("HEAD"), cancellable = true)
    private void opensesame$unbreakable(BlockPos pos, boolean drop, @Nullable Entity entity, int recursionLeft,
                                        CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerLevel level
                && SensorKeywords.isUnbreakable(level, pos, level.getBlockState(pos))) {
            cir.setReturnValue(false);
        }
    }
}
