package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.item.ammo.AmmoSupplierItem;
import dev.junran.gunworkshop.WorkshopAbilities;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AmmoSupplierItem.class)
abstract class PhysicalAmmoItemMixin {
    @Inject(method="use",at=@At("HEAD"),cancellable=true)
    private void workshop$keepLoose(Level level,Player p,InteractionHand hand,CallbackInfoReturnable<InteractionResultHolder<ItemStack>> result){
        if(!WorkshopAbilities.physical(p))return;
        var box=(AmmoSupplierItem)(Object)this;var st=p.getItemInHand(hand);var loose=box.getType().getItem();int n=box.getAmmoToAdd();
        if(n<=1||loose==box){result.setReturnValue(InteractionResultHolder.pass(st));return;}
        if(!level.isClientSide){if(!p.getAbilities().instabuild)st.shrink(1);while(n>0){var out=loose.getDefaultInstance();int k=Math.min(n,out.getMaxStackSize());out.setCount(k);p.getInventory().placeItemBackInInventory(out);n-=k;}}
        result.setReturnValue(InteractionResultHolder.sidedSuccess(st,level.isClientSide));
    }
}
