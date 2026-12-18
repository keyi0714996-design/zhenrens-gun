package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.data.gun.GunData;
import dev.junran.gunworkshop.WorkshopShot;
import dev.junran.gunworkshop.client.WorldMechanismPlayback;
import java.util.WeakHashMap;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Third-person bow rig only. Model coordinates are blocks; player joints use skin pixels. */
public final class BocekPose {
    private static final WeakHashMap<LivingEntity,BocekPose> active=new WeakHashMap<>();
    private final int slot;
    private float last, phase, elevation, releaseAge;
    private boolean pulling, released;
    private int ammo;
    private long stamp;
    private BocekPose(int slot,float now){this.slot=slot;last=now;}
    private static float ease(float t){t=Mth.clamp(t,0,1);return t*t*(3-2*t);}
    static void clear(LivingEntity actor){active.remove(actor);}
    static boolean supports(GeoGunModel g){return g.getBone("thirdperson_hand")!=null&&g.getBone("D_ring")!=null&&g.getBone("xian1")!=null&&g.getBone("xian2")!=null;}
    static BocekPose update(LivingEntity actor,GunData data,float partial,float input){
        int slot=actor instanceof Player p?p.getInventory().selected:-1;
        float now=actor.tickCount+partial;
        var state=active.get(actor);
        if(state==null||state.slot!=slot||now<state.last-.25f||now-state.last>3){
            state=new BocekPose(slot,now);active.put(actor,state);
            if(input>=0){state.phase=input;state.elevation=Math.min(1,input*2);}
        }
        state.advance(data,now,input);return state;
    }
    private void advance(GunData data,float now,float input){
        float dt=Math.max(0,now-last);last=Math.max(last,now);
        if(input>=0){
            pulling=true;released=false;releaseAge=0;ammo=data.ammo.get();stamp=WorkshopShot.time(data.stack);
            elevation=Mth.approach(elevation,1,dt/7f);
            phase=Mth.approach(phase,input,.115f*dt);
        }else{
            if(pulling){pulling=false;releaseAge=0;}
            releaseAge+=dt;
            // Native BOCEK need not have a WorkshopShot tag. A replicated empty slot or
            // automatic refill confirms the release; simply letting go may be a cancel.
            if(elevation>0 && !released && (data.ammo.get()<ammo || data.reloading() || WorkshopShot.time(data.stack)>stamp))released=true;
            if(releaseAge>2.25f){
                elevation=Mth.approach(elevation,0,dt/9f);
                if(!released)phase=Mth.approach(phase,0,.24f*dt);
            }
            if(elevation==0){phase=0;released=false;}
        }
    }
    /** The model and the arm layer must consume the very same render sample. */
    public static float renderPhase(LivingEntity actor,ItemStack stack,float fallback){
        var s=active.get(actor);
        if(s==null||!ItemStack.isSameItem(actor.getMainHandItem(),stack)||Math.abs(actor.tickCount-s.last)>1.01f)return fallback;
        return s.released||!s.pulling&&s.phase==0?-1:s.phase;
    }
    float raised(float zoom){return Math.max(ease(elevation),zoom);}
    // Complete the handoff before the draw, and before the prone body rolls over.
    static float relaxed(float raise,float low){return (1-ease(raise/.63f))*(1-ease(low/.58f));}
    private static Vector3f bind(GeoGunModel geo,String name){return geo.getBindGlobalTransform(name).getTranslation(new Vector3f());}
    private Vector3f end(ItemStack stack,GeoGunModel geo){
        // D_ring's pivot is not on the visible string. Both child endpoints have
        // keyed rotation and scale but their origins translate with the parent.
        var mid=bind(geo,"xian1").lerp(bind(geo,"xian2"),.5f);
        if(phase>0){var ring=WorldMechanismPlayback.contact(stack,geo,"Charge","D_ring",phase);
            if(ring!=null)mid.add(ring.sub(bind(geo,"D_ring")));}
        return mid;
    }
    void place(ItemStack stack,GeoGunModel geo,int sign,float raise,float low,float yaw,float pitch,float sway,float stride,
               Matrix4f at,Vector3f root,Vector3f other,Vector3f hand,Vector3f holder,
               Vector3f pole,Vector3f supportPole,Vector3f inward,Vector3f supportInward){
        float up=raise,rest=1-up,arc=4*rest*up;
        float horizontal=ease(low);
        float look=Mth.clamp(pitch+low*Mth.HALF_PI,-.42f,.42f)*up;
        var facing=new Quaternionf().rotationY(yaw).rotateX(-low*Mth.HALF_PI);
        // The mesh is full view-model size. Keep the same reduction through all
        // phases; the authored hand socket remains the pivot even on the floor.
        float scale=.48f*WorldPoseSize.scale(stack);
        var socket=bind(geo,"thirdperson_hand");
        float side=Mth.lerp(up,-3.65f,5.1f);
        var carry=new Vector3f(sign*side,6.9f*rest-.75f*up+sway,-8.2f-3.2f*up-5.9f*arc);
        carry.lerp(new Vector3f(sign*5.65f,-1.3f,-3.5f),horizontal);
        // Travel around the head while the torso rolls, not across the chin.
        carry.x+=sign*5.5f*low*(1-low);
        carry.rotateX(look).rotate(facing);
        var angle=new Quaternionf(facing).rotateX(look)
                .rotateY(sign*Mth.lerp(horizontal,1.28f*rest+.045f*up+.23f*arc,.24f))
                .rotateX((.045f*rest+.20f*arc)*(1-horizontal))
                .rotateZ(-sign*Mth.lerp(horizontal,.055f-.23f*rest,-1.29f));
        at.translation(new Vector3f(carry).div(16)).rotate(angle).scale(-scale,-scale,scale)
                .translate(-socket.x,-socket.y,-socket.z);
        holder.set(carry);
        var target=at.transformPosition(end(stack,geo)).mul(16);
        var loose=new Vector3f(sign*6.4f,11.25f,-1.5f).lerp(new Vector3f(sign*6,-3,-2),horizontal).rotate(facing);
        float grip=Mth.lerp(horizontal,1f,ease(elevation*1.55f));
        if(released)target.add(new Vector3f(sign*.78f,.24f,.6f).rotate(facing).mul(ease(releaseAge/3)));
        hand.set(loose).lerp(target,grip);
        pole.set(sign*(.64f+.73f*up),.84f-.54f*up,1.1f).rotate(facing);
        // Seat the grip across the palm. Lower the elbow only for the standing
        // carry; the drawn and prone poses still use the original elbow plane.
        float carryWeight=rest*(1-horizontal);
        supportPole.set(-sign*(.84f-.32f*carryWeight),.78f+.12f*carryWeight,.19f).rotate(facing);
        inward.set(-sign,0,0).rotate(facing);supportInward.set(sign,0,0).rotate(facing);
        fit(at,root,other,hand,holder,10.15f);
        float weight=relaxed(raise,low);
        if(weight<=0)return;
        // In carry the free palm no longer constrains the bow. Use the same walk
        // phase as vanilla, with a shorter swing on the side carrying the mesh.
        float swing=.36f*stride;
        var held=new Vector3f(-sign*1.35f,10.02f,-.18f).rotateX(swing).add(other);
        var bend=new Vector3f(-sign*.13f,0,1).rotateX(swing);
        var joint=PlayerArmRig.checkGrip(other,held,bend,1);
        var forearm=new Vector3f(joint.palm()).sub(joint.elbow());
        // The long axis runs fore/aft, square to the solved forearm. Roll the
        // string outboard around this axis so it runs beside the sleeve.
        var resting=new Quaternionf().rotationX((float)Math.atan2(forearm.y,-forearm.z)).rotateY(-sign*.31f);
        angle.slerp(resting,weight);
        holder.lerp(held,weight);
        // Arc around the face as the string turns upright. Rotate in front of
        // the torso, then bring the bow back alongside the arm.
        float sweep=4*weight*(1-weight);
        holder.add(-sign*1.8f*sweep,0,-2.95f*sweep);
        at.translation(new Vector3f(holder).div(16)).rotate(angle).scale(-scale,-scale,scale)
                .translate(-socket.x,-socket.y,-socket.z);
        hand.lerp(new Vector3f(sign*.88f,10.04f,0).rotateX(-.74f*stride).add(root),weight);
        pole.lerp(new Vector3f(sign*.13f,0,1).rotateX(-.74f*stride),weight);
        supportPole.lerp(bend,weight);
        inward.lerp(new Vector3f(-sign,0,0),weight);
        supportInward.lerp(new Vector3f(sign,0,0),weight);
    }
    // Apply the same correction after the body layer sets the final shoulder
    // locations. Crouching can move the sockets after the initial placement.
    static void fit(Matrix4f at,Vector3f root,Vector3f other,Vector3f hand,Vector3f holder,float reach){
        var delta=new Vector3f();var excess=new Vector3f();
        for(int i=0;i<8;i++){
            if(i%2==0)excess.set(hand).sub(root);else excess.set(holder).sub(other);
            float n=excess.add(delta).length();if(n>reach)delta.fma((reach-n)/n,excess);
            else if(i%2!=0&&delta.lengthSquared()==0)return;
        }
        hand.add(delta);holder.add(delta);at.translateLocal(delta.x/16,delta.y/16,delta.z/16);
    }
}
