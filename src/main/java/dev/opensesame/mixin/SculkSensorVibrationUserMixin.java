package dev.opensesame.mixin;

import dev.opensesame.SensorKeywords;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.gameevent.GameEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.world.level.block.entity.SculkSensorBlockEntity$VibrationUser")
abstract class SculkSensorVibrationUserMixin {

    @Shadow
    @Final
    protected BlockPos blockPos;

    @Inject(method = "canReceiveVibration", at = @At("HEAD"), cancellable = true)
    private void opensesame$keywordOnly(ServerLevel level, BlockPos source, Holder<GameEvent> event,
                                        GameEvent.Context context, CallbackInfoReturnable<Boolean> cir) {
        if (SensorKeywords.isBound(level, blockPos))
            cir.setReturnValue(false);
    }
}
