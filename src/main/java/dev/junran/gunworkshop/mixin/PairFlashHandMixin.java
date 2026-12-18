package dev.junran.gunworkshop.mixin;
import com.atsuishio.superbwarfare.client.renderer.gun.MuzzleFlashRenderer;
import com.atsuishio.superbwarfare.data.gun.ActiveGun;
import dev.junran.gunworkshop.DualPistols;
import dev.junran.gunworkshop.client.PairFlashView;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=MuzzleFlashRenderer.class,remap=false)
abstract class PairFlashHandMixin {
    @Inject(method="recordShot",at=@At("HEAD"),cancellable=true)
    private void workshop$confirmed(LivingEntity actor,ItemStack barrel,CallbackInfo ci){if(DualPistols.paired(actor)&&!PairFlashView.accepting(barrel))ci.cancel();}
    @Redirect(method="recordShot",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/LivingEntity;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack workshop$actualHost(LivingEntity actor,LivingEntity holder,ItemStack barrel){return DualPistols.paired(actor)?barrel:actor.getMainHandItem();}
    // A creative copy can have exactly the same barrel UUID. Pair native shot keys with the
    // logical hand on both writes and lookups; do not use the mirrored display context.
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method={"recordShot","renderShot"},at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/client/renderer/gun/MuzzleFlashRenderer;identity(Lnet/minecraft/world/item/ItemStack;)Ljava/lang/Object;"),require=4,allow=4)
    private Object workshop$key(MuzzleFlashRenderer r,ItemStack stack,com.llamalad7.mixinextras.injector.wrapoperation.Operation<Object> orig,@com.llamalad7.mixinextras.sugar.Local(argsOnly=true) LivingEntity actor){
        Object key=orig.call(r,stack);if(!DualPistols.paired(actor))return key;
        var off=stack==actor.getOffhandItem();if(!off && stack!=actor.getMainHandItem()){var h=dev.junran.gunworkshop.client.ShieldFirstPerson.animationHand();if(h!=null)off=h==net.minecraft.world.InteractionHand.OFF_HAND;}
        return new PairFlashView.Key(off,key instanceof ItemStack?stack.getItem():key);
    }
    @Redirect(method="renderShot",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/gun/ActiveGun;stackOf(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack workshop$drawn(LivingEntity actor,LivingEntity holder,ItemStack drawn){return DualPistols.paired(actor)?drawn:ActiveGun.stackOf(actor);}
}
