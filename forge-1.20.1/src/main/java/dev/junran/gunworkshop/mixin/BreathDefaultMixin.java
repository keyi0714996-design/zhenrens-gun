package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.init.ModKeyMappings;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** Change the registered default, before Options restores the player's own bindings. */
@Mixin(value=ModKeyMappings.class,remap=false)
abstract class BreathDefaultMixin {
    @ModifyConstant(method="<clinit>",constant=@Constant(intValue=GLFW.GLFW_KEY_LEFT_CONTROL),
            slice=@Slice(from=@At(value="CONSTANT",args="stringValue=breath"),
                to=@At(value="FIELD",target="Lcom/atsuishio/superbwarfare/init/ModKeyMappings;BREATH:Lnet/minecraft/client/KeyMapping;")),
            require=1,allow=1)
    private static int workshop$breathDefault(int previous){return GLFW.GLFW_KEY_CAPS_LOCK;}
}
