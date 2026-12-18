package dev.junran.gunworkshop.mixin;
import com.atsuishio.superbwarfare.network.message.receive.LivingGunKillMessage;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.junran.gunworkshop.bridge.BridgeKillFeed;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
@Mixin(value=LivingGunKillMessage.class,remap=false)
abstract class BridgeKillReceiver {
    @Shadow public abstract int getAttackerId(); @Shadow public abstract int getTargetId();
    @ModifyExpressionValue(method="handler",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/LivingEntity;getMainHandItem()Lnet/minecraft/world/item/ItemStack;")) private ItemStack workshop$source(ItemStack original){var w=Minecraft.getInstance().level;return w==null?original:BridgeKillFeed.resolve(original,w,w.getEntity(getAttackerId()),w.getEntity(getTargetId()));}
}
