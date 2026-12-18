package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.resource.gun.GunResource;
import com.atsuishio.superbwarfare.resource.model.GunModelReloadListener;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.TreeModelInstance;
import dev.junran.gunworkshop.DualPistols;
import dev.junran.gunworkshop.bridge.PackBridge;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** A camera-mounted display has its own bind instance. It never inherits a hand pose or mirror. */
final class SmartFrame {
    static boolean detached(GeoGunModel m){
        var hud=m.getBone("hud_root");var plane=m.getBone("hud_illuminated");
        return hud!=null && plane!=null && plane.parentIndex()==hud.index() && m.getIndex("left_hud")>=0 && m.getIndex("right_hud")>=0 && m.getIndex("camera")>=0;
    }
    private static GeoGunModel last;
    private static TreeModelInstance clean;
    static void draw(GuiGraphics gui,LivingEntity p){
        if(!draw(gui,p.getMainHandItem())&&DualPistols.paired(p))draw(gui,p.getOffhandItem());
    }
    private static boolean draw(GuiGraphics gui,ItemStack stack){
        if(PackBridge.smartCone(stack)<=0)return false;
        var res=GunResource.compute(stack).getModel();if(res.model==null||res.texture==null)return false;
        var model=GunModelReloadListener.INSTANCE.getModel(res.model);if(model==null||!detached(model))return false;
        if(last!=model){last=model;clean=model.getBaseModel().createInstance();}
        var plane=model.getBindGlobalTransform("hud_illuminated");var camera=model.getBindGlobalTransform("camera");
        float depth=Math.abs(camera.m32()-plane.m32());if(depth<.001f)return false;
        float scale=gui.guiHeight()/(2*depth*(float)Math.tan(Math.toRadians(35)));
        var pose=gui.pose();pose.pushPose();try{
            pose.translate(gui.guiWidth()*.5f,gui.guiHeight()*.5f,10);pose.scale(scale,-scale,1);
            pose.translate(-plane.m30(),-plane.m31(),-plane.m32());
            var out=gui.bufferSource().getBuffer(RenderType.textSeeThrough(res.texture));
            clean.renderSingleBonePass(pose,model.getIndex("hud_root"),out,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,1,1,1,1,true,false);
            gui.flush();
        }finally{pose.popPose();}return true;
    }
}
