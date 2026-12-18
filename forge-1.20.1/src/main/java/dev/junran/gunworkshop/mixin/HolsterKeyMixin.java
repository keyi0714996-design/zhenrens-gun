package dev.junran.gunworkshop.mixin;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(KeyMapping.class)
abstract class HolsterKeyMixin {
    @Inject(method="set(Lcom/mojang/blaze3d/platform/InputConstants$Key;Z)V",at=@At("HEAD"))
    private static void workshop$edge(InputConstants.Key key,boolean down,CallbackInfo ci){dev.junran.gunworkshop.client.HolsterInput.edge(key,down);}
}
