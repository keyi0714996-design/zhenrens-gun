package dev.junran.gunworkshop.mixin;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.minecraft.server.level.ServerLevel;
@Pseudo @Mixin(targets="dev.perforation.Recovery",remap=false)
abstract class ImpactRecoveryMixin {
    @Inject(method="tick",at=@At("HEAD"),cancellable=true,require=0)
    private static void workshop$retain(LevelTickEvent.Post e,CallbackInfo ci){if(e.getLevel() instanceof ServerLevel l&&dev.junran.gunworkshop.BlockHoles.ready()&&dev.junran.gunworkshop.HoleRules.keep(l))ci.cancel();}
}
