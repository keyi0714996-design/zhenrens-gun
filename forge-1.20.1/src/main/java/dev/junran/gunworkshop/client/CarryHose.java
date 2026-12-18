package dev.junran.gunworkshop.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.projectiles.client.PlayerArmRig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Cosmetic, two fixed fittings. Integrate in world axes, near a double-precision origin. */
final class CarryHose {
    private static final int N=19;
    private static final float LENGTH=1.90f, R=.038f, DT=1f/60;
    private final Vector3f[] p=points(),old=points(),local=points();
    private final Vector3f d=new Vector3f(),v=new Vector3f();
    private final List<Bar> bars=new ArrayList<>();
    private final List<AABB> blocks=new ArrayList<>();
    private Vec3 origin;
    private double clock;
    private int blockTick;
    private int steps;
    private double walkingSurface;
    private static Vector3f[] points(){var r=new Vector3f[N];for(int i=0;i<N;i++)r[i]=new Vector3f();return r;}
    private record Bar(Vector3f a,Vector3f axis,float radius,float invSpan,int from,int to){}
    private void bar(Vector3f a,Vector3f b,float radius,int from,int to){
        var axis=b.sub(a,new Vector3f());bars.add(new Bar(a,axis,radius,1/Math.max(1e-7f,axis.lengthSquared()),from,to));
    }
    private static Vector3f pos(Matrix4f matrix,float x,float y,float z){return matrix.transformPosition(new Vector3f(x,y,z));}
    private static Matrix4f part(Matrix4f m,ModelPart part){var stack=new PoseStack();part.translateAndRotate(stack);return new Matrix4f(m).mul(stack.last().pose());}
    private Vector3f relative(Vec3 w){return w.subtract(origin).toVector3f();}
    Vector3f[] update(LivingEntity owner,PlayerModel<?> model,Matrix4f root,Matrix4f pack,Vector3f a,Vector3f b,
                      Matrix4f gun,Vector3f barrelTip,float partial){
        var world=owner.getPosition(partial);if(!root.isFinite()||Math.abs(root.determinant())<.005f)return null;
        double now=((double)owner.tickCount+partial)/20.;
        boolean reset=origin==null||origin.distanceToSqr(world)>256||now-clock>.45||now<clock-.06;
        if(reset){origin=owner.position();blockTick=Integer.MIN_VALUE;}
        var base=new Matrix4f().translation(relative(world)).mul(root);
        var packWorld=new Matrix4f(base).mul(pack);
        var start=packWorld.transformPosition(a,new Vector3f());var end=base.transformPosition(b,new Vector3f());
        var outside=packWorld.transformDirection(new Vector3f(Math.copySign(.98f,a.x),-.21f,0)).normalize();
        var exit=base.transformDirection(gun.transformDirection(new Vector3f(.59f,-.77f,.25f))).normalize();
        float segment=Math.max(LENGTH/(N-1),start.distance(end)/(N-3));
        var guideA=new Vector3f(start).fma(segment,outside);var guideB=new Vector3f(end).fma(segment,exit);
        var down=new Vector3f(0,-1,0);
        bars.clear();
        var torso=part(base,model.body);
        bar(pos(torso,0,.01f,0),pos(torso,0,.72f,0),.28f,2,N-3);
        for(float side:new float[]{-.14f,.14f})
            bar(pos(packWorld,side,0,-.10f),pos(packWorld,side,.29f,-.10f),.205f,2,N-3);
        var rig=((PlayerArmRig.Holder)model).workshop$arms();
        for(boolean l:new boolean[]{true,false}){
            var leg=part(base,l?model.leftLeg:model.rightLeg);
            bar(pos(leg,0,.04f,0),pos(leg,0,.67f,0),.152f,2,N-3);
            if(rig!=null && rig.joint(l)!=null){
                var j=rig.joint(l);
                var sh=base.transformPosition(new Vector3f(j.shoulder()).div(16));
                var el=base.transformPosition(new Vector3f(j.elbow()).div(16));
                var hand=base.transformPosition(new Vector3f(j.palm()).div(16));
                bar(sh,el,.162f,2,N-3);bar(el,hand,.145f,2,N-3);
            }
        }
        var mesh=new Matrix4f(base).mul(gun);
        bar(pos(mesh,0,0,0),mesh.transformPosition(barrelTip,new Vector3f()),.114f,2,N-4);
        if(blockTick!=owner.tickCount){
            blockTick=owner.tickCount;blocks.clear();
            var area=new AABB(world,world).inflate(2.75);
            for(var shape:owner.level().getBlockCollisions(owner,area))
                for(var box:shape.toAabbs())blocks.add(box.move(-origin.x,-origin.y,-origin.z).inflate(R));
        }
        walkingSurface=owner.onGround()?world.y-origin.y+R+.08:Double.NEGATIVE_INFINITY;
        support(guideA);support(guideB);
        if(reset){
            for(int i=0;i<N;i++){float t=(float)i/(N-1),bow=4*t*(1-t);
                p[i].set(start).lerp(end,t).fma(.43f*bow,outside).fma(.60f*bow,down);old[i].set(p[i]);}
            clock=now;
        }
        p[0].set(start);p[1].set(guideA);p[N-2].set(guideB);p[N-1].set(end);
        int count=reset?0:net.minecraft.util.Mth.clamp((int)((now-clock+1e-8)/DT),0,18);
        // Rendering twice in the same tick updates pins without adding a second gravity impulse.
        for(int sub=0;sub<Math.max(1,count);sub++){
            if(count>0){for(int i=2;i<N-2;i++){v.set(p[i]).sub(old[i]).mul(.965f);old[i].set(p[i]);p[i].add(v).add(0,-9.8f*DT*DT,0);}
                steps++;clock+=DT;}
            for(int k=0;k<(reset?40:9);k++){
                for(int n=1;n<N-2;n++){
                    int i=(k&1)==0?n:N-2-n;
                    d.set(p[i+1]).sub(p[i]);float len=d.length();if(len<1e-5)continue;
                    float w=(len-segment)/len;boolean pinA=i==1,pinB=i+1==N-2;
                    if(!pinA)p[i].fma(pinB?w:w*.5f,d);
                    if(!pinB)p[i+1].fma(pinA?-w:-w*.5f,d);
                }
                for(int i=2;i<N-2;i++)collide(p[i],i,outside);
            }
        }
        var inverse=packWorld.invert();
        for(int i=0;i<N;i++)inverse.transformPosition(p[i],local[i]);
        return local;
    }
    private void collide(Vector3f point,int i,Vector3f outside){
        for(var bar:bars){if(i<bar.from||i>bar.to)continue;
            d.set(point).sub(bar.a);float t=net.minecraft.util.Mth.clamp(d.dot(bar.axis)*bar.invSpan,0,1);
            d.fma(-t,bar.axis);float n=d.lengthSquared();
            if(n<bar.radius*bar.radius){
                if(n<1e-9f)point.fma(bar.radius,outside);
                else point.fma(bar.radius/(float)Math.sqrt(n)-1,d);
            }
        }
        for(var b:blocks){
            if(point.x<=b.minX||point.x>=b.maxX||point.y<=b.minY||point.y>=b.maxY||point.z<=b.minZ||point.z>=b.maxZ)continue;
            double m=Math.min(Math.min(point.x-b.minX,b.maxX-point.x),Math.min(Math.min(point.y-b.minY,b.maxY-point.y),Math.min(point.z-b.minZ,b.maxZ-point.z)));
            if(m==b.maxY-point.y)point.y=(float)b.maxY;else if(m==point.y-b.minY)point.y=(float)b.minY;
            else if(m==point.x-b.minX)point.x=(float)b.minX;else if(m==b.maxX-point.x)point.x=(float)b.maxX;
            else if(m==point.z-b.minZ)point.z=(float)b.minZ;else point.z=(float)b.maxZ;
        }
        support(point);
    }
    private void support(Vector3f p){
        // At a seam between floor blocks, projection to the nearest side can
        // otherwise leave a resting node on the underside of the stage.
        for(var b:blocks)if(b.maxY<=walkingSurface&&p.y<b.maxY&&p.y>b.minY-.10&&
                p.x>b.minX&&p.x<b.maxX&&p.z>b.minZ&&p.z<b.maxZ)p.y=(float)b.maxY;
    }
}
