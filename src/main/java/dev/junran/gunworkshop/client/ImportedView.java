package dev.junran.gunworkshop.client;
import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.client.renderer.gun.GeoGunRenderer;
import com.atsuishio.superbwarfare.event.ClientEventHandler;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.bridge.PackBridge;
import net.minecraft.world.item.ItemStack;
import org.joml.*;
/** Align authored sight geometry within the actual hand render, including reflected offhand passes. */
public final class ImportedView {
    private static final String[] BODY={"gun_body","gun","root"};
    public static Vector3f correction(Matrix4f view,Matrix4f projection,Vector3f anchor){
        var eye=view.transformPosition(new Vector3f(anchor));if(eye.z>=-.005f)return null;
        var clip=projection.transformProject(new Vector3f(eye));if(!clip.isFinite())return null;
        return new Matrix4f(view).invert().transformDirection(new Vector3f(clip.x*eye.z/projection.m00(),clip.y*eye.z/projection.m11(),0));
    }
    public static void align(PoseStack pose,ItemStack stack,GeoGunModel model,GeoGunRenderer.ScopeRenderData scope,boolean pair){
        var projection=RenderSystem.getProjectionMatrix();var view=new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
        if(PackBridge.smartCone(stack)>0&&SmartFrame.detached(model)){
            model.getBone("hud_root").visible=false; // Its exact geometry is drawn once by the GUI.
            return;
        }
        float weight=ClientEventHandler.aimingProgress(ClientEventHandler.zoomTime);if(pair||weight<=0||com.atsuishio.superbwarfare.data.gun.GunData.from(stack).reloading())return;
        Matrix4f aperture=null;
        if(scope!=null){
            var a=scope.getModel().getGlobalTransform(scope.getScopeMode().viewBone());
            if(a==null)a=scope.getModel().getGlobalTransform("scope_view");
            if(a==null)a=scope.getModel().getGlobalTransform("ocular");
            if(a!=null)aperture=new Matrix4f(scope.getSlotTransform()).mul(a);
        }
        if(aperture==null){
            var iron=model.getBindGlobalTransform("iron_view");if(iron==null)return;
            aperture=new Matrix4f(iron);
            // TaCZ places the camera locators on an independent branch. Transfer the
            // authored line into the rendered body's frame instead of aiming the empty locator.
            for(String node:BODY){
                var rest=model.getBindGlobalTransform(node);var live=model.getGlobalTransform(node);
                if(rest==null||live==null||java.lang.Math.abs(rest.determinant())<1e-6f)continue;
                var delta=new Matrix4f(live).mul(new Matrix4f(rest).invert());
                if(!delta.isFinite()||java.lang.Math.abs(delta.determinant()-1f)>.02f)continue;
                aperture=delta.mul(iron);break;
            }
            aperture.translate(0,0,-.7f);
        }
        var d=correction(view,projection,aperture.getTranslation(new Vector3f()));if(d!=null)pose.translate(d.x*weight,d.y*weight,d.z*weight);
    }
}
