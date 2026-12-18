package dev.junran.projectiles.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.junran.projectiles.WorkshopSpear;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Project the actual under-rail eye into world space, including the separate first-person lens. */
public final class SpearCable {
    private record Socket(Vec3 offset, int tick, boolean firstPerson) {}
    private static final WeakHashMap<LivingEntity,Socket> sockets = new WeakHashMap<>();
    private static final Matrix4f clipToWorld = new Matrix4f();
    private static final Matrix4f worldToClip = new Matrix4f();
    public static void camera(RenderLevelStageEvent e) {
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY)
            worldToClip.set(e.getProjectionMatrix()).mul(e.getPoseStack().last().pose()).invert(clipToWorld);
    }
    /** Convert a model socket using the lens of the pass which is actually drawing it. */
    public static Vec3 worldPoint(Matrix4f model){
        var p=new Vector4f(0,0,0,1);
        model.transform(p);RenderSystem.getModelViewMatrix().transform(p);RenderSystem.getProjectionMatrix().transform(p);
        clipToWorld.transform(p);if(!Float.isFinite(p.w)||Math.abs(p.w)<1e-5)return null;p.div(p.w);
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().add(p.x,p.y,p.z);
    }
    public static Vector3f localPoint(Matrix4f model,Vec3 world){
        var d=world.subtract(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        var p=new Vector4f((float)d.x,(float)d.y,(float)d.z,1);
        worldToClip.transform(p);
        new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).mul(model).invert().transform(p);
        if(!Float.isFinite(p.w)||Math.abs(p.w)<1e-5)return null;
        return new Vector3f(p.x/p.w,p.y/p.w,p.z/p.w);
    }
    public static void socket(LivingEntity owner, Matrix4f matrix, boolean firstPerson) {
        var mc = Minecraft.getInstance();
        if (owner == null || (owner == mc.player && mc.options.getCameraType().isFirstPerson() != firstPerson)) return;
        var p = new Vector4f(0,-.71f/16,-2.05f/16,1);
        matrix.transform(p);
        RenderSystem.getModelViewMatrix().transform(p);
        RenderSystem.getProjectionMatrix().transform(p);
        clipToWorld.transform(p);
        if (!Float.isFinite(p.w) || Math.abs(p.w) < 1e-5) return;
        p.div(p.w);
        Vec3 world = mc.gameRenderer.getMainCamera().getPosition().add(p.x,p.y,p.z);
        Vec3 offset = world.subtract(owner.position());
        if (offset.lengthSqr() < 12) sockets.put(owner,new Socket(offset,owner.tickCount,firstPerson));
    }
    public static void draw(WorkshopSpear shaft,float partial,PoseStack pose,MultiBufferSource buffers,int light) {
        Player owner=shaft.level().getEntity(shaft.tetherOwner()) instanceof Player p?p:null;
        if(owner==null && !shaft.hasLine())return;
        Vec3 center = shaft.getPosition(partial);
        var rot = WorkshopSpear.modelRotation(net.minecraft.util.Mth.rotLerp(partial,shaft.yRotO,shaft.getYRot()),
                net.minecraft.util.Mth.rotLerp(partial,shaft.xRotO,shaft.getXRot()));
        var tail = new Vector3f(0,0,.65f).rotate(rot);
        Vec3 start = new Vec3(tail.x,tail.y,tail.z);
        Socket socket = sockets.get(owner);
        var mc = Minecraft.getInstance();
        boolean local = owner == mc.player && mc.options.getCameraType().isFirstPerson();
        Vec3 outlet = shaft.hasLine()?shaft.lineEnd():socket != null && owner.tickCount-socket.tick<=2 && socket.firstPerson==local
                ? owner.getPosition(partial).add(socket.offset) : owner.getRopeHoldPosition(partial).add(owner.getViewVector(partial).scale(.35));
        Vec3 delta = outlet.subtract(center).subtract(start);
        double length = delta.length();
        if (length < .06) return;
        double sag = shaft.hasLine()?Math.min(.7,length*.024):Math.min(shaft.isEmbedded() ? .22 : .95,length * (shaft.isEmbedded() ? .023 : .085));
        int segments = net.minecraft.util.Mth.clamp((int)Math.ceil(length*2),8,64);
        Vec3 right = delta.cross(new Vec3(0,1,0)).normalize();
        if (right.lengthSqr()<.1) right = new Vec3(1,0,0);
        Vec3 up = delta.normalize().cross(right).normalize();
        var buffer = buffers.getBuffer(RenderType.leash());
        for (Vec3 across : new Vec3[]{right,up}) {
            vertex(buffer,pose,start.subtract(across.scale(.016)),38,light);
            for (int i=0;i<=segments;i++) {
                double t=i/(double)segments;
                Vec3 p=start.add(delta.scale(t)).add(0,-4*sag*t*(1-t),0);
                int shade=(i%2==0?44:33)+(across==up?6:0);
                vertex(buffer,pose,p.subtract(across.scale(.016)),shade,light);
                vertex(buffer,pose,p.add(across.scale(.016)),shade+5,light);
            }
            vertex(buffer,pose,start.add(delta).add(across.scale(.016)),38,light);
        }
    }
    private static void vertex(VertexConsumer buffer,PoseStack pose,Vec3 p,int shade,int light) {
        buffer.vertex(pose.last().pose(),(float)p.x,(float)p.y,(float)p.z).color(shade,shade+1,shade+5,255).uv2(light).endVertex();
    }
}
