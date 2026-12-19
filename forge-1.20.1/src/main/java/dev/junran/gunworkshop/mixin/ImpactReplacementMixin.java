package dev.junran.gunworkshop.mixin;

import dev.junran.gunworkshop.BlockHoles;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class ImpactReplacementMixin {
    @Inject(method="setBlockState",at=@At("RETURN"))
    private void workshop$replaced(BlockPos pos,BlockState state,boolean moving,CallbackInfoReturnable<BlockState> result){
        var previous=result.getReturnValue();
        if(previous!=null&&previous!=state&&((LevelChunk)(Object)this).getLevel() instanceof net.minecraft.server.level.ServerLevel level)
            BlockHoles.replaced(level,pos,state);
    }
}
