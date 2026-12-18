package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.RenderHelper;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.event.ClientEventHandler;
import com.google.gson.*;
import dev.junran.gunworkshop.studio.StudioReticle;
import dev.junran.gunworkshop.studio.StudioReticle.*;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;

public final class ReticleArt extends SimpleJsonResourceReloadListener {
  public record Texture(ResourceLocation id,int w,int h){}
  record Art(Layout layout,Map<String,Texture> textures){}
  private static final Gson JSON=new Gson();
  private static final Map<ResourceLocation,Art> definitions=new HashMap<>();
  public ReticleArt(){super(JSON,StudioReticle.DIR);}
  protected void apply(Map<ResourceLocation,JsonElement> data,ResourceManager rm,ProfilerFiller profiler){
    definitions.clear();var cache=new HashMap<ResourceLocation,Texture>();
    data.forEach((id,raw)->{try{
      var layout=JSON.fromJson(raw,Layout.class);layout.validate();var textures=new HashMap<String,Texture>();
      for(String key:layout.images()){
        var path=ResourceLocation.fromNamespaceAndPath(id.getNamespace(),StudioReticle.texture(key));
        var tex=cache.get(path);if(tex==null){try(var in=rm.open(path)){int[] size=StudioReticle.dimensions(in.readNBytes(196609));tex=new Texture(path,size[0],size[1]);cache.put(path,tex);}}
        textures.put(key,tex);
      }
      definitions.put(id,new Art(layout,Map.copyOf(textures)));
    }catch(Exception ex){com.mojang.logging.LogUtils.getLogger().warn("Ignoring invalid workshop reticle {}",id,ex);}});
  }
  public static void nativePreview(GuiGraphics g,boolean ads,double spread){
    // Unmodified native workshop exports use DefaultGunResource.hideCrosshairWhenZoom=true.
    if(ads)return;
    var at=ResourceLocation.parse("superbwarfare:textures/overlay/crosshair/point.png");
    g.flush();RenderHelper.INSTANCE.blit(g.pose(),at,-8,-8,16,16,-1,0);
    com.atsuishio.superbwarfare.client.overlay.CrossHairOverlay.INSTANCE.normalCrossHair(g,0,0,spread,0,0);
  }
  static boolean custom(ItemStack s){
    if(!Minecraft.getInstance().options.getCameraType().isFirstPerson())return false;
    var art=definitions.get(BuiltInRegistries.ITEM.getKey(s.getItem()));
    return art!=null&&(ClientEventHandler.zoomTime>.8?art.layout.aim:art.layout.hip).mode!=Mode.NATIVE;
  }
  public static boolean held(GuiGraphics g,ItemStack s,int width,int height,float dx,float dy,double spread){
    var mc=Minecraft.getInstance();if(mc.options.getCameraType()!=CameraType.FIRST_PERSON)return false;
    var art=definitions.get(BuiltInRegistries.ITEM.getKey(s.getItem()));if(art==null)return false;
    var page=ClientEventHandler.zoomTime>.8?art.layout.aim:art.layout.hip;
    if(page.mode==Mode.NATIVE)return false;
    if(page.mode==Mode.CUSTOM&&!mc.options.hideGui){var data=GunData.from(s);
      draw(g,page,Math.round(width*.5f+dx),Math.round(height*.5f+dy),data.ammo.get(),data.reloading(),spread,art.textures);}
    return true;
  }
  public static void draw(GuiGraphics g,Page p,int cx,int cy,int ammo,boolean reload,double spread,Map<String,Texture> textures){
    for(var l:p.layers){if(!l.when.matches(ammo,reload)||l.alpha==0)continue;
      var color=l.alpha<<24|Integer.parseInt(l.color,16);int x=cx+l.x,y=cy+l.y,n=l.size,lo=n/2;
      switch(l.shape){
        case DOT -> g.fill(x-lo,y-lo,x-lo+n,y-lo+n,color);
        case CROSS -> {int gap=2+(l.spread?(int)Math.round(Math.clamp(spread,0,16)*2.8):0);
          g.fill(x-gap-n,y,x-gap,y+1,color);g.fill(x+gap+1,y,x+gap+n+1,y+1,color);
          g.fill(x,y-gap-n,x+1,y-gap,color);g.fill(x,y+gap+1,x+1,y+gap+n+1,color);}
        case RING -> {int hi=(n-1)/2;double mid=(hi-lo)*.5,r=n*.5,inner=Math.max(0,r-1);
          for(int j=-lo;j<=hi;j++){double yy=(j-mid)*(j-mid);
            int outer=(int)Math.ceil(Math.sqrt(Math.max(0,r*r-yy))+mid)-1;
            int right=Math.min(hi,outer),left=(int)(2*mid)-right;
            int hole=(int)Math.ceil(Math.sqrt(Math.max(0,inner*inner-yy))+mid)-1;
            if(yy>=inner*inner||hole<mid)g.fill(x+left,y+j,x+right+1,y+j+1,color);
            else {g.fill(x+left,y+j,x+(int)(2*mid)-hole,y+j+1,color);g.fill(x+hole+1,y+j,x+right+1,y+j+1,color);}
          }}
        case COUNT -> {var font=Minecraft.getInstance().font;var text=Integer.toString(ammo);var pose=g.pose();
          pose.pushPose();try{pose.translate(x,y,0);float k=n/(float)font.lineHeight;pose.scale(k,k,1);g.drawString(font,text,-font.width(text)/2,-font.lineHeight/2,color,false);}finally{pose.popPose();}}
        case IMAGE -> {var tex=textures.get(l.image);if(tex!=null){float k=(float)n/Math.max(tex.w,tex.h),w=tex.w*k,h=tex.h*k;
          g.flush();RenderHelper.INSTANCE.blit(g.pose(),tex.id,x-w*.5f,y-h*.5f,w,h,color,0);}}
      }
    }
  }
}
