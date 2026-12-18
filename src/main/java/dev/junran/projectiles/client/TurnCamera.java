package dev.junran.projectiles.client;

import com.alrex.parcool.client.animation.AnimationRegistries;
import com.alrex.parcool.client.animation.system.*;
import com.alrex.parcool.client.animation.system.data.Transform;
import com.alrex.parcool.client.animation.system.event.AnimationUpdateEvent;
import com.alrex.parcool.client.animation.system.registration.ID;
import dev.junran.gunworkshop.WorkshopOptions;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.client.event.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Only loaded by ParCoolEvents. Camera angles are render outputs, never player inputs. */
final class TurnCamera {
    private static AnimationProcessor processor;
    private static Method playing;
    private static int checked=-1;
    private static boolean turning;
    private static final Quaternionf last=new Quaternionf();
    private static float lastTime=-10;
    private static void reset(){
        processor=null;checked=-1;turning=false;lastTime=-10;last.identity();
    }
    static void register(IEventBus bus){
        // ParCool 4 publishes the processor, but not its active clip IDs.
        try{
            playing=AnimationProcessor.class.getDeclaredMethod("isWorking",ID.class);
            if(!playing.trySetAccessible())throw new IllegalAccessException();
        }catch(ReflectiveOperationException|RuntimeException e){
            com.mojang.logging.LogUtils.getLogger().warn("Using native ParCool camera",e);return;
        }
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut e)->reset());
        bus.addListener((AnimationUpdateEvent.Pre e)->{
            if(e.getPlayer()!=Minecraft.getInstance().player)return;
            if(processor!=e.getProcessor()){reset();processor=e.getProcessor();}
        });
        bus.addListener(EventPriority.LOWEST,TurnCamera::camera);
    }
    private static boolean active(){
        if(processor.isIdle()||playing==null)return false;
        var a=AnimationRegistries.get().animations();
        try{
            for(var id:new ID<?>[]{a.DODGE_RIGHT,a.DODGE_FRONT,a.DODGE_BACK,a.BREAKFALL_FORWARD,
                    a.TRICK_JUMP_BACK,a.TRICK_JUMP_FORWARD,a.HANG_DOWN_JUMP_FORWARD,a.HANG_DOWN_JUMP_BACKWARD})
                if((boolean)playing.invoke(processor,id))return true;
        }catch(ReflectiveOperationException e){
            playing=null;com.mojang.logging.LogUtils.getLogger().warn("Using native ParCool camera",e);
        }
        return false;
    }
    private static Quaternionf rotation(float partial){
        // Use the world sample even if the first-person arm layer has zero blend.
        var blend=processor.getTransformation(false,partial);
        if(blend==null)return null;
        var root=blend.transformation().transforms().get(AnimatableModelPart.BODY);
        if(root==null)return null;
        if(!blend.isOverwriting())root=Transform.NO_TRANSFORMATION.morph(root,blend.blendFactor(),true);
        var q=root.rotation();
        return new Quaternionf(q.x(),q.y(),q.z(),q.w()).normalize();
    }
    private static void camera(ViewportEvent.ComputeCameraAngles e){
        var mc=Minecraft.getInstance();var p=mc.player;
        if(processor==null||p==null||processor.getOwner()!=p)return;
        if(!WorkshopOptions.PARKOUR_CAMERA.get()||!mc.options.getCameraType().isFirstPerson()
                ||mc.getCameraEntity()!=p||!p.isAlive()||p.isPassenger()){
            lastTime=-10;checked=-1;return;
        }
        if(e.getCamera()!=mc.gameRenderer.getMainCamera())return;
        if(p.tickCount!=checked){checked=p.tickCount;turning=active();}
        float t=(float)e.getPartialTick(),now=p.tickCount+t;
        var q=turning?rotation(t):null;
        if(q!=null&&q.isFinite()){last.set(q);lastTime=now;}
        else{
            float age=now-lastTime;
            if(age<0||age>=3||Math.abs(last.w)>.99999f)return;
            q=new Quaternionf(last).slerp(new Quaternionf(),age/3);
        }
        float pitch=e.getPitch(),yaw=e.getYaw(),roll=e.getRoll();
        // Replace just the native clip contribution when its own camera track is on.
        var current=PlayerAnimator.get(p).getCurrentTransformation();
        if(current!=null&&current.cameraRotation()!=null){
            var c=current.cameraRotation();
            pitch-=c.x()*Mth.RAD_TO_DEG;yaw-=c.y()*Mth.RAD_TO_DEG;roll-=c.z()*Mth.RAD_TO_DEG;
        }
        var view=new Quaternionf().rotationYXZ(Mth.PI-yaw*Mth.DEG_TO_RAD,-pitch*Mth.DEG_TO_RAD,-roll*Mth.DEG_TO_RAD);
        var angles=view.mul(q).normalize().getEulerAnglesYXZ(new Vector3f());
        if(!angles.isFinite())return;
        e.setPitch(-angles.x*Mth.RAD_TO_DEG);
        e.setYaw(yaw+Mth.wrapDegrees(180-angles.y*Mth.RAD_TO_DEG-yaw));
        e.setRoll(-angles.z*Mth.RAD_TO_DEG);
    }
}
