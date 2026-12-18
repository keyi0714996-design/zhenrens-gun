package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.init.ModDataComponents;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Vanilla's shallow ItemStack copy shares SBW's mutable ItemTag with the next
 * simulation tick. Snapshot the gun component before the packet goes to Netty. */
@Mixin({ClientboundContainerSetSlotPacket.class, ClientboundContainerSetContentPacket.class})
abstract class GunSlotSnapshotMixin {
    @ModifyExpressionValue(method="<init>",at=@At(value="INVOKE",target="Lnet/minecraft/world/item/ItemStack;copy()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack workshop$freeze(ItemStack packetStack){
        if(packetStack.getItem() instanceof GunItem){
            var type=ModDataComponents.ITEM_TAG.get();var live=packetStack.get(type);
            if(live!=null)packetStack.set(type,new ModDataComponents.ItemTag(live.tag.copy(),live.written.copy()));
        }
        return packetStack;
    }
}
