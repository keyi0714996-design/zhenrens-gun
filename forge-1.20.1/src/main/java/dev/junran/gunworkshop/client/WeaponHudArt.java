package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.RenderHelper;
import com.atsuishio.superbwarfare.client.overlay.ammo.AmmoBarHud;
import com.atsuishio.superbwarfare.data.gun.*;
import com.atsuishio.superbwarfare.event.ClientEventHandler;
import com.google.gson.*;
import dev.junran.gunworkshop.studio.StudioHud;
import dev.junran.gunworkshop.studio.StudioHud.*;
import dev.junran.gunworkshop.studio.StudioReticle;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.player.Player;

public final class WeaponHudArt extends SimpleJsonResourceReloadListener {
  public record State(String name,String loaded,String reserve,String ammoName,String mode,int rounds,int capacity,boolean reload,boolean aim){}
  public record Texture(ResourceLocation id,int w,int h){}
  record Art(Layout layout,Map<String,Texture> textures){}
  public static final String ICON=":icon";
  static Map<ResourceLocation,Art> library=Map.of();
  public WeaponHudArt(){super(new Gson(),StudioHud.DIR);}
  protected void apply(Map<ResourceLocation,JsonElement> raw,ResourceManager manager,ProfilerFiller profiler){
    var next=new HashMap<ResourceLocation,Art>();var gson=new Gson();var shared=new HashMap<ResourceLocation,Texture>();
    raw.forEach((id,el)->{try{var l=gson.fromJson(el,Layout.class);l.validate();var keys=new HashMap<String,String>();for(String key:l.images())keys.put(key,StudioHud.art(key));if(l.icon())keys.put(ICON,StudioHud.icon(id.getPath()));
      var textures=new HashMap<String,Texture>();for(var e:keys.entrySet()){var loc=id.withPath(e.getValue());var tex=shared.get(loc);if(tex==null){try(var in=manager.open(loc)){int[] size=StudioReticle.dimensions(in.readNBytes(196609));tex=new Texture(loc,size[0],size[1]);}shared.put(loc,tex);}textures.put(e.getKey(),tex);}
      next.put(id,new Art(l,Map.copyOf(textures)));
    }catch(Exception ex){com.mojang.logging.LogUtils.getLogger().warn("Invalid weapon HUD {}",id,ex);}});library=Map.copyOf(next);
  }
  /** Called at SBW's eligible ammo panel draw, once with each hand's actual stack. */
  public static boolean drawHeld(GuiGraphics g,GunData gun,Player p,boolean left){
    var art=library.get(BuiltInRegistries.ITEM.getKey(gun.stack.getItem()));if(art==null||art.layout.mode==Mode.NATIVE)return false;
    if(art.layout.visible()&&!Minecraft.getInstance().options.hideGui&&Minecraft.getInstance().screen==null&&!p.isSpectator()){
      var original=(PairHudScope)(Object)AmmoBarHud.INSTANCE;
      var state=new State(gun.stack.getHoverName().getString(),original.workshop$ammo(gun,p),original.workshop$reserve(gun,p),gun.selectedAmmoConsumer().getDisplayName(),gun.selectedFireModeInfo().name,gun.ammo.get(),gun.get(GunProp.MAGAZINE),gun.reloading(),ClientEventHandler.zoomTime>.8);
      draw(g,art.layout,state,art.textures,g.guiWidth(),g.guiHeight(),left);
    }
    return art.layout.mode!=Mode.EXTRA;
  }
  public static void draw(GuiGraphics g,Layout l,State s,Map<String,Texture> art,int width,int height,boolean left){
    for(var v:l.layers){if(v.alpha==0||!v.when.test(s.rounds,s.capacity,s.reload,s.aim))continue;
      int x=v.px(width,left),y=v.py(height),w=v.w,h=v.h,color=v.alpha<<24|Integer.parseInt(v.color,16);
      switch(v.kind){
        case PANEL->g.fill(x,y,x+w,y+h,color);
        case METER->{g.fill(x,y,x+w,y+h,(v.alpha/3)<<24|Integer.parseInt(v.color,16));int fill=(int)Math.round(w*net.minecraft.util.Mth.clamp(s.rounds/(double)Math.max(1,s.capacity),0,1));if(fill>0)g.fill(left?x+w-fill:x,y,left?x+w:x+fill,y+h,color);}
        case IMAGE,ICON->{var tex=art.get(v.kind==Kind.ICON?ICON:v.image);if(tex==null)continue;float k=Math.min(w/(float)tex.w,h/(float)tex.h),iw=k*tex.w,ih=k*tex.h;var pose=g.pose();pose.pushPose();
          try{pose.translate(x+w*.5,y+h*.5,0);if(left&&v.kind==Kind.ICON)pose.scale(-1,1,1);g.flush();RenderHelper.INSTANCE.blit(pose,tex.id,-iw*.5f,-ih*.5f,iw,ih,color,0);}finally{pose.popPose();}}
        default->{String value=switch(v.kind){case AMMO->s.loaded;case RESERVE->s.reserve;case CAPACITY->""+s.capacity;case NAME->s.name;case AMMO_NAME->s.ammoName;case MODE->s.mode;default->v.text;};
          var font=Minecraft.getInstance().font;if(value==null||value.isEmpty())continue;float k=Math.min(h/(float)font.lineHeight,w/(float)Math.max(1,font.width(value)));var pose=g.pose();pose.pushPose();try{
            pose.translate(x+(w-font.width(value)*k)/2,y+(h-font.lineHeight*k)/2,0);pose.scale(k,k,1);
            // Font.draw treats alpha 0..3 as opaque; invisible and nearly transparent text must stay so.
            if(v.alpha>=4)g.drawString(font,value,0,0,color,false);
          }finally{pose.popPose();}}
      }
    }
  }
}
