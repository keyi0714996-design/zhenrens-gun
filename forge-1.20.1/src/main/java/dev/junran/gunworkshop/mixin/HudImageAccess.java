package dev.junran.gunworkshop.mixin;
import com.sighs.apricityui.render.ImageDrawer;
import com.sighs.apricityui.spi.TextureKey;
import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
@Mixin(value=ImageDrawer.class,remap=false)
public interface HudImageAccess {
    @Invoker("innerBlit") static void workshop$draw(PoseStack pose,TextureKey key,float x,float y,float w,float h,float u,float v,float du,float dv,int tw,int th,boolean linear,boolean overlay){throw new AssertionError();}
}
