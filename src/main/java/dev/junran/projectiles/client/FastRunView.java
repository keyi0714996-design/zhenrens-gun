package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.event.ClickEventHandler;
import com.atsuishio.superbwarfare.event.ClientEventHandler;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import dev.junran.gunworkshop.*;
import dev.junran.gunworkshop.client.DualPistolView;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** Visible carry is independent of traversal's exclusive input lock. */
public final class FastRunView {
    private FastRunView(){}
    private static final class State {
        float previous,run,previousCarry,carry,previousFire,fire;
        float previousSlide,slide;
        int until=-1,slideStart;
    }
    private static final WeakHashMap<Player,State> states=new WeakHashMap<>();
    static void clear(){states.clear();}
    private static boolean held(LivingEntity p){return GunHandling.heldStack(p).getItem() instanceof GunItem;}
    public static void confirm(Player p,boolean off,ResourceLocation id){
        if(p instanceof LocalPlayer local)SharedStamina.shot(local,off,id);
        if(FastRun.active(p))reveal(p,8);
    }
    public static void request(Player p){if(FastRun.active(p)&&held(p))reveal(p,4);}
    private static void reveal(Player p,int ticks){
        var s=states.computeIfAbsent(p,k->new State());s.until=Math.max(p.tickCount+ticks,s.until);
    }
    // One continuous first-person blend across ordinary sprint and FastRun.
    // The ordinary sprint does not require ParCool or the FastRun setting.
    public static float pistolCarry(Player p,float previous,boolean ordinary){
        var state=states.get(p);
        boolean fast=FastRun.active(p);
        boolean raised=fast&&state!=null&&p.tickCount<=state.until;
        boolean carry=fast?WorkshopOptions.RUN_STOW.get()&&!raised:ordinary&&p.isSprinting();
        return Mth.approach(previous,carry?1:0,raised?.5f:.25f);
    }
    public static void stopAim(){
        DualPistolView.release(true);
        ClickEventHandler.switchZoom=false;
        if(ClientEventHandler.zoom)ClickEventHandler.INSTANCE.handleWeaponUseRelease();
        ClientEventHandler.zoom=false;ClientEventHandler.breath=false;
    }
    static void tick(Player p){
        boolean fast=FastRun.active(p);
        boolean slide=ParkourBridge.slideHand(p)!=null;
        if(!fast&&!slide&&!states.containsKey(p))return;
        if(fast&&p instanceof LocalPlayer&&held(p))stopAim();
        var s=states.computeIfAbsent(p,k->new State());
        boolean raised=fast&&p.tickCount<=s.until;
        boolean carry=fast&&!raised&&held(p)&&WorkshopOptions.RUN_STOW.get();
        if(!fast)s.until=-1;
        s.previous=s.run;s.run=Mth.approach(s.run,fast?1:0,.2f);
        s.previousFire=s.fire;s.fire=Mth.approach(s.fire,raised?1:0,.32f);
        s.previousCarry=s.carry;s.carry=Mth.approach(s.carry,carry?1:0,raised?.5f:.25f);
        if(slide&&s.slide==0)s.slideStart=p.tickCount;
        s.previousSlide=s.slide;s.slide=Mth.approach(s.slide,slide?1:0,slide?.5f:.25f);
        if(!fast&&!slide&&s.previousSlide==0&&s.previous==0&&s.previousCarry==0&&s.previousFire==0)states.remove(p);
    }
    public static float stow(LivingEntity p,float t){
        var s=states.get(p);if(s==null||!held(p)||!WorkshopOptions.RUN_STOW.get())return 0;
        float v=Mth.lerp(Mth.clamp(t,0,1),s.previousCarry,s.carry);return v*v*(3-2*v);
    }
    private static double amount(LocalPlayer p,float t){
        var s=states.get(p);if(s==null)return 0;
        return Mth.lerp(t,s.previous,s.run)*(1+1.15*Mth.lerp(t,s.previousFire,s.fire))
                *(1+Math.min(.65,(SharedStamina.sway(p)-1)*.4));
    }
    static void camera(ViewportEvent.ComputeCameraAngles event){
        var m=Minecraft.getInstance();var p=m.player;
        if(p==null||m.getCameraEntity()!=p||!m.options.getCameraType().isFirstPerson()||event.getCamera()!=m.gameRenderer.getMainCamera())return;
        float t=(float)event.getPartialTick();double k=amount(p,t)*WorkshopOptions.RUN_CAMERA.get();if(k==0)return;
        double a=(p.tickCount+(double)t)*.79;
        event.setPitch(event.getPitch()+(float)(k*(1.05*Math.sin(2*a)+.23*Math.sin(a))));
        event.setYaw(event.getYaw()+(float)(k*.85*Math.sin(a)));
        event.setRoll(event.getRoll()+(float)(k*1.15*Math.cos(a)));
    }
    public static double sway(LocalPlayer p,float t,boolean vertical){
        double k=amount(p,t)*WorkshopOptions.RUN_SWAY.get();
        double a=(p.tickCount+(double)t)*.79;
        double result=k*(vertical?1.25*Math.cos(2*a+.42):1.8*Math.sin(a+.6));
        var s=states.get(p);
        if(s!=null&&(s.slide>0||s.previousSlide>0)){
            double phase=(p.tickCount-s.slideStart+t)*.44;
            double weight=Mth.lerp(t,s.previousSlide,s.slide)*WorkshopOptions.SLIDE_SWAY.get();
            result+=weight*(vertical?3.4*Math.sin(phase+.8):4.6*Math.cos(phase));
        }
        double dive=WorkshopProne.diveWeight(p,t)*WorkshopOptions.DIVE_SWAY.get();
        if(dive>0)result+=dive*(vertical?5.8*Math.sin(a*.66):4.8*Math.cos(a*.66));
        return result;
    }
}
