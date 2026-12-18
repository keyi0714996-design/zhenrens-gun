package dev.junran.gunworkshop.client;

import com.google.gson.*;
import com.atsuishio.superbwarfare.resource.gun.DefaultGunResource;
import dev.junran.gunworkshop.studio.StudioEffectArt;
import dev.junran.gunworkshop.studio.StudioEffectArt.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;
import org.joml.Matrix4f;
import java.util.*;

public final class WeaponMuzzleArt extends SimpleJsonResourceReloadListener {
  record Art(Layout spec,ResourceLocation flashTexture,ResourceLocation smokeEffect){}
  static Map<String,Art> library=Map.of();static Set<ResourceLocation> smokeIds=Set.of();public static boolean authoredSmoke(ResourceLocation id){return smokeIds.contains(id);} public WeaponMuzzleArt(){super(new Gson(),StudioEffectArt.DIR);}
  protected void apply(Map<ResourceLocation,JsonElement> all,ResourceManager manager,ProfilerFiller ignored){var out=new HashMap<String,Art>();all.forEach((id,json)->{try{var spec=new Gson().fromJson(json,Layout.class);spec.validate();for(var c:List.of(spec.flash,spec.smoke))if(c.mode==Mode.CUSTOM&&manager.getResource(id.withPath(StudioEffectArt.art(c.image))).isEmpty())throw new java.io.IOException("没有打包效果图："+c.image);
    out.put(id.toString(),new Art(spec,id.withPath(StudioEffectArt.art(spec.flash.image)),id.withPath(StudioEffectArt.emitter(id.getPath()))));}catch(Exception ex){com.mojang.logging.LogUtils.getLogger().warn("Invalid muzzle art {}",id,ex);}});library=Map.copyOf(out);var ids=new HashSet<ResourceLocation>();for(var a:out.values())if(a.spec.smoke.mode==Mode.CUSTOM)ids.add(a.smokeEffect);smokeIds=Set.copyOf(ids);}
  static Art find(DefaultGunResource r){String id=r.getId();return id==null?null:library.get(id);}
  public static boolean draw(MultiBufferSource b,Matrix4f m,Matrix4f camera,DefaultGunResource r,float scale,float time){var a=find(r);return a!=null&&flash(b,m,a.spec.flash,a.flashTexture,camera==null,scale,time);}
  public static boolean flash(MultiBufferSource b,Matrix4f muzzle,Channel c,ResourceLocation tex,boolean first,float scale,float progress){if(c.mode==Mode.INHERIT)return false;if(c.mode==Mode.OFF||!c.view.shows(first))return true;int frame=c.frame(progress*c.life),rows=(c.frames+c.columns-1)/c.columns;float u=(frame%c.columns)/(float)c.columns,v=(frame/c.columns)/(float)rows,du=1f/c.columns,dv=1f/rows;
    float h=(float)c.size*scale*.5f,w=h*(c.width/(float)c.columns)/(c.height/(float)rows);var out=b.getBuffer(RenderType.entityTranslucentEmissive(tex));int alpha=(int)Math.round(255*c.opacity);for(int i=0;i<4;i++){boolean right=i==1||i==2,top=i>=2;out.addVertex(muzzle,right?w:-w,top?h:-h,0).setColor(255,255,255,alpha).setUv(right?u+du:u,top?v:v+dv).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0,0,1);}return true;}
}
