package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunState;
import java.util.List;
import com.atsuishio.superbwarfare.data.gun.subweapon.SubWeaponRuntime;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Persist an authored synthetic gun's state through its host item components on MinecraftForge. */
@Mixin(value=SubWeaponRuntime.class,remap=false)
abstract class WorkshopSubWeaponStateMixin {
  @Inject(method="tick(Lnet/minecraft/world/entity/Entity;Lcom/atsuishio/superbwarfare/data/gun/GunData;Lcom/atsuishio/superbwarfare/data/gun/value/AttachmentType;Z)V",at=@At("TAIL"))
  private static void workshop$syncCarrier(Entity shooter,GunData host,AttachmentType active,boolean inMainHand,CallbackInfo ci){
    if(shooter==null||shooter.level().isClientSide()||active==null||!inMainHand)return;
    var id=host.attachment.id(active);
    if(id==null||!id.getNamespace().startsWith("ws_"))return;
    var instance=SubWeaponRuntime.find(host,active,false);
    if(instance==null)return;
    var state=instance.getData().tag().get(GunState.KEY_GUN_DATA);
    if(state==null)return;
    var root=instance.getRoot();
    if(!state.equals(root.get(GunState.KEY_GUN_DATA)))root.put(GunState.KEY_GUN_DATA,state.copy());
    host.attachment.setTag(active,root);
    host.save();
  }

  /** The host snapshot and synthetic ItemStack have separate live roots in MinecraftForge's component storage. */
  @Inject(method="installed",at=@At("RETURN"))
  private static void workshop$pullReceivedCarrier(GunData host,boolean client,CallbackInfoReturnable<List<SubWeaponRuntime.Instance>> cir){
    if(!client)return;
    for(var sub:cir.getReturnValue()){
      if(!sub.getAttachmentId().getNamespace().startsWith("ws_"))continue;
      var root=sub.getRoot();var incoming=root.getCompound(GunState.KEY_GUN_DATA);
      if(incoming.isEmpty())continue;
      var data=sub.getData();var old=data.tag().getCompound(GunState.KEY_GUN_DATA);
      long revision=incoming.getLong(GunState.KEY_REVISION);
      if(incoming.equals(old)||revision!=data.getRevision()&&!GunState.isNewerRevision(revision,data.getRevision()))continue;
      GunData.stackStorage.writeRoot(sub.getStack(),root);
      data.pullFromTag();
    }
  }

}
