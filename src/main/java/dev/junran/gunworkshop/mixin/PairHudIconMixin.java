package dev.junran.gunworkshop.mixin;
import com.sighs.apricityui.element.Texture;
import com.sighs.apricityui.render.ImageDrawer;
import com.sighs.apricityui.spi.TextureKey;
import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
@Mixin(value=Texture.class,remap=false)
abstract class PairHudIconMixin {
    @Redirect(method="drawTexture",at=@At(value="INVOKE",target="Lcom/sighs/apricityui/render/ImageDrawer;draw(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/sighs/apricityui/spi/TextureKey;FFFFZ)V"))
    private void workshop$gunIcon(PoseStack pose,TextureKey key,float x,float y,float w,float h,boolean linear){
        if(((Texture)(Object)this).hasAttribute("data-workshop-mirror"))HudImageAccess.workshop$draw(pose,key,x,y,w,h,1,0,-1,1,1,1,linear,true);
        else ImageDrawer.draw(pose,key,x,y,w,h,linear);
    }
}
