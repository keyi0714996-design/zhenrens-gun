package dev.junran.gunworkshop.mixin;
import net.minecraft.world.item.Item;
import net.minecraft.core.registries.BuiltInRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(value=com.atsuishio.superbwarfare.resource.gun.GunResource.Companion.class,remap=false)
abstract class BridgeRenderId {
    @Inject(method="getRegistryId",at=@At("HEAD"),cancellable=true) private void workshop$id(Item item,CallbackInfoReturnable<String> ci){var id=BuiltInRegistries.ITEM.getKey(item);if(id!=null&&id.getNamespace().equals("sbw_tacz"))ci.setReturnValue(id.toString());}
}
