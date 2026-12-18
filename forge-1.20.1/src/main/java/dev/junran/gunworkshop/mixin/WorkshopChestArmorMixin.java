package dev.junran.gunworkshop.mixin;

import dev.junran.projectiles.client.PlayerArmRig;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=HumanoidArmorLayer.class,remap=false)
abstract class WorkshopChestArmorMixin {
    // Vanilla has just copied its parent pose. Supply the missing shoulder transforms before
    // MinecraftForge hands the humanoid model to the item's armor renderer. Never mutate the player.
    @Inject(method="getArmorModelHook",at=@At("HEAD"))
    private void workshop$shoulders(LivingEntity entity,ItemStack item,EquipmentSlot slot,HumanoidModel<?> model,
                                    CallbackInfoReturnable<Model> ci) {
        var parent=((HumanoidArmorLayer<?,?,?>)(Object)this).getParentModel();
        if(!(parent instanceof PlayerArmRig.Holder holder))return;
        if(slot==EquipmentSlot.LEGS||slot==EquipmentSlot.FEET)
            dev.junran.projectiles.client.TacticalBody.armor(parent,model);
        if(slot!=EquipmentSlot.CHEST)return;
        var arms=holder.workshop$arms();
        if(arms!=null){arms.fitShoulderArmor(true,model.leftArm);arms.fitShoulderArmor(false,model.rightArm);}
    }
}
