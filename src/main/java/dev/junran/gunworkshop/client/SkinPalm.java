package dev.junran.gunworkshop.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.joml.Vector3f;

/** Samples the palm used by the runtime and the optional editor. */
public final class SkinPalm {
  private SkinPalm() {}
  // Inspect the same skin cube that PlayerRenderer.renderHand renders. The contact is the centre
  // of its last two model pixels. Root transforms include the player's slim/standard arm offset.
  public static Vector3f palm(boolean left)throws IOException{
    var mc=Minecraft.getInstance();if(mc.player==null)throw new IOException("需要游戏内玩家皮肤");var renderer=(PlayerRenderer)(Object)mc.getEntityRenderDispatcher().getRenderer(mc.player);var arm=left?renderer.getModel().leftArm:renderer.getModel().rightArm;
    Vector3f[] result={null};StudioPreviewSkin.neutral(arm,()->{arm.visit(new PoseStack(),(pose,path,i,c)->{if(path.isEmpty()&&i==0){float x=(c.minX+c.maxX)/32f,y=(c.maxY-Math.min(1f,(c.maxY-c.minY)/2))/16f,z=(c.minZ+c.maxZ)/32f;result[0]=pose.pose().transformPosition(new Vector3f(x,y,z));}});return null;});
    if(result[0]==null||!result[0].isFinite())throw new IOException("皮肤没有可用于校准的手臂几何");return result[0];
  }
}
