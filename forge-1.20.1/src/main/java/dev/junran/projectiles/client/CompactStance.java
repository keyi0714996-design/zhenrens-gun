package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Size once in bind space. The visible back of a compact mesh may have no stock bone at all. */
record CompactStance(GripSurface.Hull box, float rear, float scale) {
    private static final TagKey<Item> MICRO=TagKey.create(Registries.ITEM,
            new ResourceLocation("junran_gun_workshop","handling/micro_smg"));
    static boolean micro(ItemStack stack){
        return stack.is(MICRO)&&!dev.junran.gunworkshop.GunHandling.prefersTwo(stack)&&WorldPoseSize.single(stack,true);
    }
    private record Motion(HumanoidArm arm,int slot,float age,float carry,float hip) {}
    private static final java.util.Map<LivingEntity,Motion> motion=new java.util.WeakHashMap<>();
    private static final java.util.Map<GeoGunModel,GripSurface.Hull[]> sections=new java.util.WeakHashMap<>();
    static void forget(LivingEntity actor){motion.remove(actor);}

    // Only an explicit carry request can lower an idle actor. The visual clock
    // still drives the optional one-hand clip, never the base two-hand pose.
    static float carry(LivingEntity actor,HumanoidArm arm,boolean continuous,float age,
                       boolean aiming,boolean active,float sinceShot){
        int slot=actor instanceof net.minecraft.world.entity.player.Player p?p.getInventory().selected:-1;
        var old=continuous?motion.get(actor):null;
        if(old!=null&&(old.arm!=arm||old.slot!=slot))old=null;
        boolean stowed=dev.junran.gunworkshop.CompactCarry.visible(actor) && !aiming && !active;
        float dt=old==null?0:net.minecraft.util.Mth.clamp(age-old.age,0,5);
        float v=old==null?(stowed?1:0):WorldHoldLayers.approach(old.carry,stowed,dt);
        // Going straight from carry to raised must never release the second hand.
        boolean release=!aiming && (active || sinceShot>=0 && sinceShot<14);
        float hip=old==null?(release?1:0):net.minecraft.util.Mth.approach(old.hip,release?1:0,dt*.17f);
        motion.put(actor,new Motion(arm,slot,age,v,hip));
        return WorldHoldLayers.smooth(v);
    }
    static float hip(LivingEntity actor){
        var state=motion.get(actor);
        return state==null?0:WorldHoldLayers.smooth(state.hip);
    }
    static CompactStance fit(GripSurface.Hull box, ModelGrip.Pair hands, float axis, float length, boolean pair) {
        if(box==null)return null;
        float rear=axis>0?box.min().z:box.max().z;
        var d=new Vector3f(box.max()).sub(box.min());
        float span=Math.max(d.z,Math.max(d.x,d.y));
        if(!(span>.001f))return null;
        float pixels=length>0?Math.min(17.75f,length):16.75f;
        float size=pixels/span;
        // The support hand must remain reachable when the rear clears a chestplate.
        size=Math.min(size,10.20f/Math.max(.01f,Math.abs(hands.support().surface().z-rear)));
        // Bound the rear-hand offset too: it can be the limiting contact when the torso turns.
        size=Math.min(size,(pair?5.30f:5.55f)/Math.max(.01f,Math.abs(hands.main().surface().z-rear)));
        // Two palms share one mesh. Keep that extra space throughout the whole clip.
        if(!pair)size=Math.min(size*1.20f,18.5f/span);
        return new CompactStance(box,rear,size/16);
    }

    void place(Matrix4f at, Vector3f grip, Vector3f pocket) {
        var anchor=new Vector3f(grip.x,grip.y,rear);
        var delta=new Vector3f(pocket).div(16).sub(at.transformPosition(anchor));
        at.translateLocal(delta.x,delta.y,delta.z);
    }

    void raise(Matrix4f at,PlayerModel<?> model,Matrix4f view,int sign,float weight,Vector3f offset){
        var head=model.head;
        var turn=new Quaternionf().rotationZYX(head.zRot,head.yRot,head.xRot);
        var eye=new Vector3f(sign*2,-3.5f,-4).rotate(turn).add(head.x,head.y,head.z);
        var optic=view==null?new Matrix4f(at):new Matrix4f(at).mul(view);
        var line=optic.transformDirection(new Vector3f(0,0,1)).normalize();
        var point=optic.getTranslation(new Vector3f());
        if(view==null){
            var top=new Vector3f(box.min()).lerp(box.max(),.5f);
            top.y=at.m11()>0?box.min().y:box.max().y;
            at.transformPosition(top,point);
        }
        var shift=eye.add(offset).sub(point.mul(16));
        shift.fma(-shift.dot(line),line).mul(weight/16);
        at.translateLocal(shift.x,shift.y,shift.z);
    }

