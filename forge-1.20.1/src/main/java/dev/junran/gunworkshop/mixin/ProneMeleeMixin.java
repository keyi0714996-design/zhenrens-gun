package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.network.message.send.MeleeAttackMessage;
import dev.junran.gunworkshop.ShieldBash;
import java.util.function.Supplier;
import net.minecraftforge.network.NetworkEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=MeleeAttackMessage.class,remap=false)
abstract class ProneMeleeMixin {
    @Inject(method="handler",at=@At("HEAD"),cancellable=true)
    private void workshop$checkStance(Supplier<NetworkEvent.Context> context,CallbackInfo ci){
        var player=context.get().getSender();
        if(player!=null && ShieldBash.suppressesMelee(player))ci.cancel();
    }
}
