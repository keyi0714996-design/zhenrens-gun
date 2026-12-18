package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.model.attachment.BedrockAttachmentModel;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.TreeModelInstance;
import dev.junran.gunworkshop.WorkshopStock;
import dev.junran.gunworkshop.studio.StudioStock.Travel;
import java.util.*;
import net.minecraft.Util;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

/** The same local movement drives native geometry, author preview and shoulder contact. */
public final class StockExtensionView {
  private record Key(UUID gun,Travel spec){}
  private record Blend(float from,float to,long start){
    float sample(long now,long period){if(period<=0)return to;float t=net.minecraft.util.Mth.clamp((now-start)/(float)period,0,1);return from+(to-from)*t*t*(3-2*t);}
  }
  private static final Map<Key,Blend> BLENDS=new LinkedHashMap<>(24,.75f,true);
  private StockExtensionView(){}

  public static float phase(ItemStack stack,Travel spec){
    var data=GunData.from(stack);float target=spec.fraction(WorkshopStock.stage(data,spec));
    var uuid=data.getUuid();if(uuid==null||spec.frames()==0)return target;
    var key=new Key(uuid,spec);long time=Util.getMillis(),period=50L*spec.frames();
    var blend=BLENDS.get(key);if(blend==null)blend=new Blend(target,target,time);
    if(blend.to!=target)blend=new Blend(blend.sample(time,period),target,time);
    BLENDS.put(key,blend);if(BLENDS.size()>256)BLENDS.remove(BLENDS.keySet().iterator().next());
    return blend.sample(time,period);
  }
  public static Shift shift(TreeModelInstance tree,Travel spec,float phase){
    int index=tree.getIndex(spec.group());if(index<0)return new Shift(null,0,0,0);
    var bone=tree.getBone(index);if(bone==null)return new Shift(null,0,0,0);
    var saved=new Shift(bone,bone.x,bone.y,bone.z);bone.x+=spec.x()*phase;bone.y+=spec.y()*phase;bone.z+=spec.z()*phase;return saved;
  }
  public record Shift(BoneState bone,float x,float y,float z) implements AutoCloseable {
    @Override public void close(){if(bone!=null){bone.x=x;bone.y=y;bone.z=z;}}
  }
  public static Matrix4f padDelta(BedrockAttachmentModel model,Travel spec,float phase){
    var bind=model.getBindGlobalTransform(spec.pad());if(bind==null)return new Matrix4f();
    try(var ignored=shift(model.getInstance$superbwarfare(),spec,phase)){
      var moved=model.getGlobalTransform(spec.pad());return moved==null?new Matrix4f():new Matrix4f(moved).mul(new Matrix4f(bind).invert());
    }
  }
}
