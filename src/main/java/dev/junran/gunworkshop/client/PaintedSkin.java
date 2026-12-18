package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.data.gun_skin.GunSkinInfo;
import com.mojang.blaze3d.platform.NativeImage;
import dev.junran.gunworkshop.GunPaint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.ItemStack;
import java.util.LinkedHashMap;
import java.util.UUID;

public final class PaintedSkin {
    private record SkinKey(UUID art,ResourceLocation base){}
    private static final LinkedHashMap<SkinKey,GunSkinInfo> cache=new LinkedHashMap<>(8,.75f,true);
    public static final ResourceManagerReloadListener RELOAD=manager->{
        var textures=Minecraft.getInstance().getTextureManager();
        cache.values().forEach(s->textures.release(s.getTexture()));
        cache.clear();
    };
    static NativeImage read(ResourceLocation path) throws java.io.IOException {
        try(var stream=Minecraft.getInstance().getResourceManager().open(path)){return NativeImage.read(stream);}
    }
    static ResourceLocation mask(ResourceLocation base) {
        return base.withPath(base.getPath().replace(".png","_paint_mask.png"));
    }
    public static GunSkinInfo resolve(ItemStack stack,GunSkinInfo preset) {
        if(preset==null || !GunPaint.SKIN.equals(preset.getId()))return preset;
        var data=stack.get(DataComponents.CUSTOM_DATA);
        if(data==null || !data.getUnsafe().hasUUID(GunPaint.REV))return preset;
        var key=new SkinKey(data.getUnsafe().getUUID(GunPaint.REV),preset.getTexture());
        if(cache.containsKey(key))return cache.get(key);
        java.awt.image.BufferedImage paint;
        try{paint=PaintLibrary.readArt(stack);}catch(java.io.IOException ex){return preset;}
        if(paint==null)return preset;
        var manager=Minecraft.getInstance().getTextureManager();
        try(var stencil=read(mask(preset.getTexture()))) {
            var pixels=read(preset.getTexture());
            int w=pixels.getWidth(),h=pixels.getHeight();
            if(w!=stencil.getWidth() || h!=stencil.getHeight()){pixels.close();return preset;}
            for(int y=0;y<h;y++)for(int x=0;x<w;x++) {
                if((stencil.getPixelRGBA(x,y)&0xffffff)==0)continue;
                int color=paint.getRGB(x*paint.getWidth()/w,y*paint.getHeight()/h),a=color>>>24;
                if(a==0)continue;
                int src=pixels.getPixelRGBA(x,y),result=src&0xff000000;
                // Modulate pigment with the original pixel lighting to retain facet highlights.
                int light=Math.min(255,88+((src&255)*3+(src>>8&255)*6+(src>>16&255))/10);
                for(int c=0;c<3;c++){
                    int old=(src>>8*c)&255,ink=(color>>(16-c*8)&255)*light/205;
                    result|=((old*(255-a)+Math.min(255,ink)*a)/255)<<(8*c);
                }
                pixels.setPixelRGBA(x,y,result);
            }
            var id=ResourceLocation.fromNamespaceAndPath("junran_gun_workshop","paint/"+key.art()+"/"+key.base().getNamespace()+"/"+key.base().getPath());
            manager.register(id,new DynamicTexture(pixels));
            var skin=new GunSkinInfo(preset.getId(),preset.getName(),"",id,null,preset.getPriority());
            cache.put(key,skin);
            if(cache.size()>4)manager.release(cache.remove(cache.keySet().iterator().next()).getTexture());
            return skin;
        } catch(java.io.IOException error){return preset;}
    }
}
