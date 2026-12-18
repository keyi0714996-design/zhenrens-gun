package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.resource.model.ProjectileModelReloadListener;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.BakedBedrockModel;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import dev.junran.gunworkshop.bridge.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

public final class ImportedBulletRenderer extends EntityRenderer<ImportedBullet> {
    private static final ResourceLocation STREAK=new ResourceLocation("junran_gun_workshop:textures/entity/kinetic_streak.png");
    private final ResourceLocation model, texture;
    private BakedBedrockModel baked; private BakedModelInstance instance;
    public ImportedBulletRenderer(EntityRendererProvider.Context ctx, PackBridge.BulletAsset a) {
        super(ctx);
        model=a==null||a.model().isEmpty()?null:new ResourceLocation(a.model());
        texture=model==null?STREAK:new ResourceLocation(a.texture());
    }
    public ResourceLocation getTextureLocation(ImportedBullet b) { return texture; }
    @Override public void render(ImportedBullet b,float yaw,float pt,PoseStack pose,MultiBufferSource buffers,int light) {
        var v=b.getDeltaMovement();
        if(v.lengthSqr()<1e-8)return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees((float)Math.toDegrees(Math.atan2(v.x,v.z))));
        pose.mulPose(Axis.XP.rotationDegrees((float)-Math.toDegrees(Math.atan2(v.y,v.horizontalDistance()))));
        if(model!=null){
            var src=ProjectileModelReloadListener.INSTANCE.getModel(model);
            if(src!=null){
                if(src!=baked){baked=src;instance=src.createInstance();}
                pose.pushPose();pose.mulPose(Axis.YP.rotationDegrees(180));
                instance.renderToBuffer(pose,buffers.getBuffer(RenderType.entityTranslucent(texture)),light,OverlayTexture.NO_OVERLAY,1,1,1,1);
                pose.popPose();
            }
        }
        int color=b.tracerColor();
        var owner=b.getOwner();
        if(color>=0 && owner!=null){
            double distance=b.getPosition(pt).distanceTo(owner.getEyePosition(pt));
            if(distance>2 || b.tickCount>=5){
                float length=(float)Math.min(v.length()*.85,distance*.8);
                float width=(float)(.005*Math.max(1,distance/3.5));
                var out=buffers.getBuffer(RenderType.entityTranslucentEmissive(STREAK));
                for(int i=0;i<2;i++){
                    var mat=pose.last();
                    vertex(out,mat,-width,0,0,0,color); vertex(out,mat,width,0,1,0,color);
                    vertex(out,mat,width,-length,1,1,color); vertex(out,mat,-width,-length,0,1,color);
                    pose.mulPose(Axis.ZP.rotationDegrees(90));
                }
            }
        }
        pose.popPose();
    }
    private static void vertex(VertexConsumer out,PoseStack.Pose mat,float x,float z,float u,float v,int rgb){
        out.vertex(mat.pose(),x,0,z).color(0xff000000|rgb).uv(u,v).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(mat.normal(),0,1,0).endVertex();
    }
}
