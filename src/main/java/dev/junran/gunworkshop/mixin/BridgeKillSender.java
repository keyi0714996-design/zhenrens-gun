package dev.junran.gunworkshop.mixin;
import com.atsuishio.superbwarfare.event.LivingEventHandler;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import dev.junran.gunworkshop.bridge.BridgeKillFeed;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value=LivingEventHandler.class,remap=false)
abstract class BridgeKillSender {
    @Inject(method="handlePlayerKillEntity",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/tools/MinecraftUtil;sendPacketToAll(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V")) private void workshop$source(LivingDeathEvent e,CallbackInfo ci){BridgeKillFeed.before(e);}
}
