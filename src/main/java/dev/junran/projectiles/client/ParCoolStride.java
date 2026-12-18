package dev.junran.projectiles.client;

import com.alrex.parcool.ParCool;
import com.alrex.parcool.api.action.GeneralInputType;
import com.alrex.parcool.api.stamina.AbstractLocalStamina;
import com.alrex.parcool.client.input.ParCoolKeyBinds;
import com.alrex.parcool.common.Parkourability;
import com.alrex.parcool.common.action.ParCoolActions;
import dev.junran.gunworkshop.WorkshopOptions;
import dev.junran.gunworkshop.WorkshopProne;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import static org.lwjgl.glfw.GLFW.*;

/** Gate ParCool's existing run. No synthetic key holds or extra speed modifiers. */
public final class ParCoolStride {
    private ParCoolStride(){}
    private static LocalPlayer owner;
    private static int first=-1, slide=-1;
    private static boolean armed;
    // The two bindings toggle one server state. Native Crawl is reserved for the
    // short Slide collision window; never keep both controllers forcing a pose.
    private static LocalPlayer transfer;
    private static boolean nativeDown;
    private static int launch,finished;
    static void reset(){owner=transfer=null;first=slide=-1;armed=nativeDown=false;}
    private static boolean requestSlide(){
        var p=Minecraft.getInstance().player;
        if(transfer==p&&p!=null)return true;
        if(!ready(p)||!p.onGround()||!p.isSprinting()||!WorkshopOptions.RUN_SLIDE.get()
                ||!Parkourability.get(p).get(ParCoolActions.FAST_RUN).isDoing()
                ||WorkshopOptions.PARKOUR_HANDS.get()&&ParkourBridge.denied(p,"Slide"))return false;
        owner=transfer=p;launch=slide=p.tickCount;finished=-1;
        return true;
    }
    private static void crawlEdge(boolean down){
        var k=ParCoolKeyBinds.CRAWL.key();var p=Minecraft.getInstance().player;
        if(down&&!nativeDown&&p!=null&&!WorkshopClient.sameCrawl(k)&&k.isActiveAndMatches(k.getKey())
                &&Parkourability.get(p).isActive())WorkshopClient.pronePress();
        nativeDown=down;
    }
    private static void transferTick(){
        var p=Minecraft.getInstance().player;
        if(transfer==null)return;
        if(transfer!=p||!p.isAlive()||p.isInWater()||p.isPassenger()||p.isFallFlying()||p.getAbilities().flying
                ||p.tickCount-launch>36||WorkshopProne.owned(p)){transfer=null;return;}
        var a=Parkourability.get(p);
        if(a.get(ParCoolActions.SLIDE).isDoing()||p.tickCount-launch<=1)return;
        if(finished<0)finished=p.tickCount;
        if(p.tickCount-finished>9){transfer=null;return;}
        if(p.getForcedPose()==null&&p.onGround()
                &&(p.tickCount-finished)%2==0)
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new WorkshopProne.Settle());
    }
    public static boolean nativeCrawl(Object crawl,boolean continuing,boolean original){
        var p=Minecraft.getInstance().player;
        if(p==null)return original;
        var a=Parkourability.get(p);
        if(a.get(ParCoolActions.CRAWL)!=crawl||!a.isActive()||p.isInWater()||p.isPassenger()||p.isFallFlying())return original;
        if(WorkshopProne.owned(p))return false;
        // Keep ParCool's low hitbox until the authoritative state arrives.
        if(continuing&&transfer==p&&finished>=0)return true;
        if(transfer!=p&&WorkshopProne.prone(p)&&!p.level().noCollision(p,
                p.getDimensions(net.minecraft.world.entity.Pose.CROUCHING).makeBoundingBox(p.position()).deflate(.001)))
            return original;
        if(continuing)return a.get(ParCoolActions.SLIDE).isDoing()&&(transfer==p||holdingSlide(crawl));
        return wantsSlide(crawl);
    }
    static void register(){
        var bus=NeoForge.EVENT_BUS;
        WorkshopClient.slideRequest=ParCoolStride::requestSlide;
        bus.addListener((InputEvent.Key e)->{
            var o=Minecraft.getInstance().options;
            if(ParCoolKeyBinds.CRAWL.key().matches(e.getKey(),e.getScanCode())&&e.getAction()!=GLFW_REPEAT)
                crawlEdge(e.getAction()==GLFW_PRESS);
            key(e.getAction(),o.keySprint.matches(e.getKey(),e.getScanCode()),o.keyShift.matches(e.getKey(),e.getScanCode()));
        });
        bus.addListener((InputEvent.MouseButton.Post e)->{
            var o=Minecraft.getInstance().options;
            if(ParCoolKeyBinds.CRAWL.key().matchesMouse(e.getButton()))crawlEdge(e.getAction()==GLFW_PRESS);
            key(e.getAction(),o.keySprint.matchesMouse(e.getButton()),o.keyShift.matchesMouse(e.getButton()));
        });
        bus.addListener((ClientTickEvent.Pre e)->{
            crawlEdge(ParCoolKeyBinds.CRAWL.key().isDown());
            transferTick();
            if(owner==null)return;
            if(!ready(owner)){owner=null;first=slide=-1;armed=false;return;}
            if(owner.tickCount-first>WorkshopOptions.RUN_WINDOW.get())first=-1;
            if(slide>=0&&owner.tickCount-slide>1&&!Parkourability.get(owner).get(ParCoolActions.SLIDE).isDoing())slide=-1;
            if(!shared()||!ParCoolKeyBinds.FAST_MOVE.key().isDown()||
                    AbstractLocalStamina.get(owner).isExhausted())armed=false;
        });
    }
    public static String climbStatus(){
        var p=Minecraft.getInstance().player;
        if(p!=null){
            if(!Parkourability.get(p).isActive())return "跑酷已关闭";
            if(AbstractLocalStamina.get(p).isExhausted())return "体力耗尽";
        }
        return ParkourBridge.climbStatus(p);
    }
    public static String hangMode(){return ParCool.getConfig().client().get(ParCoolActions.HANG_ON).continuousInputType().get().name();}
    public static void hangMode(String name){
        var value=ParCool.getConfig().client().get(ParCoolActions.HANG_ON).continuousInputType();
        value.set(GeneralInputType.Continuation.valueOf(name));value.save();
    }
    private static boolean shared(){
        var o=Minecraft.getInstance().options;
        return WorkshopOptions.TWO_STAGE_RUN.get()&&!o.toggleSprint().get()&&!o.keySprint.isUnbound()
                &&o.keySprint.same(ParCoolKeyBinds.FAST_MOVE.key())
                &&ParCool.getConfig().client().get(ParCoolActions.FAST_RUN).continuousInputType().get()
                    ==GeneralInputType.Continuation.DOWN_KEY;
    }
    private static boolean ready(LocalPlayer p){
        var m=Minecraft.getInstance();
        return p!=null&&p==m.player&&p.isAlive()&&m.screen==null&&m.getOverlay()==null&&m.isWindowActive()
                &&!p.isPassenger()&&!p.isSpectator()&&!p.getAbilities().flying&&!p.isFallFlying()&&!p.isInWater()
                &&!WorkshopProne.owned(p)&&WorkshopProne.diveWeight(p,1)<=0
                // ParCool itself uses the swimming pose while sliding on land.
                &&(!WorkshopProne.prone(p)||(slide>=0&&Parkourability.get(p).get(ParCoolActions.SLIDE).isDoing()))
                &&Parkourability.get(p).isActive();
    }
    private static void key(int action,boolean sprint,boolean sneak){
        if((!sprint&&!sneak)||action==GLFW_REPEAT)return;
        var m=Minecraft.getInstance();var p=m.player;
        if(owner!=p||!ready(p)){first=slide=-1;armed=false;owner=null;}
        if(!ready(p))return;
        owner=p;
        if(sprint&&shared()){
            if(action==GLFW_RELEASE){armed=false;return;}
            if(!m.options.keySprint.isActiveAndMatches(m.options.keySprint.getKey())||
                    WorkshopProne.prone(p)||ParkourBridge.active(p)||AbstractLocalStamina.get(p).isExhausted()){
                first=-1;armed=false;return;
            }
            armed=first>=0&&p.tickCount-first<=WorkshopOptions.RUN_WINDOW.get();
            first=armed?-1:p.tickCount;
        }else if(sneak&&action==GLFW_PRESS&&WorkshopOptions.RUN_SLIDE.get()
                &&!m.options.toggleCrouch().get()&&p.onGround()&&p.isSprinting()
                &&m.options.keyShift.isActiveAndMatches(m.options.keyShift.getKey())
                &&Parkourability.get(p).get(ParCoolActions.FAST_RUN).isDoing()
                &&(!WorkshopOptions.PARKOUR_HANDS.get()||!ParkourBridge.denied(p,"Slide"))){
            slide=p.tickCount;
        }
    }
    static boolean blockRun(LocalPlayer p){
        return shared()&&(!armed||owner!=p||!ready(p)||!p.input.hasForwardImpulse());
    }
    static void runFinished(){armed=false;}
    static void slideFinished(){
        slide=-1;
        var p=transfer;
        if(p==null||finished>=0||p!=Minecraft.getInstance().player||!p.isAlive()||!p.onGround()||p.isInWater())return;
        finished=p.tickCount;
        ParkourBridge.release(p,"Crawl");
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new WorkshopProne.Settle());
    }
    static boolean handingOff(LocalPlayer p){return transfer==p&&finished>=0;}
    public static boolean holdingSlide(Object crawl){
        var p=owner;
        if(p==null||slide<0||!ready(p)||!WorkshopOptions.RUN_SLIDE.get()
                ||!Minecraft.getInstance().options.keyShift.isDown())return false;
        var ability=Parkourability.get(p);
        return ability.get(ParCoolActions.CRAWL)==crawl&&ability.get(ParCoolActions.SLIDE).isDoing()
                &&(!WorkshopOptions.PARKOUR_HANDS.get()||!ParkourBridge.denied(p,"Slide"));
    }
    public static boolean wantsSlide(Object crawl){
        var p=owner;
        return p!=null&&slide>=0&&p.tickCount-slide<=1&&ready(p)&&WorkshopOptions.RUN_SLIDE.get()
                &&Parkourability.get(p).get(ParCoolActions.CRAWL)==crawl&&p.getForcedPose()==null
                &&(!WorkshopOptions.PARKOUR_HANDS.get()||!ParkourBridge.denied(p,"Slide"));
    }
}
