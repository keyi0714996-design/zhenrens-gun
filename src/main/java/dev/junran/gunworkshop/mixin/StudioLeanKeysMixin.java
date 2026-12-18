package dev.junran.gunworkshop.mixin;
import dev.junran.gunworkshop.client.StudioLean;
import net.minecraft.client.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(KeyboardHandler.class)
abstract class StudioLeanKeysMixin {
  @Inject(method="keyPress",at=@At("HEAD"),cancellable=true)
  private void workshop$chord(long window,int key,int scan,int action,int mods,CallbackInfo ci){var m=Minecraft.getInstance();if(window==m.getWindow().getWindow()&&StudioLean.input(m,key,action,mods))ci.cancel();}
}
