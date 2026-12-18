package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.junran.gunworkshop.bridge.ImportedLaserPulse;
import dev.junran.gunworkshop.bridge.PackBridge;
import dev.junran.projectiles.client.SpearCable;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Only the visual muzzle is client-side. The other endpoint is fixed by the actual shot. */
public final class ImportedLaserView {
    private record Hand(int actor, boolean offhand) {}
    private record Socket(Vec3 point,org.joml.Vector3f cameraPoint,long tick,boolean firstPerson) {
        Vec3 at(net.minecraft.client.Camera camera){
            if(cameraPoint==null)return point;
            var v=new org.joml.Vector3f(cameraPoint).rotate(camera.rotation());
            return camera.getPosition().add(v.x,v.y,v.z);
        }
    }
    private static final class Active {
        final long volley,born;
        final ArrayList<ImportedLaserPulse> rays=new ArrayList<>();
        Vec3 muzzle;
        Active(ImportedLaserPulse shot,long now){volley=shot.volley();born=now;}
    }
    private static final RenderType LAYER=RenderType.entityTranslucentEmissive(
            new ResourceLocation("junran_projectiles:textures/entity/shaft_white.png"));
    private static final LinkedHashMap<Hand,Socket> sockets=new LinkedHashMap<>();
    private static final LinkedHashMap<Hand,Active> active=new LinkedHashMap<>();
    private static final PoseStack.Pose WORLD=new PoseStack().last();
    private static Level scene;
    private ImportedLaserView() {}

    private static void switchLevel(Level level){
        if(scene!=level){scene=level;active.clear();sockets.clear();}
    }

    public static void capture(LivingEntity owner,ItemStack stack,GeoGunModel model,PoseStack pose,ItemDisplayContext view) {
        if(owner==null || PackBridge.laser(stack)==null) return;
        var mc=Minecraft.getInstance();
        boolean first=view.firstPerson();
        if(owner==mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson()!=first)return;
        var bone=model.getGlobalTransform("laser_beam");
        if(bone==null)bone=model.getGlobalTransform("muzzle_pos");
        if(bone==null)bone=model.getGlobalTransform("muzzle_flash");
        if(bone==null)bone=model.getGlobalTransform("flare");
        if(bone==null)return;
        var world=SpearCable.worldPoint(new Matrix4f(pose.last().pose()).mul(bone));
        if(world==null||!(world.distanceToSqr(owner.getEyePosition())<16))return;
        switchLevel(owner.level());
        boolean left=view==ItemDisplayContext.FIRST_PERSON_LEFT_HAND||view==ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        var camera=mc.gameRenderer.getMainCamera();
        var relative=world.subtract(camera.getPosition());
        var cameraPoint=first?new org.joml.Vector3f((float)relative.x,(float)relative.y,(float)relative.z)
                .rotate(new org.joml.Quaternionf(camera.rotation()).conjugate()):null;
        sockets.put(new Hand(owner.getId(),left!=(owner.getMainArm()==HumanoidArm.LEFT)),
                new Socket(world,cameraPoint,owner.level().getGameTime(),first));
    }

    public static void receive(Level level,ImportedLaserPulse shot) {
        switchLevel(level);
        var hand=new Hand(shot.shooter(),shot.offhand());
        var group=active.get(hand);
        if(group!=null&&group.volley>shot.volley())return;
        if(group==null||group.volley!=shot.volley()){
            if(group==null&&active.size()>=256)active.remove(active.keySet().iterator().next());
            group=new Active(shot,level.getGameTime());
            active.put(hand,group);
        }
        if(group.rays.size()<64)group.rays.add(shot);
    }

