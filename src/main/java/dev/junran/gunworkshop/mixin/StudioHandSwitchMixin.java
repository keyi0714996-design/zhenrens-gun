package dev.junran.gunworkshop.mixin;

import com.github.mcmodderanchor.simplebedrockmodel.v1.client.handler.FirstPersonRenderHandler;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.junran.gunworkshop.client.EquippedClipView;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** At this call the library already retains the actual outgoing instance and owns the transition. */
@Mixin(value=FirstPersonRenderHandler.class,remap=false)
abstract class StudioHandSwitchMixin {
    @WrapOperation(method="beginSwitch",at=@At(value="INVOKE",target="Lcom/github/mcmodderanchor/simplebedrockmodel/v1/client/handler/FirstPersonRenderHandler;calculateSheatheDuration(Lnet/minecraft/world/item/ItemStack;)J"))
    private static long workshop$duration(ItemStack old,Operation<Long> original){
        var outgoing=FirstPersonRenderHandler.getActiveAnimationInstance(InteractionHand.MAIN_HAND);
        if(outgoing instanceof EquippedClipView authored&&outgoing.currentItem()==old){
            long ms=authored.workshop$putAwayMillis();if(ms>0)return ms;
        }
        return original.call(old);
    }
}
