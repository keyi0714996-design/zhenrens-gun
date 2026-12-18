package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.resource.gun.DefaultGunResource;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.junran.gunworkshop.bridge.PortedFlash;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class PortedFlashView {
    private PortedFlashView(){}
    /** Called inside SBW's accepted shot after the native silencer/attachment/hand checks. */
    public static boolean draw(MultiBufferSource buffers,Matrix4f muzzle,Matrix4f camera,DefaultGunResource resource,
                               float attachmentScale,Object shot,float progress){
        var model=resource.getModel();
        var look=model==null?null:PortedFlash.lookup(model.model);
        if(look==null)return false;
        var tex=camera==null?look.first():look.third();
        if(tex==null)return true;
        float s=resource.flareSize*attachmentScale;
        if(s<=0||!Float.isFinite(s))return true;
        // Keep variation stable across every frame of one shot (including multiple render passes).
        int hash=System.identityHashCode(shot);
        int mixed=hash^(hash>>>16);float seed=((mixed>>>8)&65535)/65536f;
        if(look.strip()){
            int tile=4+Math.floorMod(mixed,14);float half=.45f*s*muzzle.getScale(new Vector3f()).x;
            var face=new Matrix4f().translation(muzzle.getTranslation(new Vector3f()));
            if(camera!=null)face.mul(camera);
            face.rotateZ((float)Math.toRadians(seed*120-60));
            int alpha=(int)(255*Math.min(1,Math.max(0,(1-progress)*10)));
            quad(buffers.getBuffer(RenderType.energySwirl(tex,0,0)),face,half,0,tile/18f,(tile+1)/18f,alpha);
        }else{
            // TaCZ SlotModel is a 16x16, single south face. Its local origin is 0.5/16 behind
            // the flash locator. The smaller energy layer is raised another 0.1 model units.
            // SBW can present just the firing frame at progress=0 and skip past this 50 ms effect
            // on the next render. Sample the opening 25 ms ramp at least at its midpoint.
            float side=.5f*s*Math.min(1,Math.max(.5f,progress*2));
            var plane=new Matrix4f(muzzle).rotateZ((float)(seed*Math.PI*2));
            quad(buffers.getBuffer(RenderType.entityTranslucent(tex)),new Matrix4f(plane).scale(side),
                .5f,-.5f/16,0,1,255);
            quad(buffers.getBuffer(RenderType.energySwirl(tex,1,1)),new Matrix4f(plane).scale(side*.5f).translate(0,.1f,0),
                .5f,-.5f/16,0,1,255);
        }
        return true;
    }
    private static void quad(VertexConsumer out,Matrix4f m,float half,float z,float u0,float u1,int alpha){
        vertex(out,m,-half,-half,z,u0,1,alpha);vertex(out,m,half,-half,z,u1,1,alpha);
        vertex(out,m,half,half,z,u1,0,alpha);vertex(out,m,-half,half,z,u0,0,alpha);
    }
    private static void vertex(VertexConsumer out,Matrix4f m,float x,float y,float z,float u,float v,int alpha){
        out.addVertex(m,x,y,z).setColor(255,255,255,alpha).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY)
           .setLight(LightTexture.FULL_BRIGHT).setNormal(0,0,1);
    }
}
