package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.network.message.send.ReloadMessage;
import dev.junran.gunworkshop.SpearLoading;
import net.minecraft.server.level.ServerPlayer;
import java.util.function.Supplier;
import net.minecraftforge.network.NetworkEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ReloadMessage.class, remap = false)
abstract class WorkshopReloadInputMixin {
    // This call is reached only for handheld guns, after the vehicle-weapon branch.
    @Inject(method = "handler", cancellable=true, at = @At(value = "INVOKE", target =
        "Lcom/atsuishio/superbwarfare/data/gun/ActiveGun;stackOf(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStack;"))
    private void workshop$selectShaft(Supplier<NetworkEvent.Context> context, CallbackInfo ci) {
        ServerPlayer player=context.get().getSender();
        if(player==null)return;
        if(dev.junran.gunworkshop.AmmoStrip.moving(player)){ci.cancel();return;}
        if(dev.junran.gunworkshop.DualPistols.paired(player)){
            dev.junran.gunworkshop.PairReload.request(player,false);
            ci.cancel();return;
        }
        SpearLoading.selectOffhand(player);
    }
}
