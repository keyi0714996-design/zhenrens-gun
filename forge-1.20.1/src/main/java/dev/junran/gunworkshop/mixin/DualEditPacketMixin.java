package dev.junran.gunworkshop.mixin;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import net.minecraft.world.item.ItemStack;import dev.junran.gunworkshop.DualPistols;
import com.atsuishio.superbwarfare.network.message.send.*;
@Mixin(value={AttachmentAdjustMessage.class,AttachmentInstallMessage.class,AttachmentSkinMessage.class,GunSkinMessage.class,FiringParametersEditMessage.class,EditMessage.class},remap=false) abstract class DualEditPacketMixin {
 @Redirect(method="handler",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerPlayer;getMainHandItem()Lnet/minecraft/world/item/ItemStack;")) private ItemStack workshop$right(net.minecraft.server.level.ServerPlayer p){return DualPistols.edit(p);}
}