package dev.junran.projectiles.client;

import dev.junran.gunworkshop.WorkshopProne;
import dev.junran.gunworkshop.WorkshopOptions;
import dev.junran.gunworkshop.TacticalPeek;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.ViewportEvent;
import dev.junran.forge.PacketDistributor;
import java.util.WeakHashMap;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The ground motion belongs to the actor, not the camera or a particular render pass. */
public final class ProneTurn {
    private ProneTurn(){}
    private static final WeakHashMap<Player,Track> tracks=new WeakHashMap<>();
    private static final class Track {
        float anchor,previous,roll,target,exitBank,travelYaw,drive0,drive;
        float facing0,facing,autoYaw,autoPitch;
        boolean leaving,pinned,chord;
        int motionTick=-1;
        Track(float heading){anchor=heading;}
    }
    // Manual turns integrate travel on game ticks. A blocked step cannot spin the body in place.
    private static final double STEP=.09;
    private static final float DEGREES_PER_BLOCK=150;
    static boolean pinned(Player p){var s=tracks.get(p);return s!=null&&s.pinned;}
    static boolean moved(Player p){var s=tracks.get(p);return s!=null&&s.motionTick==p.tickCount;}
    // The crawl axis belongs to the pelvis. The chest turns toward the side,
    // then toward the feet. Mouse input is a neck offset, never a roll command.
    private static float openness(float roll){
        float v=.5f-.5f*Mth.cos(roll*Mth.DEG_TO_RAD);
        return v*v*(3-2*v);
    }
    private static float front(Track s){return s.anchor+(s.pinned?s.roll:0);}
    private static float elevation(float roll){return -26*openness(roll);}
    public static double limitTurn(Player p,double amount,boolean pitch){
        Track s=tracks.get(p);
        if(s==null||s.leaving||!WorkshopProne.owned(p)||WorkshopProne.diveWeight(p,1)>0)return amount;
        float open=openness(s.roll);
        double limit=62+32*open;
        double x=pitch?p.getXRot():Mth.wrapDegrees(p.getYRot()-front(s));
        double min=pitch?-49-39*open:-limit,max=pitch?24+8*open:limit;
        // While reducing a wide cone, accept a player's inward motion immediately.
        return net.minecraft.util.Mth.clamp(amount,Math.min(0,(min-x)/.15),Math.max(0,(max-x)/.15));
    }
    private static void bounds(Player p,Track s){
        s.autoYaw=s.autoPitch=0;
        if(!p.isLocalPlayer()||s.leaving||!WorkshopProne.owned(p)||WorkshopProne.diveWeight(p,1)>0)return;
        float yaw=p.getYRot(),pitch=p.getXRot();
        if(s.pinned&&s.roll!=s.previous){
            // Carry the current look offset through the seam and back. Apply it
            // once to the actor; observers get the ordinary head rotation.
            p.setYRot(p.getYRot()+s.roll-s.previous);
            p.setXRot(Mth.clamp(p.getXRot()+elevation(s.roll)-elevation(s.previous),-88,32));
        }
        float open=openness(s.roll),limit=62+32*open;
        float delta=Mth.wrapDegrees(p.getYRot()-front(s));
        float dx=Mth.clamp(delta,-limit,limit)-delta;
        float dy=Mth.clamp(p.getXRot(),-49-39*open,24+8*open)-p.getXRot();
        if(dx!=0)p.setYRot(p.getYRot()+net.minecraft.util.Mth.clamp(dx,-8f,8f));
        if(dy!=0)p.setXRot(p.getXRot()+net.minecraft.util.Mth.clamp(dy,-6f,6f));
        if(s.pinned)p.setYHeadRot(p.getYRot());
        s.autoYaw=Mth.wrapDegrees(p.getYRot()-yaw);
        s.autoPitch=p.getXRot()-pitch;
    }
    // LocalPlayer bypasses interpolation to keep mouse input immediate. Only
    // interpolate the rotation applied by bounds(), including any neck limits.
    public static float view(net.minecraft.world.entity.Entity viewer,float original,float pt,boolean pitch){
        if(!(viewer instanceof Player p)||!p.isLocalPlayer())return original;
        var s=tracks.get(p);
        if(s==null||s.leaving||!WorkshopProne.owned(p)||ParkourBridge.active(p))return original;
        return original-(1-Mth.clamp(pt,0,1))*(pitch?s.autoPitch:s.autoYaw);
    }
    private static boolean clear(Player p,Vec3 delta){
        var box=p.getBoundingBox();
        return p.level().noCollision(p,box.expandTowards(delta).deflate(.00001))
                &&!p.level().noCollision(p,box.move(delta).deflate(.18,0,.18).move(0,-.08,0));
    }
    private static double travel(Player p,int sign,float heading){
        Vec3 side=TacticalPeek.axis(heading).scale(sign);
        double distance=STEP;
        if(!clear(p,side.scale(distance))){
            double lo=0,hi=distance;
            for(int i=0;i<8;i++){
                double mid=(lo+hi)*.5;
                if(clear(p,side.scale(mid)))lo=mid;else hi=mid;
            }
            distance=lo;
        }
        if(distance<.001)return 0;
        Vec3 before=p.position();
        p.move(MoverType.SELF,side.scale(distance));
        return net.minecraft.util.Mth.clamp(p.position().subtract(before).dot(side),0,distance);
    }
    static void input(MovementInputUpdateEvent event){
        var mc=Minecraft.getInstance();var p=mc.player;
        if(p==null||event.getEntity()!=p||!WorkshopProne.owned(p))return;
        var s=tracks.get(p);
        if(s==null||s.leaving||!p.onGround()||WorkshopProne.diveWeight(p,1)>0||!WorkshopClient.onFoot(mc))return;
        var input=event.getInput();
        boolean left=mc.options.keyLeft.isDown(),right=mc.options.keyRight.isDown();
        boolean shift=mc.options.keyShift.isDown();
        if(!left&&!right&&(!shift||!s.pinned))s.chord=false;
        if(shift)input.shiftKeyDown=false;
        if((left||right)&&shift&&!s.chord){s.chord=true;s.travelYaw=s.anchor;}
        // Releasing Shift before the lateral key must stop too, without a stray strafe.
        if(s.chord){
            input.left=input.right=input.up=input.down=false;
            input.leftImpulse=input.forwardImpulse=0;
            if(!shift||left==right||!SharedStamina.allows(SharedStamina.Action.CRAWL))return;
            int sign=right?1:-1;
            double distance=travel(p,sign,s.travelYaw);
            if(distance<=0)return;
            s.pinned=true;s.motionTick=p.tickCount;
            s.target=Mth.wrapDegrees(s.roll-sign*(float)distance*DEGREES_PER_BLOCK);
            PacketDistributor.sendToServer(new WorkshopProne.Roll((short)Math.round(s.target*100)));
        }else if(s.pinned&&(input.leftImpulse!=0||input.forwardImpulse!=0)){
            s.pinned=false;s.anchor=p.getYRot();
            PacketDistributor.sendToServer(new WorkshopProne.Roll(WorkshopProne.FREE));
        }
    }
    static void camera(ViewportEvent.ComputeCameraAngles e){
        var mc=Minecraft.getInstance();var p=mc.player;
        if(p==null||p!=mc.getCameraEntity()||!mc.options.getCameraType().isFirstPerson()
                ||e.getCamera()!=mc.gameRenderer.getMainCamera()||!p.isAlive()||ParkourBridge.active(p))return;
        var s=tracks.get(p);
        if(s==null)return;
        float pt=(float)e.getPartialTick();
        if(!WorkshopOptions.TURN_CAMERA.get())return;
        float bank=s.leaving?s.exitBank*weight(p,pt):headBank(angle(p,pt));
        if(bank!=0)e.setRoll(e.getRoll()+bank);
    }
    private static float headBank(float body){
        // The horizon turns opposite to the player's head. Level the head near supine
        // without snapping the body or the travelled distance to a cardinal angle.
        float edge=Mth.clamp((175-Math.abs(body))/18f,0f,1f);
        return -32*Mth.sin(body*Mth.DEG_TO_RAD)*edge*edge*(3-2*edge);
    }
    public static void tick(PlayerTickEvent event){if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
        var p=event.player;
        if(!p.level().isClientSide)return;
        var heading=WorkshopProne.takeHeading(p);
        Track state=tracks.get(p);
        if(heading!=null){
            if(Float.isFinite(heading)){
                state=new Track(heading);tracks.put(p,state);
            }else if(state!=null){
                state.exitBank=headBank(Mth.wrapDegrees(state.roll));
                state.leaving=true;state.pinned=false;
                state.roll=Mth.wrapDegrees(state.roll);
                state.facing=Mth.wrapDegrees(state.facing);
            }
        }
        var remote=WorkshopProne.takeAngle(p);
        if(state==null)return;
        if(remote!=null&&!state.leaving){
            state.pinned=remote!=WorkshopProne.FREE;
            if(state.pinned)state.target=remote/100f;else state.anchor=p.yHeadRot;
        }
        if(!p.isAlive()||p.isPassenger()||p.isInWater()||p.isFallFlying()||p.isSleeping()||
                state.leaving&&p.getSwimAmount(1)<=0){tracks.remove(p);return;}
        state.drive0=state.drive;
        state.facing0=state.facing;
        float velocity=state.pinned?Mth.clamp(Mth.wrapDegrees(state.target-state.roll)/(float)(STEP*DEGREES_PER_BLOCK),-1,1):0;
        state.drive+=(velocity-state.drive)*(velocity==0?.36f:.62f);
        if(!state.pinned&&!state.leaving&&(WorkshopProne.diveWeight(p,1)>0||Math.hypot(p.getX()-p.xo,p.getZ()-p.zo)>.002))
            state.anchor=Mth.approachDegrees(state.anchor,p.getYRot(),14);
        state.previous=state.roll;
        float step=state.leaving?-state.roll:Mth.wrapDegrees((state.pinned?state.target:0)-state.roll);
        state.roll+=net.minecraft.util.Mth.clamp(state.pinned||Math.abs(step)<.12f?step:step*.52f,-22f,22f);
        bounds(p,state);
        // Stabilize the lower body in the floor plane while the view tracks input.
        float plane=state.leaving?-state.facing:Mth.wrapDegrees(p.yHeadRot-state.anchor-state.facing);
        state.facing+=state.pinned||Math.abs(plane)<.12f?plane:net.minecraft.util.Mth.clamp(plane*.52f,-22f,22f);
        normalize(state);
    }
    private static void normalize(Track state){
        if(Math.abs(state.roll)>360){float lap=Math.copySign(360,state.roll);state.roll-=lap;state.previous-=lap;}
        if(Math.abs(state.facing)>360){float lap=Math.copySign(360,state.facing);state.facing-=lap;state.facing0-=lap;}
    }
    private static float weight(Player p,float pt){
        float w=Mth.clamp((TacticalBody.lowWeight(p,pt)-.42f)/.58f,0,1);
        return w*w*(3-2*w);
    }
    public static float angle(Player p,float pt){
        var s=tracks.get(p);
        if(s==null)return 0;
        float a=Mth.lerp(pt,s.previous,s.roll);
        // Fade toward the nearest face-down pose instead of reversing an entire revolution on exit.
        return (s.leaving?a:Mth.wrapDegrees(a))*weight(p,pt);
    }
    public static float aimWeight(Player p,float pt){
        var s=tracks.get(p);
        if(s==null||ParkourBridge.active(p))return 0;
        float low=TacticalBody.lowWeight(p,pt);
        return low*low*(3-2*low)*(1-WorkshopProne.diveWeight(p,pt));
    }
    static float drive(Player p,float pt){
        var s=tracks.get(p);
        return s==null?0:Mth.lerp(pt,s.drive0,s.drive)*weight(p,pt);
    }
    public static void hands(Player p,float pt,com.mojang.blaze3d.vertex.PoseStack stack){
        float w=aimWeight(p,pt)*(1-Mth.clamp(com.atsuishio.superbwarfare.event.ClientEventHandler.aimingProgress(
                com.atsuishio.superbwarfare.event.ClientEventHandler.zoomTime),0,1));
        if(w<.001f)return;
        float a=angle(p,pt)*Mth.DEG_TO_RAD,side=Mth.sin(a),back=.5f-.5f*Mth.cos(a);
        float stride=pinned(p)?0:Mth.clamp(p.walkAnimation.speed(pt)*4.7f,0,1);
        float step=Mth.sin(p.walkAnimation.position(pt)*1.12f)*stride,turn=drive(p,pt);
        stack.translate(w*(.012f*side+.017f*step),-w*(.012f*back+.009f*Math.abs(turn)+.012f*Math.abs(step)),w*.01f*back);
        stack.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(w*(4*side+turn+2*step)));
    }
    static UpperAim apply(LivingEntity actor,PlayerModel<?> m,PlayerArmRig arms,float partial,boolean plain){
        if(!(actor instanceof Player p)||arms==null||ParkourBridge.active(actor))return null;
        var track=tracks.get(p);
        if(track==null)return null;
        float a=angle(p,partial)*Mth.DEG_TO_RAD;
        float rootYaw=Mth.rotLerp(partial,p.yBodyRotO,p.yBodyRot)+CommonGunPose.aimTurn(p,partial);
        float yaw=Mth.wrapDegrees(Mth.rotLerp(partial,p.yHeadRotO,p.yHeadRot)-rootYaw)*Mth.DEG_TO_RAD;
        float heading=track.pinned?Mth.wrapDegrees(rootYaw-track.anchor):Mth.lerp(partial,track.facing0,track.facing);
        float facing=(track.leaving?heading:Mth.wrapDegrees(heading))*weight(p,partial)*Mth.DEG_TO_RAD;
        if(Math.abs(a)+Math.abs(facing)<.0001f&&!(arms.freeGroundHand&&weight(p,partial)>.99f)){
            if(CommonGunPose.frame(p)!=null||dev.junran.gunworkshop.DualPistols.paired(p))
                follow(p,m,arms,partial);
            return null;
        }
        float side=Mth.sin(a),back=.5f-.5f*Mth.cos(a);
        // Keep the pelvis down. The chest opens up as the player turns onto their back.
        var hip=new Vector3f(m.leftLeg.x+m.rightLeg.x,m.leftLeg.y+m.rightLeg.y,m.leftLeg.z+m.rightLeg.z).mul(.5f);
        float push=drive(p,partial);
        // Support of the rotated 8x4 hip block. Never lift the whole player to free an elbow.
        float rise=3.9f*Math.abs(side)+2*Math.abs(Mth.cos(a))-2;
        var move=new Vector3f(0,0,rise-.62f*Math.min(1,back+side*side)-.38f*side*side);
        var rotation=new Quaternionf();
        // In model space -Y points toward the head and +Z is away from the floor.
        // Pitch AFTER the roll. Solve the pitch around the hip instead of translating the chest alone.
        boolean held=CommonGunPose.frame(actor)!=null||dev.junran.gunworkshop.DualPistols.paired(p);
        float look=Mth.clamp(view(p,p.getViewXRot(partial),partial,true)*Mth.DEG_TO_RAD,-1.54f,.56f);
        float w=Mth.clamp(Math.max(Math.abs(a),Math.abs(facing))/1.34f,0,1);
        w=w*w*(3-2*w);
        // Roll about the spine, not about the world's horizontal axis through the hips.
        // Undo the base prone lift first, otherwise the neck swings across the torso.
        float overhead=back*(.5f+.5f*Mth.cos(facing));
        float sit=back*back*Mth.clamp((look+1.15f)/1.1f,0,1);
        float pitch=.21f+.12f*back-.15f*side*side+.034f*push*side-.19f*overhead+.31f*sit;
        if(held)pitch+=(back-overhead)*Mth.clamp(-look*.15f,-.075f,.11f);
        rotation.rotationZ(facing).rotateX(-pitch).rotateY(a-.14f*side).rotateX(.21f);
        var upper=new UpperAim(hip,rotation,move);
        upper.part(m.body);m.jacket.copyFrom(m.body);
        upper.part(m.head);
        var frame=CommonGunPose.frame(actor);
        boolean mainLeft=p.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT;
        if(frame!=null&&frame.gunHand()==net.minecraft.world.InteractionHand.OFF_HAND)mainLeft=!mainLeft;
        float away=frame==null?0:(mainLeft?-1:1)*w;
        m.head.x+=away*.90f;
        var shield=ShieldCarry.frame(actor);
        if(shield==null&&held){
            carry(p,m,arms,partial,upper,side,back,w,look,mainLeft,facing);
        }else if(shield==null&&dev.junran.gunworkshop.client.ThrowView.active(p)){
            // The authored gesture is already in prone view space. Carry its
            // shoulder with the jacket but leave the swing in front of the face.
            var turn=new Quaternionf().rotationZ(-yaw).rotateX(.58f*look);
            for(int i=0;i<2;i++){
                var j=arms.activeJoint(i==1);
                if(j==null)continue;
                var root=upper.point(new Vector3f(j.shoulder()));
                var offset=new Vector3f(j.palm()).sub(j.shoulder()).rotate(turn);
                var target=offset.add(root);
                target.z=Math.max(-2.55f,target.z);
                bend(m,arms,j,i==1,root,target,turn,side,1-2*back,w,false);
            }
        }else{
            arms.rotateArms(m,upper);
            upper.frame(CommonGunPose.frame(actor));PairGunPose.rotateUpper(actor,upper);
            if(plain)groundHands(m,arms,side,back,w);
        }
        if(shield!=null){upper.point(shield.palm());shield.turn().premul(upper.turn());}
        var b=m.body;
        // Swing the face (-Z) from the rolled chest toward the actual look ray.
        // The shortest swing retains the neck's twist instead of flipping the
        // head through a world-up singularity as the chest passes vertical.
        var chest=new Quaternionf().rotationZYX(b.zRot,b.yRot,b.xRot);
        var neck=new Quaternionf().rotationZYX(m.head.zRot,m.head.yRot,m.head.xRot);
        var ray=new Vector3f(0,-1,0).rotateX(look).rotateZ(-yaw);
        var normal=chest.transformUnitPositiveZ(new Vector3f()).negate();
        var gaze=new Quaternionf().rotationTo(normal,ray).mul(chest);
        neck.slerp(gaze,w);
        // The pivot is at the base of the 8x8x8 head. Keep its lowest corner
        // above the ground without lifting the torso or moving the held items.
        float down=neck.transformUnitPositiveY(new Vector3f()).z;
        float extent=4*(Math.abs(neck.transformUnitPositiveX(new Vector3f()).z)
                +Math.abs(neck.transformUnitPositiveZ(new Vector3f()).z))+8*Math.max(0,down);
        m.head.z=Math.max(m.head.z,extent-5.08f);
        var h=GripContact.eulerZYX(neck);
        m.head.setRotation(h.x,h.y,h.z);m.hat.copyFrom(m.head);
        var socket=new Vector3f(0,12,0).rotate(new Quaternionf().rotationZYX(b.zRot,b.yRot,b.xRot))
                .add(b.x,b.y,b.z).sub(hip);
        var seat=new Vector3f(move).lerp(socket,w);
        var legs=new UpperAim(hip,new Quaternionf().rotationZ(facing).rotateX(-seat.z/15).rotateY(a-.105f*push),seat);
        for(int sign:new int[]{-1,1}){
            var leg=sign>0?m.leftLeg:m.rightLeg;
            leg.xRot+=back*(sign>0?.10f:.16f)+.055f*sign*push;
            leg.zRot+=sign*(.13f*Math.abs(side)+.08f*back)+.055f*push;
            legs.part(leg);
            (sign>0?m.leftPants:m.rightPants).copyFrom(leg);
        }
        return upper;
    }
    private static void carry(Player p,PlayerModel<?> m,PlayerArmRig arms,float pt,UpperAim upper,
                              float side,float back,float weight,float look,boolean mainLeft,float facing){
        var f=CommonGunPose.frame(p);
        var first=arms.activeJoint(mainLeft);
        var second=arms.activeJoint(!mainLeft);
        if(first==null){arms.rotateArms(m,upper);upper.frame(f);PairGunPose.rotateUpper(p,upper);return;}
        var root=upper.point(new Vector3f(first.shoulder()));
        var other=second==null?null:upper.point(new Vector3f(second.shoulder()));
        float cos=1-2*back;
        float pitch=weight*(look-Mth.clamp(look,-.24f,.095f));
        var turn=new Quaternionf().rotationX(pitch).rotateY(.40f*side);
        if(p==Minecraft.getInstance().player){
            var cursor=dev.junran.gunworkshop.client.PointingReticle.offset();
            float scale=aimWeight(p,pt)*Mth.DEG_TO_RAD;
            turn.premul(new Quaternionf().rotationX((float)cursor.y()*scale).rotateZ((float)-cursor.x()*scale));
        }
        // Transform the two contact points together. The reach correction is a
        // translation of the prop, never two independent corrections of its ends.
        if(f!=null){
            var pivot=new Vector3f(f.grip());
            var local=new UpperAim(pivot,turn);
            var tip=local.point(new Vector3f(f.support()));
            var delta=local.translation();
            float hand=mainLeft?1:-1;
            float separation=5.65f-.48f*f.aim()+.5f*hand*side;
            float reverse=.5f-.5f*Mth.cos(facing);
            // Lift the shared hand frame above the chest before moving it across the face.
            float lift=back*back*(.5f+.5f*Mth.cos(facing));
            // When lying sideways, "below the chin" is lateral in the
            // view frame. Follow that axis instead of crossing the head cube.
            float offset=Mth.lerp(side*side,hand*(separation-1.35f*reverse-2.1f*lift),-2.55f*side);
            delta.set(m.head.x+offset,m.head.y-.65f-3.6f*reverse,
                      Math.max(-.72f,m.head.z-1.55f+.48f*f.aim()+2.6f*reverse+6.6f*lift)).sub(pivot).mul(weight);
            // In a side roll the jacket turns into the space behind the hands.
            // Move the prop as one piece, then slide the supporting hand along
            // it if the former contact is now beyond the arm's reach.
            if(!arms.freeGroundHand&&f.stock()!=null&&other!=null&&Math.abs(side)>.001f){
                var b=m.body;
                var normal=new Quaternionf().rotationZYX(b.zRot,b.yRot,b.xRot)
                        .transformUnitPositiveZ(new Vector3f());
                var rear=f.gun().transformPosition(new Vector3f(f.stock().pad())).mul(16);
                local.point(rear).sub(b.x,b.y,b.z);
                // The back is already visible halfway into a turn. Waiting
                // for a full quarter turn leaves the prop poking out mid-roll.
                float blend=Mth.clamp((Math.abs(side)-.08f)/.60f,0,1);
                var plane=new Vector3f(normal.x,Math.max(.55f,normal.y),0).normalize();
                float forward=Mth.clamp((normal.dot(rear)+2.35f)/Math.max(.50f,normal.dot(plane)),0,10);
                float push=forward*blend*blend*(3-2*blend);
                delta.fma(-push,plane);
                // Let the shoulders roll forward inside the sleeves as the arms extend.
                float reach=Math.min(1.85f,push*.21f);
                root.fma(-reach,plane);
                other.fma(-reach,plane);
                if(push>0&&f.reload()<.01f&&new Vector3f(tip).add(delta).distanceSquared(other)>12*12){
                    var probe=new Vector3f();
                    float lo=0,hi=.64f;
                    for(int i=0;i<8;i++){
                        float mid=(lo+hi)*.5f;
                        if(probe.set(tip).lerp(pivot,mid).add(delta).distanceSquared(other)>12*12)lo=mid;
                        else hi=mid;
                    }
                    tip.lerp(pivot,hi);
                    f.support().lerp(pivot,hi);
                }
            }
            boolean brace=arms.freeGroundHand&&second!=null;
            fit(delta,pivot,root,second==null||brace?null:tip,brace?null:other);
            local.frame(f);
            bend(m,arms,first,mainLeft,root,f.grip(),turn,side,cos,weight,true);
            if(brace){
                // Stay planted on the lower side. Fold the upper arm towards
                // the chest as the shoulder rises, then brace beside the hip.
                float sign=-hand;
                other.z=Math.max(-2.62f,other.z);
                float high=Math.max(0,-sign*side);
                var target=f.support().set(other.x+sign*(1.35f+.9f*back)-1.8f*side,
                        other.y-6.5f+2.6f*back+1.6f*high,
                        Mth.lerp(high, -2.28f,other.z-3.25f));
                var reach=new Vector3f(target).sub(other);
                if(reach.lengthSquared()>9.8f*9.8f)target.set(other).add(reach.normalize(9.8f));
                target.z=Math.max(-2.46f,target.z);
                var axis=new Vector3f(target).sub(other).normalize();
                placeArm(m,arms,!mainLeft,other,target,GroundJoints.gunPole(axis,!mainLeft),
                        new Quaternionf(),1,1,axis);
                target.set(arms.joint(!mainLeft).palm());
            }else if(second!=null)bend(m,arms,second,!mainLeft,other,f.support(),turn,side,cos,weight,true);
            else {
                var free=mainLeft?m.rightArm:m.leftArm;
                upper.part(free);(mainLeft?m.rightSleeve:m.leftSleeve).copyFrom(free);
            }
        }else{
            for(var arm:net.minecraft.world.entity.HumanoidArm.values()){
                boolean left=arm==net.minecraft.world.entity.HumanoidArm.LEFT;
                var pair=PairGunPose.frame(p,arm,left==(p.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT)?
                        p.getMainHandItem():p.getOffhandItem());
                var j=arms.activeJoint(left);
                if(pair==null||j==null)continue;
                var shoulder=left==mainLeft?root:other;
                var pivot=new Vector3f(pair.grip());
                var delta=new Vector3f(shoulder.x+side*2.1f,shoulder.y-9.3f,shoulder.z+.4f).sub(pivot).mul(weight);
                fit(delta,pivot,shoulder,null,null);
                new UpperAim(pivot,turn,delta).frame(pair);
                bend(m,arms,j,left,shoulder,pair.grip(),turn,side,cos,weight,true);
            }
        }
    }
    private static void fit(Vector3f delta,Vector3f hand,Vector3f root,Vector3f other,Vector3f shoulder){
        var d=new Vector3f();
        float floor=-2.48f-(other==null?hand.z:Math.min(hand.z,other.z));
        for(int i=0;i<8;i++){
            boolean second=(i&1)!=0&&shoulder!=null;
            d.set(second?other:hand).add(delta).sub(second?shoulder:root);
            float len=d.length();
            if(len>12.18f)delta.fma(12.18f/len-1,d);
            delta.z=Math.max(delta.z,floor);
        }
    }
    private static void groundHands(PlayerModel<?> m,PlayerArmRig arms,float side,float back,float w){
        for(int i=0;i<2;i++){
            boolean left=i==1;
            var j=arms.activeJoint(left);
            if(j==null)continue;
            var target=new Vector3f(j.palm());
            var root=new Vector3f(j.shoulder());
            float sign=left?1:-1;
            target.lerp(new Vector3f(root.x+sign*1.75f*(1-2*back)+side*3.2f,
                    root.y-7.4f,root.z-.75f-1.25f*back),w);
            target.z=Math.max(-2.6f,target.z);
            bend(m,arms,j,left,root,target,new Quaternionf(),side,1-2*back,w,false);
        }
    }
    private static void bend(PlayerModel<?> m,PlayerArmRig arms,PlayerArmRig.Joint j,boolean left,
                             Vector3f root,Vector3f target,Quaternionf turn,float side,float cos,float w,boolean gun){
        root.z=Math.max(root.z,-2.62f);
        int sign=left?1:-1;
        var axis=new Vector3f(target).sub(root);
        float len=axis.length();
        if(len<.001f)axis.set(0,-1,0);else axis.div(len);
        var pole=new Vector3f(j.elbow()).sub(j.shoulder()).rotate(turn);
        pole.fma(-pole.dot(axis),axis);
        if(pole.lengthSquared()>.00001f)pole.normalize();
        // Project the bend into the plane perpendicular to the arm. Clamp its
        // height on that circle instead of lifting the torso or stretching a wrist.
        if(gun)pole.lerp(GroundJoints.gunPole(axis,left),w);
        else pole.lerp(new Vector3f(sign*cos*1.3f-side*.92f,.38f,-.87f-.46f*sign*side),w);
        float scale=Mth.clamp((len-.41f)/9.9f,1,1.34f);
        placeArm(m,arms,left,root,target,pole,turn,scale,w,axis);
    }
    private static void placeArm(PlayerModel<?> m,PlayerArmRig arms,boolean left,Vector3f root,Vector3f target,
                                 Vector3f pole,Quaternionf turn,float scale,float w,Vector3f axis){
        GroundJoints.floor(axis,pole,arms.groundSample(root,target,pole,scale));
        arms.groundPose(left,m,root,target,pole,turn,scale,w);
    }
    private static void follow(Player p,PlayerModel<?> m,PlayerArmRig arms,float partial){
        if(p!=Minecraft.getInstance().player)return;
        float scale=aimWeight(p,partial)*Mth.DEG_TO_RAD;
        if(scale<=0)return;
        var l=arms.activeJoint(true);var r=arms.activeJoint(false);
        if(l==null||r==null)return;
        var cursor=dev.junran.gunworkshop.client.PointingReticle.offset();
        var correction=new Quaternionf().rotationX((float)cursor.y()*scale).rotateZ((float)-cursor.x()*scale);
        var pivot=new Vector3f(l.shoulder()).add(r.shoulder()).mul(.5f);
        // The head may look past the floor; the wrists must stop before it.
        float lo=0,hi=1;
        var turn=new Quaternionf();var probe=new Vector3f();
        for(int i=0;i<9;i++){
            float f=i==0?1:(lo+hi)*.5f;
            turn.identity().slerp(correction,f);
            boolean fits=true;
            for(int k=0;k<2;k++){
                var j=k==0?l:r;
                fits&=probe.set(j.shoulder()).sub(pivot).rotate(turn).add(pivot).distanceSquared(j.shoulder())<=2.25f;
                fits&=probe.set(j.elbow()).sub(pivot).rotate(turn).add(pivot).z>=-2.90f;
                fits&=probe.set(j.palm()).sub(pivot).rotate(turn).add(pivot).z>=-2.90f;
            }
            if(fits){lo=f;if(f==1)break;}else hi=f;
        }
        var aim=new UpperAim(pivot,turn.identity().slerp(correction,lo));
        arms.rotateArms(m,aim);
        aim.frame(CommonGunPose.frame(p));PairGunPose.rotateUpper(p,aim);
    }
}
