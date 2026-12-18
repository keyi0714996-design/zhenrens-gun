package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.*;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class DualPistols {
    private DualPistols(){}
    public static boolean paired(LivingEntity p){
        if(!(p instanceof Player)||p.isPassenger())return false;
        var main=p.getMainHandItem();var off=p.getOffhandItem();
        if(!(main.getItem() instanceof GunItem)||!(off.getItem() instanceof GunItem))return false;
        var a=GunHandling.classify(main);var b=GunHandling.classify(off);
        if(a==GunHandling.SIDEARM&&b==GunHandling.SIDEARM)return true;
        return (a==GunHandling.COMPACT||a==GunHandling.SIDEARM)
                && (b==GunHandling.COMPACT||b==GunHandling.SIDEARM) && GunHandling.canPair(main,off);
    }
    public static InteractionHand side(LivingEntity p,boolean right){return (p.getMainArm()==HumanoidArm.RIGHT)==right?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;}
    public static float magazinePhase(ItemStack stack,float partial){
        var data=GunData.from(stack);
        if(!data.reloading() || data.reload.stage()!=0 || stack.is(RoundLoading.REVOLVERS)
            || !data.get(GunProp.RELOAD_TYPES).contains(ReloadType.MAGAZINE))return -1;
        return net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.lerp(partial,data.reload.previousProgress(),data.reload.currentProgress()),0,1);
    }
    public static float below(float t){
        return ease(t,.21f,.48f)*(1-ease(t,.73f,1));
    }
    public static float ease(float t,float a,float b){float x=net.minecraft.util.Mth.clamp((t-a)/(b-a),0,1);return x*x*(3-2*x);}
    public static ItemStack edit(Player p){return paired(p)?p.getItemInHand(side(p,true)):p.getMainHandItem();}
    public static boolean linked(Player p){return edit(p).getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getBoolean("WorkshopDualLinked");}
    public static boolean raised(Player p){return edit(p).getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getBoolean("WorkshopPairCarry");}
    public static boolean focused(Player p){long remaining=edit(p).getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getLong("WorkshopPairFocusUntil")-p.level().getGameTime();return linked(p)&&!FastRun.active(p)&&!FastRun.sliding(p)&&remaining>0&&(p.level().isClientSide||remaining<=14);}
    public static final int LEFT=0,RIGHT=1,FOCUS=2,RELEASE=3,SWITCH=4,CARRY=5,RELOAD_ONE=6,RELOAD_BOTH=7,READY=8,TRIGGER=9,STOP=10,HELD=11,SLIDE_MAIN=12,GRIP=13;
    private static final class Burst {
        final ItemStack left,right;final int slot;boolean nextRight;long expires,next;
        Burst(ServerPlayer p,long now){left=p.getItemInHand(side(p,false));right=edit(p);slot=p.getInventory().selected;nextRight=readyCount(GunData.from(right))>=readyCount(GunData.from(left));expires=now+9;}
        boolean valid(ServerPlayer p){return !FastRun.sliding(p)&&p.isAlive()&&!p.isSpectator()&&!p.isUsingItem()&&(!p.isSprinting()||FastRun.active(p))&&p.containerMenu==p.inventoryMenu&&paired(p)&&slot==p.getInventory().selected&&left==p.getItemInHand(side(p,false))&&right==edit(p)&&linked(p)&&!raised(p)&&!p.hasEffect(com.atsuishio.superbwarfare.init.ModMobEffects.SHOCK);}
    }
    private static final java.util.Map<ServerPlayer,Burst> bursts=new java.util.WeakHashMap<>();
    static int readyCount(GunData gun){
        return dev.junran.gunworkshop.bridge.ImportedLaserRuntime.hasSink(gun)
                ?(gun.overHeat.get()?0:Math.max(1,(int)Math.ceil(100-gun.heat.get()))) : gun.ammo.get();
    }
    private static boolean unavailable(ServerPlayer p,ItemStack st){var gun=GunData.from(st);return readyCount(gun)<=0||gun.reloading()||gun.reload.time()>0||PairReload.parked(p,st);}
    private static void advance(ServerPlayer p,Burst b,long now){if(now<b.next)return;boolean r=b.nextRight;var st=r?b.right:b.left;
        if(unavailable(p,st)){if(readyCount(GunData.from(st))==0)PairReload.auto(p,st);r=!r;st=r?b.right:b.left;if(unavailable(p,st))return;}
        if(fire(p,st,focused(p))){b.nextRight=!r;b.next=now+Math.max(1,(int)Math.ceil(600./Math.max(1,GunData.from(st).get(GunProp.RPM))));}
    }
    public record Input(int slot,int action) implements CustomPacketPayload {
        static final Type<Input> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:paired_input"));public Type<Input> type(){return ID;}
    }
    static void register(IEventBus bus){net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.PlayerTickEvent.Post e)->{if(e.getEntity() instanceof ServerPlayer p){var b=bursts.get(p);if(b!=null){long t=p.level().getGameTime();if(b.expires<t||!b.valid(p))bursts.remove(p);else advance(p,b,t);}}});bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1").playToServer(Input.ID,StreamCodec.<RegistryFriendlyByteBuf,Input>of((b,m)->{b.writeByte(m.slot);b.writeByte(m.action);},b->new Input(b.readUnsignedByte(),b.readUnsignedByte())),(m,c)->{if(c.player() instanceof ServerPlayer p)input(p,m);}));}
    private static void input(ServerPlayer p,Input m){
        if(m.action==STOP){bursts.remove(p);return;}
        if(m.slot!=p.getInventory().selected||!p.isAlive()||p.isSpectator()||p.containerMenu!=p.inventoryMenu||p.hasEffect(com.atsuishio.superbwarfare.init.ModMobEffects.SHOCK))return;
        if(m.action==GRIP){
            if(!GunHandling.canSwitchGrip(p))return;
            boolean single=!GunHandling.singleReady(p);
            CustomData.update(DataComponents.CUSTOM_DATA,p.getMainHandItem(),tag->tag.putBoolean(GunHandling.SINGLE_GRIP,single));
            p.displayClientMessage(net.minecraft.network.chat.Component.translatable(single?"junran.grip.single":"junran.grip.two"),true);
            return;
        }
        if(!paired(p))return;
        var right=edit(p);boolean together=linked(p);long now=p.level().getGameTime();
        // Slide is temporary: never change the linked mode, selected slot or either item.
        if(FastRun.sliding(p)){
            bursts.remove(p);
            if(m.action==RELEASE)CustomData.update(DataComponents.CUSTOM_DATA,right,t->t.remove("WorkshopPairFocusUntil"));
            if(m.action==SLIDE_MAIN&&!p.isUsingItem()&&!raised(p)&&!unavailable(p,p.getMainHandItem()))fire(p,p.getMainHandItem(),false);
            return;
        }
        if(m.action==SLIDE_MAIN)return;
        if(m.action==RELOAD_ONE || m.action==RELOAD_BOTH){PairReload.request(p,m.action==RELOAD_BOTH);return;}
        if(m.action==CARRY && PairReload.turning(p))return;
        if(m.action==CARRY && PairReload.twins(p) && CowboyHolster.wornBy(p)){CowboyHolster.exchange(p);return;}
        if(m.action==CARRY){CustomData.update(DataComponents.CUSTOM_DATA,right,t->{t.putBoolean("WorkshopPairCarry",!t.getBoolean("WorkshopPairCarry"));t.remove("WorkshopPairFocusUntil");});return;}
        if(m.action==SWITCH){bursts.remove(p);CustomData.update(DataComponents.CUSTOM_DATA,right,t->{t.putBoolean("WorkshopDualLinked",!together);t.remove("WorkshopPairFocusUntil");});p.displayClientMessage(net.minecraft.network.chat.Component.translatable(together?"junran.dual.split":"junran.dual.linked"),true);return;}
        if(m.action==READY){CustomData.update(DataComponents.CUSTOM_DATA,right,t->t.remove("WorkshopPairCarry"));return;}
        if(m.action==FOCUS&&FastRun.active(p))return;
        if(m.action==RELEASE || m.action==FOCUS && together){CustomData.update(DataComponents.CUSTOM_DATA,right,t->{if(m.action==RELEASE)t.remove("WorkshopPairFocusUntil");else t.putLong("WorkshopPairFocusUntil",now+14);});return;}
        if(together && (m.action==TRIGGER||m.action==HELD)){var b=bursts.get(p);if(b==null&&m.action==TRIGGER){b=new Burst(p,now);if(b.valid(p)){bursts.put(p,b);advance(p,b,now);}}else if(b!=null&&b.valid(p))b.expires=now+9;return;}
        if((m.action!=LEFT&&m.action!=RIGHT)||together || p.isUsingItem() || p.isSprinting()&&!FastRun.active(p))return;
        if(raised(p)){CustomData.update(DataComponents.CUSTOM_DATA,right,t->t.remove("WorkshopPairCarry"));}
        if(m.action==LEFT||together)fire(p,p.getItemInHand(side(p,false)),focused(p));
        if(m.action==RIGHT||together)fire(p,right,focused(p));
    }
    private static boolean fire(ServerPlayer p,ItemStack stack,boolean aim){var gun=GunData.from(stack);long now=p.level().getGameTime(),last=WorkshopShot.time(stack);
        if(PairReload.turning(p)||gun.reloading()||gun.shootTimer.get()>0||p.getCooldowns().isOnCooldown(stack.getItem())||last!=Long.MIN_VALUE&&now>=last&&now-last<Math.ceil(1200./Math.max(1,gun.get(GunProp.RPM))))return false;
        if(stack.is(RoundLoading.REVOLVERS)&&!RevolverCylinder.ready(stack,now))return false;
        if(aim||linked(p)){if(readyCount(gun)==0){PairReload.auto(p,stack);return false;}}
        boolean focusSpread=aim||!MuzzleOrigin.Rule.HIP_SPREAD.enabled(p.level());
        CowboyDraw.dispatch(p,gun,gun.get(GunProp.SPREAD)*(focusSpread?.80:1),aim);
        boolean shot=WorkshopShot.time(stack)==now && last!=now;
        if(linked(p)&&readyCount(gun)==0&&!FastRun.sliding(p))PairReload.auto(p,stack);return shot;
    }
}
