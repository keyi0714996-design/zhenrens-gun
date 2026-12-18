package dev.junran.gunworkshop.mixin;

import dev.junran.gunworkshop.client.WorkshopControls;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(Minecraft.class)
abstract class WorkshopDropInputMixin {
    @Redirect(method="handleKeybinds",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;drop(Z)Z"))
    private boolean workshop$holdDrop(LocalPlayer player,boolean all){
        return !WorkshopControls.deferDrop(player,all) && player.drop(all);
    }
}
