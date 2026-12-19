package dev.junran.projectiles.client;

import dev.junran.gunworkshop.*;
import dev.junran.gunworkshop.WorkshopOptions.HandRule;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import com.atsuishio.superbwarfare.data.gun.GunData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.Mth;
import java.util.*;
import org.joml.Quaternionf;

/** Physical arms, independent of the main/offhand inventory slots. Client thread only. */
public final class ParkourBridge {
    private ParkourBridge(){}
    static final int LEFT=1, RIGHT=2, BOTH=LEFT|RIGHT;
    private record Claim(int arms,int until){}
    private static final class State {
        final Map<String,Claim> claims=new HashMap<>();
        float previous,current;
        float previousFocus,focus;
        float rollPrevious,rollCurrent;
        int rollSide;
        Quaternionf rootCorrection;
        float wallYaw;
        int lastTick=-1;
    }
    private static final Map<Player,State> players=new WeakHashMap<>();
    static void reset(){players.clear();}
    static void forget(Player p){players.remove(p);}
    static int arm(HumanoidArm a){return a==HumanoidArm.LEFT?LEFT:RIGHT;}
    private static boolean needsBoth(ItemStack stack){
        if(stack.isEmpty())return false;

        if(!(stack.getItem() instanceof GunItem))
            return stack.getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem
                ||stack.is(net.minecraft.world.item.Items.FILLED_MAP);
        if(GunData.from(stack).reloading())return true;
        // Holding a prop during a climb is not its two-handed aiming pose.
        return !CompactStance.micro(stack)&&!GunHandling.canHoldOneHanded(stack);
    }
    // Inventory occupancy and the arms assigned to a parkour action are independent.
    // In particular, never count HangOn's own arm against a subsequent ClimbUp.
    static int carried(Player p){
        var main=p.getMainHandItem();var off=p.getOffhandItem();
        if(main.isEmpty()&&off.isEmpty())return 0;
        if((!main.isEmpty()&&!off.isEmpty())||p.isUsingItem())return BOTH;
        if(needsBoth(main.isEmpty()?off:main))return BOTH;
        return arm(main.isEmpty()?p.getMainArm().getOpposite():p.getMainArm());
    }
    public static String climbStatus(Player p){
        if(p==null)return "进入世界后可查看占手状态";
        if(!WorkshopOptions.PARKOUR_HANDS.get()||rule("HangOn")==HandRule.STOW)return "占手不限";
        int hands=carried(p);
        if(hands==0)return "双手空闲";
        if(hands!=BOTH)return denied(p,"HangOn")?"需空出双手":"可单手攀爬";
        return !p.getMainHandItem().isEmpty()&&!p.getOffhandItem().isEmpty()?"双手各有持物":p.isUsingItem()?"正在使用物品":"双手物品或换弹中";
    }
    private static HandRule rule(String action){
        return switch(action){
            case "HangOn","ClimbUp","SlideDown" -> WorkshopOptions.CLIMB_HANDS.get();
            case "Vault" -> WorkshopOptions.VAULT_HANDS.get();
            case "HangDown","PoleClimb","RideZipline" -> WorkshopOptions.OVERHEAD_HANDS.get();
            case "Slide" -> WorkshopOptions.SLIDE_HANDS.get();
            case "Dodge" -> WorkshopOptions.ROLL_HANDS.get();
            default -> HandRule.STOW;
        };
    }
    static boolean denied(Player p,String action){
        return switch(rule(action)){
            case STOW -> false;
            case ONE -> carried(p)==BOTH;
            case BOTH -> carried(p)!=0;
        };
    }
    private static boolean assisted(String action){
        return action.equals("HangOn")||action.equals("ClimbUp")||action.equals("Vault")
                ||action.equals("HangDown")||action.equals("PoleClimb")||action.equals("RideZipline");
    }
    static void claim(Player player,String action,int duration,int side){
        int arms=switch(action){
            case "Vault","ClimbUp","HangDown","HangOn","PoleClimb","RideZipline","Dive",
                 "Dodge","Breakfall","Crawl","FastSwim","HideInBlock","Skydive","WallRun" -> BOTH;
            case "HorizontalWallRun","SlideDown" -> side==0?BOTH:side;
            case "Grapple" -> arm(player.getMainArm().getOpposite());
            case "Slide" -> balanceArm(player);
            default -> 0;
        };
        if(assisted(action)&&rule(action)==HandRule.ONE){
            int carried=carried(player);
            if(carried==RIGHT||carried==LEFT)arms=BOTH^carried;
        }
        if(arms==0)return;
        var state=players.computeIfAbsent(player,k->new State());
        if(climb(action)&&state.claims.keySet().stream().noneMatch(ParkourBridge::climb))
            state.wallYaw=player.getYRot();
        if("Dodge".equals(action))state.rollSide=side==BOTH?0:side;
        if("Breakfall".equals(action))state.rollSide=0;
        state.claims.put(action,new Claim(arms,player.tickCount+duration));
    }
    static void release(Player player,String action){
        var s=players.get(player);
        if(s!=null)s.claims.remove(action);
    }
    private static State state(LivingEntity actor){
        if(!(actor instanceof Player p))return null;
        if(!p.isAlive()||p.isRemoved()||!WorkshopOptions.PARKOUR_HANDS.get()){
            forget(p);return null;
        }
        // Forge uses ParCool 3, not the NeoForge action listener. Read the same
        // live slide flag as input, including release/interrupt within a tick.
        var state=players.get(p);
        var previous=state==null?null:state.claims.get("Slide");
        if(FastRun.sliding(p)){
            if(previous==null||previous.until()!=p.tickCount)claim(p,"Slide",0,0);
            return players.get(p);
        }
        if(previous!=null)release(p,"Slide");
        return state;
    }
    public static int occupied(LivingEntity actor){
        var s=state(actor);
        if(s==null)return 0;
        // Slide keeps Crawl running for the hitbox; mask only that parent.
        var slide=s.claims.get("Slide");
        boolean sliding=slide!=null&&slide.until()>=actor.tickCount;
        int mask=0;
        for(var it=s.claims.entrySet().iterator();it.hasNext();){
            var e=it.next();var c=e.getValue();
            if(c.until()<actor.tickCount)it.remove();
            else if("Slide".equals(e.getKey()))mask|=balanceArm(actor);
            else if(!sliding||!"Crawl".equals(e.getKey()))mask|=c.arms();
        }
        return mask;
    }
    public static boolean active(LivingEntity actor){return occupied(actor)!=0;}
    private static boolean climb(String action){return "HangOn".equals(action)||"ClimbUp".equals(action);}
    /** A single supporting hand must belong solely to the ledge, even during action hand-offs. */
    public static InteractionHand climbHand(LivingEntity actor){
        var s=state(actor);
        if(s==null||!(actor instanceof Player p)||!WorkshopOptions.KEEP_CARRY.get()
                ||WorkshopOptions.CLIMB_HANDS.get()!=HandRule.ONE)return null;
        int occupied=occupied(actor);
        if(occupied!=LEFT&&occupied!=RIGHT)return null;
        for(String action:s.claims.keySet())if(!climb(action))return null;
        if(carried(p)!=(occupied^BOTH))return null;
        var hand=p.getMainHandItem().isEmpty()?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
        return p.getItemInHand(hand).getItem() instanceof GunItem?hand:null;
    }
    public static boolean fireLocked(LivingEntity actor){
        var hand=climbHand(actor);
        return hand==null?useLocked(actor):GunHandling.heldStack(actor)!=actor.getItemInHand(hand);
    }
    public static boolean canFocusOnLedge(Player p,ItemStack held){
        var hand=climbHand(p);
        return hand!=null&&held==p.getItemInHand(hand)&&held==GunHandling.heldStack(p);
    }
    // Wall direction is fixed by ParCool. The player's torso already follows the camera
    // and would drift if used as the origin of the half turn.
    private static float sector(Player p,InteractionHand hand){
        boolean right=(p.getMainArm()==HumanoidArm.RIGHT)==(hand==InteractionHand.MAIN_HAND);
        return players.get(p).wallYaw+(right?90f:-90f);
    }
    static void wall(Player p,net.minecraft.world.phys.Vec3 direction){
        var s=state(p);
        if(s==null)return;
        if(direction!=null&&direction.horizontalDistanceSqr()>1.e-6)
            s.wallYaw=(float)Math.toDegrees(Math.atan2(-direction.x,direction.z));
        if(!p.isLocalPlayer())return;
        var hand=climbHand(p);
        if(hand==null)return;
        float angle=Mth.wrapDegrees(p.getYRot()-sector(p,hand));
        float correction=net.minecraft.util.Mth.clamp(angle,-90f,90f)-angle;
        if(correction!=0){p.setYRot(p.getYRot()+correction);p.yRotO+=correction;}
    }
    public static double turn(Player p,double dx){
        var hand=climbHand(p);
        if(hand==null)return dx;
        float angle=Mth.wrapDegrees(p.getYRot()-sector(p,hand));
        // Entity.turn consumes mouse units, not degrees. Clamp the delta before wrapping.
        return net.minecraft.util.Mth.clamp(dx,(-90.-angle)/.15,(90.-angle)/.15);
    }
    private static int balanceArm(LivingEntity actor){
        boolean off=actor.getMainHandItem().isEmpty()&&!actor.getOffhandItem().isEmpty();
        return arm(off?actor.getMainArm():actor.getMainArm().getOpposite());
    }
    /** Re-evaluate the actual slot each frame; changing slots does not move any stacks. */
    public static InteractionHand slideHand(LivingEntity actor){
        var s=state(actor);
        if(s==null||occupied(actor)!=balanceArm(actor)||!s.claims.containsKey("Slide"))return null;
        if(!actor.getMainHandItem().isEmpty())return InteractionHand.MAIN_HAND;
        return actor.getOffhandItem().isEmpty()?null:InteractionHand.OFF_HAND;
    }
    public static void rootCorrection(Player player,Quaternionf correction){
        var s=players.get(player);
        if(s!=null)s.rootCorrection=correction;
    }
    static Quaternionf takeRootCorrection(LivingEntity actor){
        var s=players.get(actor);
        if(s==null||s.rootCorrection==null)return new Quaternionf();
        var correction=s.rootCorrection;
        s.rootCorrection=null;
        return correction;
    }
    public static boolean slideRig(LivingEntity actor){
        var hand=slideHand(actor);
        return hand!=null&&actor.getItemInHand(hand).getItem() instanceof GunItem;
    }
    private static boolean assisting(LivingEntity actor){
        var s=state(actor);
        if(s!=null)for(var entry:s.claims.entrySet())
            if(entry.getValue().until()>=actor.tickCount&&assisted(entry.getKey()))return true;
        return false;
    }
    // The native full-body animation includes both arms. Leave its supporting
    // arm untouched. Looking around does not raise the carrying arm.
    public static void carryArm(LivingEntity actor,net.minecraft.client.model.PlayerModel<?> model,float partial){
        int mask=occupied(actor);
        if((mask!=LEFT&&mask!=RIGHT)||!(actor instanceof Player p))return;
        if(slideHand(actor)==null&&(!assisting(actor)||carried(p)!=(mask^BOTH)))return;
        boolean left=mask==RIGHT;
        var state=state(actor);
        if(state!=null&&climbHand(actor)!=null){
            LedgePose.apply(p,model,left,net.minecraft.util.Mth.clamp(partial,0f,1f),blend(state.previousFocus,state.focus,partial));
            return;
        }
        var arm=left?model.leftArm:model.rightArm;
        var sleeve=left?model.leftSleeve:model.rightSleeve;
        var rest=arm.getInitialPose();
        arm.setPos(rest.x+model.body.x,rest.y+model.body.y,rest.z+model.body.z);
        var stack=p.getMainHandItem().isEmpty()?p.getOffhandItem():p.getMainHandItem();
        if(slideHand(actor)!=null
                &&stack.getItem() instanceof GunItem&&WorkshopOptions.KEEP_CARRY.get()){
            float t=net.minecraft.util.Mth.clamp(partial,0f,1f);
            float heading=net.minecraft.util.Mth.rotLerp(t,p.yBodyRotO,p.yBodyRot);
            float yaw=net.minecraft.util.Mth.wrapDegrees(p.getViewYRot(t)-heading);
            float pitch=net.minecraft.util.Mth.clamp(p.getViewXRot(t),-68f,62f);
            yaw=net.minecraft.util.Mth.clamp(yaw,-80f,80f);
            arm.setRotation((pitch-90)*Mth.DEG_TO_RAD,yaw*Mth.DEG_TO_RAD,0);
        }else arm.setRotation(model.body.xRot-.27f,model.body.yRot,model.body.zRot+(left?-.14f:.14f));
        sleeve.copyFrom(arm);
    }
    public static boolean useLocked(LivingEntity actor){
        var hand=slideHand(actor);
        if(hand!=null){
            var stack=actor.getItemInHand(hand);
            if(!(stack.getItem() instanceof GunItem))return needsBoth(stack);
            if(GunData.from(stack).reloading())return true;
            if(DualPistols.paired(actor))return PairReload.loadingHand(actor)!=null||PairReload.parked((Player)actor,stack);
            // Carrying an item with one arm while climbing is not permission to use it.
            return !WorldPoseSize.single(stack,CompactStance.micro(stack)||GunHandling.prefersSingle(stack)
                    ||GunHandling.classify(stack)==GunHandling.SIDEARM&&!GunHandling.prefersTwo(stack));
        }
        return stowed(actor)||(active(actor)&&assisting(actor));
    }
    public static boolean useLocked(LivingEntity actor,InteractionHand requested){
        var slide=slideHand(actor);
        return (slide!=null&&slide!=requested)||useLocked(actor);
    }
    public static boolean stowed(LivingEntity actor){
        int mask=occupied(actor);
        if(mask==0)return false;
        if(slideHand(actor)!=null)return false;
        if(mask!=BOTH&&assisting(actor)&&actor instanceof Player p)
            return !WorkshopOptions.KEEP_CARRY.get()||(carried(p)&mask)!=0;
        if((mask&arm(actor.getMainArm()))!=0||!actor.getOffhandItem().isEmpty())return true;
        return actor.getMainHandItem().isEmpty()||actor.isUsingItem()||needsBoth(actor.getMainHandItem());
    }
    private static boolean rolling(State s){
        return s.claims.containsKey("Dodge")||s.claims.containsKey("Breakfall");
    }
    public static boolean backCarry(LivingEntity actor){
        var s=state(actor);
        return s!=null&&occupied(actor)!=0&&rolling(s);
    }
    // Retain the direction while fading back to the original carry pose.
    static int rollSide(LivingEntity actor){
        var s=state(actor);
        return s==null||s.rollSide==0?0:s.rollSide==LEFT?1:-1;
    }
    // A full-body action owns the input immediately. Only a lone, rigged prop
    // can stay visible, and only while no other action needs either arm.
    public static boolean foldGun(LivingEntity actor){
        var s=state(actor);
        if(s==null||!WorkshopOptions.ROLL_CARRY.get())return false;
        occupied(actor);
        if(!rolling(s)&&s.rollPrevious==0&&s.rollCurrent==0)return false;
        for(String k:s.claims.keySet())if(!"Dodge".equals(k)&&!"Breakfall".equals(k))return false;
        var main=actor.getMainHandItem();var off=actor.getOffhandItem();
        if(main.isEmpty()==off.isEmpty()||actor.isUsingItem())return false;
        var stack=main.isEmpty()?off:main;
        return stack.getItem() instanceof GunItem && !GunData.from(stack).reloading()
                && CommonGunPose.applies(actor);
    }
    public static float rollWeight(LivingEntity actor,float partial){
        var s=state(actor);
        if(s==null||!foldGun(actor))return 0;
        return blend(s.rollPrevious,s.rollCurrent,partial);
    }
    public static float worldProgress(LivingEntity actor,float partial){
        return foldGun(actor)&&CommonGunPose.frame(actor)!=null?0:progress(actor,partial);
    }
    // Input ownership changes immediately. Only the visual follows the tick clock.
    static void advance(Player p){
        var s=state(p);
        if(s==null||s.lastTick==p.tickCount)return;
        s.lastTick=p.tickCount;
        s.previous=s.current;
        int ticks=WorkshopOptions.HAND_TICKS.get();
        boolean hide=stowed(p);
        var hand=climbHand(p);
        if(hand==null)s.previousFocus=s.focus=0;
        else{
            s.previousFocus=s.focus;
            // Use the same accepted state as the local camera without waiting for the
            // equipment round trip. Spectators must sample each actor independently.
            boolean raised=p.isLocalPlayer()?com.atsuishio.superbwarfare.event.ClientEventHandler.zoom
                    :GunData.from(p.getItemInHand(hand)).zooming.get();
            s.focus=Mth.approach(s.focus,raised?1f:0f,.2f);
        }
        s.current=ticks==0?(hide?1:0):net.minecraft.util.Mth.clamp(s.current+(hide?1f:-1f)/ticks,0f,1f);
        if(s.current>.9999f)s.current=1;
        if(s.current<.0001f)s.current=0;
        if(ticks==0)s.previous=s.current;
        s.rollPrevious=s.rollCurrent;
        s.rollCurrent=rolling(s)&&foldGun(p)?s.current:Math.max(0,s.rollCurrent-1f/Math.max(ticks,1));
        if(s.rollCurrent<.0001f)s.rollCurrent=0;
        if(ticks==0)s.rollPrevious=s.rollCurrent;
        if(s.claims.isEmpty()&&s.previous==0&&s.current==0&&s.rollPrevious==0&&s.rollCurrent==0)forget(p);
    }
    public static float progress(LivingEntity actor,float partial){
        var s=state(actor);
        return s==null?0:blend(s.previous,s.current,partial);
    }
    private static float blend(float previous,float current,float partial){
        float t=previous+(current-previous)*net.minecraft.util.Mth.clamp(partial,0f,1f);
        return t*t*(3-2*t);
    }
    // SBW can draw outside ItemInHandLayer. Never lower the same pass twice.
    private static LivingEntity layerOwner;
    public static LivingEntity layer(LivingEntity actor){var previous=layerOwner;layerOwner=actor;return previous;}
    public static float extraPass(LivingEntity actor,float partial){return layerOwner==actor?0:worldProgress(actor,partial);}
    public static void lowerWorld(com.mojang.blaze3d.vertex.PoseStack pose,float amount){
        pose.translate(0,.27f*amount,0);
        float scale=1-amount;
        pose.scale(scale,scale,scale);
    }
}
