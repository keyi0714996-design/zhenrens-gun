package dev.junran.gunworkshop.mixin;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import net.minecraft.world.item.ItemStack;import dev.junran.gunworkshop.DualPistols;
import com.atsuishio.superbwarfare.data.gun.GunData;
import dev.junran.gunworkshop.client.EditorBinding;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=com.atsuishio.superbwarfare.client.screens.WeaponEditScreen.class,remap=false) abstract class DualEditorMixin implements EditorBinding {
 @Shadow @Final private ItemStack stack;
 @Unique private LocalPlayer workshop$viewer;
 @Unique private int workshop$slot;
 @Unique private java.util.UUID workshop$identity;

 @Inject(method="<init>",at=@At("RETURN"))
 private void workshop$bind(CallbackInfo ci){
     workshop$viewer=Minecraft.getInstance().player;
     if(workshop$viewer==null)return;
     workshop$slot=workshop$viewer.getInventory().selected;
     workshop$identity=GunData.from(stack).getUuid();
 }

 @Override public boolean workshop$matches(LocalPlayer player){
     if(player==null||player!=workshop$viewer||player.getInventory().selected!=workshop$slot)return false;
     var current=DualPistols.edit(player);
     if(current.isEmpty()||current.getItem()!=stack.getItem())return false;
     // A server update can replace the ItemStack object while preserving its identity.
     return workshop$identity!=null ? workshop$identity.equals(GunData.from(current).getUuid()) : current==stack;
 }
 @Inject(method="compatibleAttachments",at=@At("RETURN"),cancellable=true)
 private void workshop$physicalChoices(com.atsuishio.superbwarfare.data.gun.GunData g,com.atsuishio.superbwarfare.data.gun.value.AttachmentType type,org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<java.util.List<net.minecraft.resources.ResourceLocation>> result){
     if(type!=com.atsuishio.superbwarfare.data.gun.value.AttachmentType.MAGAZINE||!dev.junran.gunworkshop.BoxMagazine.enabled(net.minecraft.client.Minecraft.getInstance().player))return;
     if(dev.junran.gunworkshop.bridge.ImportedLaserRuntime.hasSink(g))return;
     result.setReturnValue(result.getReturnValue().stream().filter(id->!dev.junran.gunworkshop.MagazineUpgrades.upgrade(id)).toList());
 }
 @Redirect(method={"render","openSharing","previewSharing","selectedAdjustmentData","renderAdjustmentFor$superbwarfare"},at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;getMainHandItem()Lnet/minecraft/world/item/ItemStack;")) private ItemStack workshop$right(net.minecraft.client.player.LocalPlayer p){return DualPistols.edit(p);}
 @Redirect(method="prepareDocument$lambda$50",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;getMainHandItem()Lnet/minecraft/world/item/ItemStack;")) private static ItemStack workshop$rightStatic(net.minecraft.client.player.LocalPlayer p){return DualPistols.edit(p);}
}
