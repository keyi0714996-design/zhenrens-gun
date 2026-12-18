package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.resource.model.GunModelReloadListener;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.Minecraft;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.TreeModelInstance;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.RevolverCylinder;
import dev.junran.gunworkshop.client.StudioMountVisibilityView;
import dev.junran.projectiles.BowAmmoTypes;
import dev.junran.projectiles.BowShaftRules;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.ItemStack;
import java.util.*;

/** One mesh for both animated shafts and the world entity. Skin changes never recolour the bow. */
public final class ArrowPalette implements ResourceManagerReloadListener {
    static final ResourceLocation BASE=ResourceLocation.parse("superbwarfare:textures/bedrock/gun/bocek.png");
    private static final ResourceLocation MODEL=ResourceLocation.parse("superbwarfare:models/bedrock/gun/bocek.geo.json");
    private static final int[] RGB={0,0,0xffc338,0x2bbcac,0xff673a,0x57a5ff,0xcbdcea,0x9bda43,0xc07aff};
    private static final Map<Integer,ResourceLocation> colors=new HashMap<>();
    private static TreeModelInstance flying;
    private static final List<String> HIDDEN=List.of("arrow","arrow2");
    private static int style(ItemStack stack){
        return BowAmmoTypes.style(RevolverCylinder.model(GunData.from(stack).selectedAmmoConsumer()));
    }
    public static ResourceLocation held(ItemStack stack,ResourceLocation source){
        return BowShaftRules.bocek(stack)&&BowAmmoTypes.name(style(stack))!=null?texture(style(stack)):source;
    }
    static ResourceLocation texture(int style){
        var name=BowAmmoTypes.name(style);
        return name==null?BASE:colors.computeIfAbsent(style,ArrowPalette::variant);
    }
    public static GeoGunModel model(){return GunModelReloadListener.INSTANCE.getModel(MODEL);}
    // Tint just the native feather, blade and illuminated UVs, preserving the original alpha and shading.
    private static ResourceLocation variant(int id){
        var mc=Minecraft.getInstance();var resources=mc.getResourceManager();
        try(var file=resources.openAsReader(MODEL);var input=resources.open(BASE)){
            var tree=com.google.gson.JsonParser.parseReader(file).getAsJsonObject().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
            var desc=tree.getAsJsonObject("description");var image=NativeImage.read(input);
            int w=image.getWidth(),h=image.getHeight();double sx=w/desc.get("texture_width").getAsDouble(),sy=h/desc.get("texture_height").getAsDouble();
            var painted=new BitSet(w*h);int rgb=RGB[id];
            for(var node:tree.getAsJsonArray("bones")){
                var b=node.getAsJsonObject();var n=b.get("name").getAsString();
                String parent=b.has("parent")?b.get("parent").getAsString():"";
                if(!b.has("cubes")||!(parent.matches("head2?")||parent.startsWith("arrowBody")&&(n.startsWith("yu")||n.endsWith("_illuminated"))))continue;
                for(var el:b.getAsJsonArray("cubes")){
                    var uv=el.getAsJsonObject().get("uv");if(uv==null||!uv.isJsonObject())continue;
                    for(var side:uv.getAsJsonObject().entrySet()){
                        var face=side.getValue().getAsJsonObject();var xy=face.getAsJsonArray("uv");var size=face.getAsJsonArray("uv_size");if(size==null)continue;
                        double a=xy.get(0).getAsDouble()*sx,b0=xy.get(1).getAsDouble()*sy,c=a+size.get(0).getAsDouble()*sx,d=b0+size.get(1).getAsDouble()*sy;
                        for(int y=Math.max(0,(int)Math.min(b0,d));y<Math.min(h,Math.max(b0,d));y++)for(int x=Math.max(0,(int)Math.min(a,c));x<Math.min(w,Math.max(a,c));x++){
                            if(painted.get(y*w+x))continue;painted.set(y*w+x);int px=image.getPixelRGBA(x,y);if(px>>>24==0)continue;
                            double k=.36+.74*Math.max(px&255,Math.max(px>>8&255,px>>16&255))/255.;
                            int value=px&0xff000000;
                            for(int j=0;j<3;j++)value|=Math.min(255,(int)((rgb>>(16-8*j)&255)*k))<<(8*j);
                            image.setPixelRGBA(x,y,value);
                        }
                    }
                }
            }
            var key=ResourceLocation.parse("junran_projectiles:runtime/bocek/"+BowAmmoTypes.name(id));
            mc.getTextureManager().register(key,new DynamicTexture(image));return key;
        }catch(Exception e){com.mojang.logging.LogUtils.getLogger().warn("Unable to tint Bocek arrow",e);return BASE;}
    }
    @Override public void onResourceManagerReload(ResourceManager resources){
        for(var key:colors.values())if(!key.equals(BASE))Minecraft.getInstance().getTextureManager().release(key);
        colors.clear();flying=null;
    }
    private static void branch(TreeModelInstance tree,String name,PoseStack pose,MultiBufferSource buffers,ResourceLocation skin,int light,int overlay){
        int index=tree.getIndex(name);if(index<0)return;
        tree.baseModel().renderBone(tree,index,pose,buffers.getBuffer(RenderType.entityCutoutNoCull(skin)),light,overlay,1,1,1,1,true);
    }
    static void flight(PoseStack pose,MultiBufferSource buffers,ResourceLocation skin,int light,int overlay){
        var geo=model();if(geo==null||geo.getIndex("arrow")<0)return;
        if(flying==null||flying.baseModel()!=geo.getBaseModel())flying=geo.getBaseModel().createInstance();
        pose.translate(0,-.708/16,0);
        branch(flying,"arrow",pose,buffers,skin,light,overlay);
    }
    public static void draw(ItemStack stack,GeoGunModel geo,PoseStack pose,MultiBufferSource buffers,int light,int overlay,Runnable original){
        if(!BowShaftRules.bocek(stack)||geo.getIndex("arrow")<0||geo.getIndex("root")<0||!geo.getRootBone().visible){original.run();return;}
        int id=style(stack);if(BowAmmoTypes.name(id)==null){original.run();return;}
        StudioMountVisibilityView.draw(geo,HIDDEN,original);
        pose.pushPose();
        try{
            geo.getRootBone().translateAndRotateAndScale(pose);
            for(var n:HIDDEN)branch(geo.getInstance(),n,pose,buffers,texture(id),light,overlay);
        }finally{pose.popPose();}
    }
}