    public static void render(RenderLevelStageEvent e) {
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || CrematorPlume.shadow())return;
        var mc=Minecraft.getInstance();
        switchLevel(mc.level);
        if(scene==null||active.isEmpty())return;
        long tick=scene.getGameTime();
        active.values().removeIf(a->a.rays.isEmpty()||tick-a.born>=a.rays.get(0).duration());
        sockets.values().removeIf(s->tick-s.tick>3);
        if(active.isEmpty())return;
        var camera=e.getCamera().getPosition();
        var buffers=mc.renderBuffers().bufferSource();
        var vertices=buffers.getBuffer(LAYER);
        for(var entry:active.entrySet()){
            var a=entry.getValue();var first=a.rays.get(0);
            var socket=sockets.get(entry.getKey());
            var viewer=mc.getCameraEntity();
            boolean ownFirst=viewer instanceof LivingEntity actor&&actor.getId()==first.shooter()&&mc.options.getCameraType().isFirstPerson();
            Vec3 liveEnd=null,liveMuzzle=null;
            if(ownFirst&&socket!=null&&socket.firstPerson&&a.rays.size()==1&&viewer instanceof LivingEntity user){
                var weapon=first.offhand()?user.getOffhandItem():user.getMainHandItem();
                var spec=PackBridge.laser(weapon);
                if(spec!=null&&spec.heat()!=null&&spec.scatter()==null){
                    var data=com.atsuishio.superbwarfare.data.gun.GunData.from(weapon);
                    if(data.selectedFireModeInfo().mode==com.atsuishio.superbwarfare.data.gun.FireMode.AUTO){
                        liveMuzzle=socket.at(e.getCamera());
                        double range=net.minecraft.util.Mth.clamp(data.get(com.atsuishio.superbwarfare.data.gun.GunProp.VELOCITY),8,300);
                        var forward=e.getCamera().getLookVector();
                        var limit=camera.add(new Vec3(forward.x,forward.y,forward.z).scale(range));
                        var block=scene.clip(new net.minecraft.world.level.ClipContext(camera,limit,net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,user));
                        liveEnd=block.getLocation();
                        var mob=net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(scene,user,camera,liveEnd,
                                new net.minecraft.world.phys.AABB(camera,liveEnd).inflate(.25),x->x.isAlive()&&x.isPickable()&&!x.isSpectator());
                        if(mob!=null)liveEnd=mob.getLocation();
                    }
                }
            }
            if(liveMuzzle==null&&a.muzzle==null){
                var ray=first.end().subtract(first.start());
                if(socket!=null&&socket.firstPerson==ownFirst&&socket.point.distanceToSqr(first.start())<9
                        &&first.end().subtract(socket.point).dot(ray)>0)a.muzzle=socket.at(e.getCamera());
                else if(ownFirst)continue; // wait for the real first-person muzzle, never the eye-relative fallback
                else a.muzzle=first.start();
            }
            for(var shot:a.rays){
                var muzzle=liveMuzzle==null?a.muzzle:liveMuzzle;
                var end=liveEnd==null?shot.end():liveEnd;
                var axis=end.subtract(muzzle).normalize();
                if(axis.lengthSqr()<.5 || liveEnd==null&&axis.dot(shot.end().subtract(shot.start()))<=0)continue;
                if(liveEnd!=null&&axis.dot(end.subtract(camera))<=0)continue;
                // Use one constant-width camera-facing strip. Endpoints stay fixed for the
                // entire pulse; moving the muzzle is allowed only for the next volley.
                var across=axis.cross(camera.subtract(muzzle)).normalize();
                if(across.lengthSqr()<.5)across=axis.cross(new Vec3(0,1,0)).normalize();
                if(across.lengthSqr()<.5)across=axis.cross(new Vec3(1,0,0)).normalize();
                var from=muzzle.subtract(camera);var to=end.subtract(camera);
                float width=a.rays.size()>1?Math.min(shot.width(),.013f):shot.width();
                strip(vertices,WORLD,from,to,across.scale(width),0x80000000|shot.color());
                strip(vertices,WORLD,from,to,across.scale(width*.32),0xfffff5d4);
            }
        }
        buffers.endBatch(LAYER);
    }

    private static void strip(VertexConsumer out,PoseStack.Pose pose,Vec3 a,Vec3 b,Vec3 v,int color){
        vertex(out,pose,a.subtract(v),0,0,color);vertex(out,pose,a.add(v),1,0,color);
        vertex(out,pose,b.add(v),1,1,color);vertex(out,pose,b.subtract(v),0,1,color);
    }
    private static void vertex(VertexConsumer out,PoseStack.Pose pose,Vec3 p,float u,float v,int color){
        out.vertex(pose.pose(),(float)p.x,(float)p.y,(float)p.z).color(color).uv(u,v)
            .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(pose.normal(),0,1,0).endVertex();
    }
}
