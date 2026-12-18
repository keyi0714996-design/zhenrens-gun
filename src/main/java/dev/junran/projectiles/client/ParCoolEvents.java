package dev.junran.projectiles.client;

import com.alrex.parcool.api.action.*;
import com.alrex.parcool.api.ParCoolAttributes;
import com.alrex.parcool.api.client.gui.ParCoolHUDEvent;
import com.atsuishio.superbwarfare.client.overlay.StaminaOverlay;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import com.alrex.parcool.api.stamina.AbstractLocalStamina;
import com.alrex.parcool.common.Parkourability;
import com.alrex.parcool.common.action.impl.HorizontalWallRun;
import com.alrex.parcool.common.action.impl.Dodge;
import com.alrex.parcool.common.action.impl.SlideDown;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import dev.junran.gunworkshop.WorkshopOptions;
import dev.junran.gunworkshop.WorkshopProne;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.NeoForge;

/** Loaded only on ParCool 4 clients. Each local action already pays its own base cost. */
final class ParCoolEvents {
    private static final ResourceLocation SPEED=ResourceLocation.fromNamespaceAndPath("junran_gun_workshop","parkour_bonus");
    // Only the private integrated server owns these values. ParCool reads them
    // when an action begins and manages the actual movement modifier itself.
    private static void bonus(AttributeInstance stat,int percent){
        if(stat==null)return;
        var previous=stat.getModifier(SPEED);
        double scale=(percent-100)*.01;
        if(previous!=null){
            if(previous.amount()==scale)return;
            stat.removeModifier(SPEED);
        }
        if(scale!=0)stat.addTransientModifier(new AttributeModifier(SPEED,scale,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
    private static boolean useParkourHud(){
        if(WorkshopOptions.STAMINA_HUD.get()!=WorkshopOptions.StaminaHud.PARCOOL)return false;
        var player=net.minecraft.client.Minecraft.getInstance().player;
        var ability=player==null?null:Parkourability.get(player);
        return ability!=null&&ability.isActive();
    }
    static void register(){
        var bus=NeoForge.EVENT_BUS;
        bus.addListener((ParCoolHUDEvent.Render.Stamina.Pre e)->{
            if(!useParkourHud())e.setCanceled(true);
        });
        bus.addListener((RenderGuiLayerEvent.Pre e)->{
            if(e.getName().equals(StaminaOverlay.INSTANCE.getID())&&useParkourHud())e.setCanceled(true);
        });
        ParCoolStride.register();
        // Standing still with sneak held starts ParCool's looping, body-locked
        // wind-up. Only drop that clip, not the action, jump or other animators.
        bus.addListener((com.alrex.parcool.client.animation.system.event.AnimationUpdateEvent.Pre e)->{
            var processor=e.getProcessor();
            if(!processor.isIdle()&&CommonGunPose.applies(e.getPlayer()))
                processor.stopImmediately(com.alrex.parcool.client.animation.AnimationRegistries.get().animations().JUMP_CHARGING);
        });
        TurnCamera.register(bus);
        bus.addListener(FastRunView::camera);
        bus.addListener((PlayerTickEvent.Pre e)->{
            if(!(e.getEntity() instanceof net.minecraft.server.level.ServerPlayer p))return;
            boolean solo=!p.server.isDedicatedServer()&&!p.server.isPublished();
            bonus(p.getAttribute(ParCoolAttributes.FAST_RUN_SPEED),solo?WorkshopOptions.RUN_BONUS.get():100);
            bonus(p.getAttribute(ParCoolAttributes.FAST_SWIM_SPEED),solo?WorkshopOptions.SWIM_BONUS.get():100);
        });
        bus.addListener((net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered e)->{
            if((e.isAttack()||e.isUseItem())&&ParkourBridge.useLocked(net.minecraft.client.Minecraft.getInstance().player,e.getHand())){
                e.setSwingHand(false);
                e.setCanceled(true);
            }
        });
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut e)->{FastRunView.clear();ParkourBridge.reset();ParCoolStride.reset();});
        bus.addListener(net.neoforged.bus.api.EventPriority.LOWEST,(PlayerTickEvent.Post e)->{
            var p=e.getEntity();
            if(!p.level().isClientSide)return;
            if(p instanceof LocalPlayer&&!Parkourability.get(p).isActive())ParkourBridge.forget(p);
            else ParkourBridge.advance(p);
            FastRunView.tick(p);
        });
        bus.addListener((ParCoolActionEvent.TryToStart e)->{if(conflicts(e))e.setCanceled(true);});
        bus.addListener((ParCoolActionEvent.TryToContinue e)->{if(conflicts(e))e.setCanceled(true);});
        bus.addListener((ParCoolActionEvent.Start.Post e)->{
            if(!e.getPlayer().level().isClientSide)return;
            if(enabled()&&e.getPlayer() instanceof LocalPlayer p&&(name(e).equals("Dodge")||name(e).equals("Breakfall"))
                    &&dev.junran.gunworkshop.BallisticShields.isShield(p.getUseItem())){
                var mode=net.minecraft.client.Minecraft.getInstance().gameMode;
                if(mode!=null)mode.releaseUsingItem(p);
            }
            claim(e,e.getAction() instanceof ContinuableAction?1:7);
            surcharge(e,StaminaConsumption.Type.START);
        });
        bus.addListener((ParCoolActionEvent.Tick.Post e)->{
            var p=e.getPlayer();
            if(!p.level().isClientSide)return;
            // Remote start/finish packets bypass the local Try/Start/Finish events.
            if(!(e.getAction() instanceof ContinuableAction a)){
                if(name(e).equals("Breakfall")||(!(p instanceof LocalPlayer)&&name(e).equals("WallRun"))){
                    int age=e.getAction().getTickSinceStarted();
                    int last=name(e).equals("Breakfall")?9:7;
                    if(age>=0&&age<=last)claim(e,last-age);
                }
                return;
            }
            if(!a.isDoing()){
                if(!(p instanceof LocalPlayer))ParkourBridge.release(p,name(e));
                return;
            }
            if(p instanceof LocalPlayer local&&name(e).equals("Crawl")&&ParCoolStride.handingOff(local))return;
            claim(e,1);
            surcharge(e,StaminaConsumption.Type.WORKING);
        });
        bus.addListener((ParCoolActionEvent.Finish.Post e)->{
            if(!e.getPlayer().level().isClientSide)return;
            if(e.getPlayer() instanceof LocalPlayer){
                if(name(e).equals("FastRun"))ParCoolStride.runFinished();
                if(name(e).equals("Slide")||name(e).equals("Crawl"))ParCoolStride.slideFinished();
            }
            ParkourBridge.release(e.getPlayer(),name(e));
            surcharge(e,StaminaConsumption.Type.FINISH);
        });
    }
    private static String name(ParCoolActionEvent e){return e.getAction().getClass().getSimpleName();}
    private static boolean enabled(){return WorkshopOptions.PARKOUR_HANDS.get();}
    private static boolean conflicts(ParCoolActionEvent e){
        if(!(e.getPlayer() instanceof LocalPlayer p))return false;
        String action=name(e);
        if(action.equals("FastRun"))return ParCoolStride.blockRun(p);
        if(action.equals("Crawl"))return WorkshopProne.owned(p)||WorkshopProne.diveWeight(p,1)>0;
        // Shift can also arm a standing jump. Its animation replaces the prone root rotation.
        if(WorkshopProne.owned(p)&&(action.equals("ChargeJump")||action.equals("Dodge")))return true;
        if(!enabled())return false;
        if(dev.junran.gunworkshop.ThrowGesture.using(p)&&e instanceof ParCoolActionEvent.TryToStart)return true;
        if(action.equals("Dive"))
            return WorkshopProne.diveWeight(p,1)>0||WorkshopProne.owned(p);
        return ParkourBridge.denied(p,action);
    }
    // 4.0.2.0 publishes the side to clients, but exposes no public getter for it.
    private static final java.lang.reflect.Field WALL_SIDE=property(HorizontalWallRun.class,"propertyLeftToWall");
    private static final java.lang.reflect.Field ROLL_TYPE=property(Dodge.class,"propertyAnimationType");
    private static java.lang.reflect.Field property(Class<?> owner,String name){
        try{
            var f=owner.getDeclaredField(name);
            if(f.trySetAccessible())return f;
        }catch(ReflectiveOperationException|RuntimeException ignored){}
        com.mojang.logging.LogUtils.getLogger().warn("ParCool {} unavailable; using neutral pose",name);
        return null;
    }
    private static int side(ParCoolActionEvent e){
        if(e.getAction() instanceof Dodge dodge&&ROLL_TYPE!=null){
            try{
                if(ROLL_TYPE.get(dodge) instanceof SynchronizedProperty<?> prop&&prop.get() instanceof Enum<?> type){
                    if(e instanceof ParCoolActionEvent.Start.Post&&e.getPlayer() instanceof LocalPlayer)prop.setDirty(true);
                    return switch(type.name()){
                        case "LEFT" -> ParkourBridge.LEFT;
                        case "RIGHT" -> ParkourBridge.RIGHT;
                        default -> 0;
                    };
                }
            }catch(IllegalAccessException ignored){}
            return 0;
        }
        if(e.getAction() instanceof HorizontalWallRun wall&&WALL_SIDE!=null){
            try{
                if(WALL_SIDE.get(wall) instanceof SynchronizedProperty<?> prop&&prop.get() instanceof Boolean left){
                    // ParCool packs dirty values after Start.Post. A new observer may not
                    // have seen the last run, even if the wall side hasn't changed.
                    if(e instanceof ParCoolActionEvent.Start.Post&&e.getPlayer() instanceof LocalPlayer)prop.setDirty(true);
                    return left?ParkourBridge.LEFT:ParkourBridge.RIGHT;
                }
            }catch(IllegalAccessException ignored){}
        }else if(e.getAction() instanceof SlideDown down){
            float delta=down.getBlendFactorLeftToWall()-down.getBlendFactorRightToWall();
            if(Math.abs(delta)>.05f)return delta>0?ParkourBridge.LEFT:ParkourBridge.RIGHT;
            if(down.getBlendFactorBackToWall()>.5f)return ParkourBridge.arm(e.getPlayer().getMainArm().getOpposite());
        }
        return ParkourBridge.BOTH;
    }
    private static void claim(ParCoolActionEvent e,int ticks){
        if(!enabled())return;
        ParkourBridge.claim(e.getPlayer(),name(e),ticks,side(e));
        if(e.getAction() instanceof com.alrex.parcool.common.action.impl.HangOn hang)
            ParkourBridge.wall(e.getPlayer(),hang.getWallVec(1f));
        else if(e.getAction() instanceof com.alrex.parcool.common.action.impl.ClimbUp climb)
            ParkourBridge.wall(e.getPlayer(),climb.getWallVec(1f));
    }
    private static void surcharge(ParCoolActionEvent e,StaminaConsumption.Type phase){
        if(!(e.getPlayer() instanceof LocalPlayer p)||!WorkshopOptions.PARCOOL.get())return;
        var ability=Parkourability.get(p);
        if(!ability.isActive())return;
        double base=ability.getCost(e.getAction().getEntry(),phase);
        if(!(base>0)||!Double.isFinite(base))return;
        var pool=AbstractLocalStamina.get(p);
        if(pool.isInfinite()||pool.isExhausted())return;
        double extra=base*(SharedStamina.loadFactor(p)-1);
        if(extra>0)pool.consume(extra);
    }
}
