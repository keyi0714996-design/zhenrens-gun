package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.data.gun.*;
import com.atsuishio.superbwarfare.data.gun.ammo_consumer_strategy.PlayerAmmoStrategy;
import dev.junran.gunworkshop.WorkshopAbilities;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=PlayerAmmoStrategy.class,remap=false)
abstract class PhysicalReserveMixin {
    @Inject(method="count(Lcom/atsuishio/superbwarfare/data/gun/GunData;Lcom/atsuishio/superbwarfare/data/gun/AmmoSource;Lnet/minecraft/world/entity/Entity;)I",at=@At("HEAD"),cancellable=true)
    private void workshop$count(GunData gun,AmmoSource source,Entity actor,CallbackInfoReturnable<Integer> result){
        if(actor instanceof Player p && WorkshopAbilities.physical(p))result.setReturnValue(WorkshopAbilities.loose(p,source.getPlayerAmmoType(),Integer.MAX_VALUE,false));
    }
    @Inject(method="consume(Lcom/atsuishio/superbwarfare/data/gun/GunData;Lcom/atsuishio/superbwarfare/data/gun/AmmoSource;Lnet/minecraft/world/entity/Entity;I)I",at=@At("HEAD"),cancellable=true)
    private void workshop$consume(GunData gun,AmmoSource source,Entity actor,int amount,CallbackInfoReturnable<Integer> result){
        if(actor instanceof Player p && WorkshopAbilities.physical(p))result.setReturnValue(WorkshopAbilities.loose(p,source.getPlayerAmmoType(),amount,true));
    }
    @Inject(method="withdraw(Lcom/atsuishio/superbwarfare/data/gun/AmmoSource;Lnet/minecraft/world/entity/Entity;I)I",at=@At("HEAD"),cancellable=true)
    private void workshop$return(AmmoSource source,Entity actor,int amount,CallbackInfoReturnable<Integer> result){
        if(!(actor instanceof Player p) || !WorkshopAbilities.physical(p) || source.getPlayerAmmoType()==null)return;
        if(amount>0 && !p.level().isClientSide())p.getInventory().placeItemBackInInventory(source.getPlayerAmmoType().getItemStack(amount));
        result.setReturnValue(Math.max(0,amount));
    }
}
