package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.github.mcmodderanchor.simplebedrockmodel.v1.client.handler.FirstPersonRenderHandler;
import com.github.mcmodderanchor.simplebedrockmodel.v1.client.renderer.IFPGeoItemRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.ShieldReloadPose;
import dev.junran.gunworkshop.GunHandling;
import dev.junran.projectiles.client.CylinderReloadPose;
import dev.junran.projectiles.client.ShieldCarry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Pose a shield and the opposing gun in one first-person camera pass, in metres. */
public final class ShieldFirstPerson {
    private ShieldFirstPerson(){}
    private static Pair live;
    private static final class Pair {
        final InteractionHand gunHand;final HumanoidArm gunArm;final Matrix4f base;
        final ShieldReloadPose.Frame reload;final Vector3f palm;final float partial;
        Pair(LocalPlayer p,InteractionHand h,PoseStack pose,float t,Vector3f grip){
            gunHand=h==InteractionHand.MAIN_HAND?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
            gunArm=ShieldCarry.arm(p,gunHand);base=new Matrix4f(pose.last().pose());partial=t;
            reload=dev.junran.projectiles.client.ParkourBridge.slideRig(p)?null:ShieldReloadPose.sample(p,t);palm=new Vector3f(grip);
        }
    }
    public static InteractionHand animationHand(){return live==null?null:live.gunHand;}
    public static boolean inPair(){return live!=null;}
    public static Vector3f gun(LocalPlayer p,InteractionHand shield,PoseStack pose,MultiBufferSource buffers,int light,float partial,Vector3f grip){
        var old=live;var pair=new Pair(p,shield,pose,partial,grip);
        var stack=p.getItemInHand(pair.gunHand);
        var ext=IClientItemExtensions.of(stack).getCustomRenderer();
        if(!(ext instanceof IFPGeoItemRenderer renderer))return grip;
        var animation=FirstPersonRenderHandler.getActiveAnimationInstance(pair.gunHand);
        // A freshly equipped gun can have no sampled pose for a frame. Its unposed art has
        // its arm locators above the camera; wait for this gun's native idle/equip sample.
        if(animation==null || animation.currentItem()==null || !ItemStack.isSameItem(stack,animation.currentItem()) || animation.getCachedPose()==null)return grip;
        pose.pushPose();live=pair;
        try{
            if(pair.gunArm==HumanoidArm.LEFT)pose.scale(-1,1,1);
            // Withdraw the visible arm before switching to the viewport-only pass.
            float guard=dev.junran.projectiles.client.ParkourBridge.slideRig(p)?0:pair.reload==null?ShieldCarry.guard(p,shield,partial):pair.reload.viewGuard();
            float hide=smooth(guard,.24f,.96f);
            pose.translate(.19f*hide,-.64f*hide,0);
            if(GunHandling.poseFamily(stack)!=GunHandling.SIDEARM){
                // Move the prop and its one visible arm together, in mirrored camera space.
                pose.translate(.29f*guard,-.035f*guard,0);
            }
            // Authoring and the physical screen mirror stay independent from the hand
            // whose animation SBM ticks. GeoGunRenderer.handForContext supplies gunHand.
            // Our manual draw bypasses SBM's RenderHandEvent. Its native afterRender consumes the
            // shot queue only if this physical hand already has a captured render transform.
            renderer.updateParticleEmitterTransforms(FirstPersonRenderHandler.getParticleSystem(),pose,pair.gunHand);
            renderer.renderFirstPerson(p,stack,ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,pose,buffers,light,partial);
            return pair.palm;
        }finally{
            live=old;pose.popPose();
        }
    }
    private static float smooth(float t,float a,float b){
        float f=Mth.clamp((t-a)/(b-a),0,1);return f*f*(3-2*f);
    }
    public static void alignLoading(ItemStack gun,GeoGunModel model,PoseStack pose){
        var f=live;if(f==null || f.reload==null || f.reload.work()<=0)return;
        var data=GunData.from(gun);
        var a=model.getGlobalTransform("lefthand_pos");
        var stripHand=CylinderReloadPose.firstStripHand(gun,model,f.partial,a);
        if(stripHand!=null)a=stripHand;
        var level=Minecraft.getInstance().level;
        var strip=level==null?null:dev.junran.gunworkshop.AmmoStrip.motion(gun,level.getGameTime(),f.partial);
        if(!data.reloading() && strip==null)return;
        float phase=Mth.clamp(dev.junran.gunworkshop.client.ReloadViewClock.progress(Minecraft.getInstance().player,data,f.partial),0,1);
        float nativeWeight;
        if(strip!=null)nativeWeight=smooth(strip.age(),1,8)*(1-smooth(strip.age(),28,37));
        else if(data.reload.stage()>0)nativeWeight=CylinderReloadPose.contactWeight(gun,f.partial,phase);
        else nativeWeight=smooth(phase,.015f,.22f)*(1-smooth(phase,.75f,.985f));
        float weight=f.reload.work()*nativeWeight;
        if(weight<=0)return;
        var gunToCamera=new Matrix4f(f.base).invert().mul(pose.last().pose());
        int side=f.gunArm==HumanoidArm.LEFT?1:-1;
        // Frame the RECEIVER, not the hand that disappears below the belt in the native
        // unshielded clip. Following that hand with the whole pistol threw the pistol
        // into the opposite upper corner halfway through the M1911 reload.
        var main=dev.junran.projectiles.client.CommonGunPose.pistolPalm(model,gun);
        if(main==null)main=model.getGlobalTransform("righthand_pos");
        if(main==null)return;
        var receiver=gunToCamera.transformPosition(main.transformPosition(new Vector3f(-4.12f/16,11.85f/16,-.30f/16)));
        if(!receiver.isFinite())return;
        var magazine=model.getBone("magazine_pos");
        boolean exchange=strip==null && data.reload.stage()==0 && magazine!=null && magazine.parentIndex()>=0;
        var target=exchange && GunHandling.poseFamily(gun)==GunHandling.SIDEARM
                ?new Vector3f(-side*.12f,-.115f,-.59f):new Vector3f(-side*.045f,-.065f,-.55f);
        var offset=target.sub(receiver).mul(.86f*weight);
        var gunLocal=new Matrix4f(gunToCamera).invert().transformDirection(new Vector3f(offset));
        pose.translate(gunLocal.x,gunLocal.y,gunLocal.z);
        gunToCamera.translate(gunLocal);
        if(exchange){
            var palm=PistolMagazineExchange.sample(data,model,gunToCamera,side,phase,f.reload.work());
            if(palm!=null)f.palm.lerp(palm,PistolMagazineExchange.contact());
        }else if(a!=null){
            var fingers=gunToCamera.transformPosition(a.transformPosition(new Vector3f(5.5f/16,10.6f/16,-.55f/16)));
            var near=new Vector3f(-side*.045f,-.065f,-.55f);
            var span=new Vector3f(fingers).sub(near);float length=span.length();
            if(length>.22f)span.mul((.22f+.06f*(float)Math.tanh((length-.22f)/.06f))/length);
            f.palm.lerp(near.add(span).add(side*.07f,-.012f,-.014f),weight);
        }
    }
    /** Render just the arm mesh, with a neutral pivot. Vanilla renderHand calls setupAnim
     * again and retains yaw/roll from held items, which breaks a fixed palm contact. */
    public static void skin(AbstractClientPlayer p,HumanoidArm side,PoseStack pose,MultiBufferSource buffers,int light){
        var mc=Minecraft.getInstance();
        if(p.isInvisible() || !(mc.getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer r))return;
        var model=r.getModel();boolean left=side==HumanoidArm.LEFT;var texture=p.getSkinTextureLocation();
        drawPart(left?model.leftArm:model.rightArm,left,pose,buffers.getBuffer(RenderType.entitySolid(texture)),light);
        if(p.isModelPartShown(left?PlayerModelPart.LEFT_SLEEVE:PlayerModelPart.RIGHT_SLEEVE))
            drawPart(left?model.leftSleeve:model.rightSleeve,left,pose,buffers.getBuffer(RenderType.entityTranslucent(texture)),light);
    }
    private static void drawPart(ModelPart part,boolean left,PoseStack pose,com.mojang.blaze3d.vertex.VertexConsumer vc,int light){
        var before=part.storePose();float sx=part.xScale,sy=part.yScale,sz=part.zScale;boolean show=part.visible,skip=part.skipDraw;
        try{part.setPos(left?5:-5,2,0);part.setRotation(0,0,0);part.xScale=part.yScale=part.zScale=1;part.visible=true;part.skipDraw=false;
            part.render(pose,vc,light,OverlayTexture.NO_OVERLAY);
        }finally{part.loadPose(before);part.xScale=sx;part.yScale=sy;part.zScale=sz;part.visible=show;part.skipDraw=skip;}
    }
    public static boolean nativeArm(LocalPlayer p,HumanoidArm authored,PoseStack pose,MultiBufferSource buffers,int light){
        if(live==null)return false;
        // The ledge pass uses the ordinary gun sockets, including the native player pivot.
        if(dev.junran.projectiles.client.ParkourBridge.climbHand(p)==live.gunHand)return false;
        var slide=dev.junran.projectiles.client.ParkourBridge.slideHand(p);
        // Both items still render at their normal sockets. Only the operating hand draws skin.
        if(slide!=null&&live.gunHand!=slide)return true;
        boolean helper=slide==null&&authored==HumanoidArm.LEFT && (dev.junran.gunworkshop.PairReload.loadingHand(p)==live.gunHand
                || GunHandling.soloOffhand(p) && GunData.from(p.getOffhandItem()).reloading());
        if(authored==HumanoidArm.RIGHT || helper){
            pose.pushPose();
            try{
                // Undo the reflection inside the skin only: the left arm has the opposite
                // pivot and its own sleeve artwork. The socket itself is already mirrored.
                if(live.gunArm==HumanoidArm.LEFT)pose.scale(-1,1,1);
                skin(p,helper?live.gunArm.getOpposite():live.gunArm,pose,buffers,light);
            }finally{pose.popPose();}
        }
        return true;
    }
}
