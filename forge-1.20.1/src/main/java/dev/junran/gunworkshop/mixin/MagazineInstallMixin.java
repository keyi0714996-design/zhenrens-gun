package dev.junran.gunworkshop.mixin;
import com.atsuishio.superbwarfare.network.message.send.AttachmentInstallMessage;
import dev.junran.gunworkshop.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import java.util.function.Supplier;
import net.minecraftforge.network.NetworkEvent;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value=AttachmentInstallMessage.class,remap=false)
abstract class MagazineInstallMixin {
    @Shadow public abstract String getAttachmentId();
    @Inject(method="handler",at=@At("HEAD"),cancellable=true)
    private void workshop$physical(Supplier<NetworkEvent.Context> ctx,CallbackInfo ci){
        ServerPlayer p=ctx.get().getSender();
        if(p==null||!BoxMagazine.enabled(p)
                ||!MagazineUpgrades.upgrade(ResourceLocation.tryParse(getAttachmentId())))return;
        var laser=dev.junran.gunworkshop.bridge.PackBridge.laser(DualPistols.edit(p));
        if(laser==null||laser.heat()==null)ci.cancel();
    }
}
