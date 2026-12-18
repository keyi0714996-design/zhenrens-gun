package dev.junran.gunworkshop.mixin;

import dev.junran.gunworkshop.WorkshopFactoryParts;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Copies and saved/network stacks use the patch constructor instead of this path. */
@Mixin(ItemStack.class)
abstract class WorkshopFactoryPartsMixin {
  @Inject(method="<init>(Lnet/minecraft/world/level/ItemLike;I)V",at=@At("RETURN"))
  private void workshop$factoryParts(ItemLike item,int count,CallbackInfo ci){WorkshopFactoryParts.initialize((ItemStack)(Object)this);}
}
