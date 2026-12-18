package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.event.ClientEventHandler;
import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.junran.gunworkshop.WorkshopRecoilOption;
import dev.junran.gunworkshop.WorkshopShot;
import dev.junran.gunworkshop.studio.StudioBalance;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.*;
import org.joml.*;

public final class BalancePlayback extends SimpleJsonResourceReloadListener {
  private static final Gson JSON=new Gson();
  private static final Map<ResourceLocation,StudioBalance> profiles=new HashMap<>();
  public BalancePlayback(){super(JSON,StudioBalance.DIRECTORY);}
  protected void apply(Map<ResourceLocation,JsonElement> entries,ResourceManager resources,ProfilerFiller profiler){
    profiles.clear();
    entries.forEach((id,el)->{try{
      var v=JSON.fromJson(el,StudioBalance.class);
      if(v==null||!v.valid())throw new IllegalArgumentException("invalid pivot or strength");
      profiles.put(id,v);
    }catch(RuntimeException ex){com.mojang.logging.LogUtils.getLogger().warn("Invalid workshop balance {}",id,ex);}});
  }
  public static void pose(PoseStack stack,GeoGunModel model,StudioBalance v,double frame,float aim){
    if(v==null)return;
    float angle=v.degrees(frame,aim);if(angle==0)return;
    var bind=model.getBindGlobalTransform(v.root());var now=model.getGlobalTransform(v.root());
    if(bind==null||now==null||java.lang.Math.abs(bind.determinant())<1e-7f)return;
    var motion=new Matrix4f(now).mul(new Matrix4f(bind).invert());
    var pivot=motion.transformPosition((float)-v.x()/16,(float)v.y()/16,(float)v.z()/16,new Vector3f());
    var axis=motion.transformDirection(1,0,0,new Vector3f());
    if(!pivot.isFinite()||!axis.isFinite()||axis.lengthSquared()<1e-9f)return;
    stack.rotateAround(new Quaternionf().fromAxisAngleDeg(axis.normalize(),angle),pivot.x,pivot.y,pivot.z);
  }
  public static void held(PoseStack pose,GeoGunModel model,ItemStack stack,ItemDisplayContext view,float partial){
    if(!view.firstPerson()||ClientEventHandler.isEditing||profiles.isEmpty())return;
    var profile=profiles.get(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    var level=Minecraft.getInstance().level;
    if(profile==null||level==null||!WorkshopRecoilOption.enabled(level))return;
    long shot=WorkshopShot.time(stack);if(shot==Long.MIN_VALUE)return;
    pose(pose,model,profile,(level.getGameTime()-shot+partial)*3d,ClientEventHandler.aimingProgress(ClientEventHandler.zoomTime));
  }
}