    // The support function of the transformed box, in player pixels. Projecting the
    // half-extents (not the diagonal) also works when armor, head and prop turn separately.
    private record Bounds(Vector3f center, Vector3f half, org.joml.Matrix3f axes) {
        float radius(Vector3f plane) {
            return axes.transform(plane,new Vector3f()).absolute().dot(half);
        }
        float gap(Bounds other,Vector3f plane){
            return radius(plane)+other.radius(plane)+plane.dot(other.center)-plane.dot(center);
        }
        static Bounds part(net.minecraft.client.model.geom.ModelPart p,float y,float w,float h,float d){
            var q=new Quaternionf().rotationZYX(p.zRot,p.yRot,p.xRot);
            return new Bounds(new Vector3f(0,y,0).rotate(q).add(p.x,p.y,p.z),new Vector3f(w,h,d),
                    new org.joml.Matrix3f().set(q).transpose());
        }
        Vector3f axis(int i,float sign){return axes.getRow(i,new Vector3f()).mul(sign);}
        static Bounds item(GripSurface.Hull box,Matrix4f at){
            var mid=new Vector3f(box.min()).lerp(box.max(),.5f);
            return new Bounds(at.transformPosition(new Vector3f(mid)).mul(16),new Vector3f(box.max()).sub(mid).mul(16),
                    new org.joml.Matrix3f(at).transpose());
        }
    }
    // Legacy single-hand poses tuck into the waist. Round only the lower front
    // corner of the head; don't apply the two-hand chest solver to that pose.
    static Vector3f clearFreeArmPose(GripSurface.Hull box,LivingEntity actor,PlayerModel<?> model,Matrix4f at,float transition){
        if(box==null)return new Vector3f();
        var prop=Bounds.item(box,at);
        float h=actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty()?4.57f:5.08f;
        var head=Bounds.part(model.head,-4,h,h,h);
        var front=head.axis(2,-1);
        float gap=prop.gap(head,head.axis(1,1));
        float weight=WorldHoldLayers.smooth(net.minecraft.util.Mth.clamp(1+gap/1.5f,0,1));
        var offset=front.mul(transition*weight*Math.max(0,prop.gap(head,front)));
        at.translateLocal(offset.x/16,offset.y/16,offset.z/16);
        return offset;
    }
    private static void reach(Vector3f delta,Vector3f target,Vector3f root,float radius,Vector3f temp){
        float length=temp.set(target).add(delta).sub(root).length();
        if(length>radius)delta.fma(radius/length-1,temp);
    }
    // A small clavicle excursion covers the last fraction of a pixel without stretching a forearm.
    static void follow(Vector3f root,Vector3f target,float scale){
        var dir=new Vector3f(target).sub(root);
        float length=dir.length(),reach=(PlayerArmRig.UPPER+PlayerArmRig.ELBOW_TO_GRIP)*scale+.48f;
        if(length>reach)root.fma(Math.min(1.45f,length-reach)/length,dir);
    }
    static Vector3f clear(GripSurface.Hull box,LivingEntity actor,PlayerModel<?> model,Matrix4f at,
                          Vector3f palm,Vector3f root,Vector3f support,Vector3f other,int lane){
        return clear(box,actor,model,at,palm,root,support,other,lane,0);
    }
    static Vector3f clear(GripSurface.Hull box,LivingEntity actor,PlayerModel<?> model,Matrix4f at,
                          Vector3f palm,Vector3f root,Vector3f support,Vector3f other,int lane,float lift){
        return clear(box,actor,model,at,palm,root,support,other,lane,lift,-1);
    }
    static Vector3f clear(GripSurface.Hull box,LivingEntity actor,PlayerModel<?> model,Matrix4f at,
                          Vector3f palm,Vector3f root,Vector3f support,Vector3f other,int lane,float lift,float carry){
        return clear(box,actor,model,at,palm,root,support,other,lane,lift,carry,null,0);
    }
    static Vector3f clear(GripSurface.Hull box,LivingEntity actor,PlayerModel<?> model,Matrix4f at,
                          Vector3f palm,Vector3f root,Vector3f support,Vector3f other,int lane,float lift,float carry,
                          GeoGunModel geo,float chestWeight){
        if(box==null)return new Vector3f();
        var prop=Bounds.item(box,at);
        float pad=actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty()?.33f:1.08f;
        float hat=actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty()?4.57f:5.08f;
        var chest=Bounds.part(model.body,6,4+pad,6+pad,2+pad);
        var head=Bounds.part(model.head,-4,hat,hat,hat);
        var face=new Vector3f(0,0,-1).rotateY(model.head.yRot);
        boolean cradle=lane==0 && support!=null;
        var front=cradle?prop.axis(2,1).normalize():face;
        if(cradle && front.dot(face)<0)front.negate();
        var brow=cradle?head.axis(2,-1):face;
        var side=new Vector3f(lane,0,0).rotateY(model.head.yRot);
        // During the sweep, alternating a diagonal chest correction with a forward
        // helmet correction walks the mesh sideways on every solver iteration.
        // Use one depth axis for both constraints, rotating it only as the prop rises.
        float settle=lift*lift*(3-2*lift);
        if(cradle && lift>0)face.lerp(front,settle).normalize();
        var normal=chest.axis(2,-1);
        var down=head.axis(1,1);
        float bodyFront=prop.gap(chest,face),bodyNormal=prop.gap(chest,normal);
        if(cradle && chestWeight>0 && geo!=null){
            // Transform the chest plane once, then project each local section onto it.
            // Keep the full head guard and solve the two wrist positions together.
            var n=new org.joml.Matrix3f(at).transpose().transform(normal,new Vector3f()).mul(16);
            float first=Float.POSITIVE_INFINITY;
            for(var slice:sections.computeIfAbsent(geo,g->GripSurface.bodySections(g,box))){
                var a=slice.min();var b=slice.max();
                first=Math.min(first,n.x*(n.x<0?b.x:a.x)+n.y*(n.y<0?b.y:a.y)+n.z*(n.z<0?b.z:a.z));
            }
            if(Float.isFinite(first)){
                float gap=chest.radius(normal)+normal.dot(chest.center)-normal.dot(at.getTranslation(new Vector3f()))*16-first;
                bodyNormal=net.minecraft.util.Mth.lerp(chestWeight,bodyNormal,gap);
            }
        }
        float headFront=prop.gap(head,face),headDown=prop.gap(head,down);
        float rearGap=cradle?prop.gap(head,front):0,browGap=cradle?prop.gap(head,brow):0;
        float bodySide=prop.gap(chest,side),headSide=prop.gap(head,side);
        float centerLine=prop.radius(side)-side.dot(prop.center)+.14f;
        if(lane!=0 && carry>=0){
            // Follow the outside corner in view space. Clear the side plane before
            // releasing the front plane, in both directions of the same animation.
            // A shortest-axis switch here used to teleport the wrists at mid-lift.
            float across=WorldHoldLayers.smooth(Math.min(1,carry/.46f));
            float back=WorldHoldLayers.smooth(Math.max(0,(carry-.46f)/.54f));
            float outside=Math.max(bodySide,headSide);
            float depth=Math.max(bodyFront,headFront);
            var offset=side.mul(Math.max(0,Math.max(centerLine,across*outside)))
                    .fma(Math.max(0,depth)*(1-back),face);
            at.translateLocal(offset.x/16,offset.y/16,offset.z/16);
            return offset;
        }
        float toward=normal.dot(face);
        var delta=new Vector3f();var temp=new Vector3f();var old=new Vector3f();
        for(int i=0;i<12;i++){
            old.set(delta);
            if(settle<1){
                if(support!=null)reach(delta,support,other,12.5f,temp);
                reach(delta,palm,root,12.4f,temp);
                if(settle>0)delta.lerp(old,settle);
            }
            if(lane!=0)delta.fma(Math.max(0,centerLine-side.dot(delta)),side);
            float body=bodyFront-face.dot(delta);
            if(toward>.35f)body=Math.min(body,(bodyNormal-normal.dot(delta))/toward);
            if(lift>0 && toward>.38f){
                float contact=(bodyNormal-normal.dot(delta))/toward;
                delta.fma(net.minecraft.util.Mth.lerp(settle,Math.max(0,body),contact),face);
            }else if(lane!=0 && bodySide-side.dot(delta)<body)delta.fma(Math.max(0,bodySide-side.dot(delta)),side);
            else delta.fma(Math.max(0,body),face);
            float forward=headFront-face.dot(delta),lower=headDown-down.dot(delta),out=headSide-side.dot(delta);
            if(cradle){
                // Round the lower front corner of the helmet before the lift.
                // Either box's face suffices; use the shorter forward projection.
                // Evaluate the ramp at the uncorrected depth so solver iterations
                // cannot accumulate a partial correction into a full step.
                if(front.dot(face)>.25f)forward=Math.min(forward,(rearGap-front.dot(delta))/front.dot(face));
                if(brow.dot(face)>.25f)forward=Math.min(forward,(browGap-brow.dot(delta))/brow.dot(face));
                float depth=face.dot(delta);
                float gap=lower+down.dot(face)*depth;
                float travel=depth+forward;
                float near=gap+Math.max(0,-down.dot(face)*travel);
                float t=net.minecraft.util.Mth.clamp(1+near/3.2f,0,1);
                delta.fma(Math.max(0,Math.min(forward,travel*t*t*(3-2*t)-depth)),face);
            }else if(forward>0 && lower>0 && (lane==0||out>0)){
                if(lane!=0 && out<forward)delta.fma(out,side);
                else if(lane==0 && down.y>.6f)delta.y+=lower/down.y;
                else delta.fma(forward,face);
            }
            if(delta.distanceSquared(old)<.000001f)break;
        }
        at.translateLocal(delta.x/16,delta.y/16,delta.z/16);
        return delta;
    }
}
