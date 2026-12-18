package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.*;
import com.atsuishio.superbwarfare.event.GunEventHandler;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import java.util.WeakHashMap;

public final class PairReload {
    private PairReload(){}
    private static final String PARK="WorkshopParkedRevolver";
    private enum Step { INSERT, LOAD, DRAW }
    private static final int TRANSFER_TICKS=6;
    private record Turn(ItemStack left,ItemStack right,int slot,long start,boolean second,Step step,boolean seen,boolean continueOther){
        ItemStack stored(){return second?left:right;}
        ItemStack loading(){return second?right:left;}
    }
    private static final WeakHashMap<ServerPlayer,Turn> turns=new WeakHashMap<>();
    private record VisualStart(long stamp,int step,int tick){}
    private static final WeakHashMap<Player,VisualStart[]> visuals=new WeakHashMap<>();
    public static boolean twins(Player p){return DualPistols.paired(p)&&p.getMainHandItem().is(RoundLoading.REVOLVERS)&&p.getOffhandItem().is(RoundLoading.REVOLVERS);}
    public static boolean turning(ServerPlayer p){return turns.containsKey(p);}
    private static net.minecraft.nbt.CompoundTag state(Player p,ItemStack st){
        var t=st.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe().getCompound(PARK);
        return t.hasUUID("Owner")&&t.getUUID("Owner").equals(p.getUUID())&&t.getLong("Until")>=p.level().getGameTime()&&DualPistols.paired(p)&&CowboyHolster.wornBy(p)?t:null;
    }
    public static boolean parked(Player p,ItemStack stack){var t=state(p,stack);return t!=null&&t.getInt("Step")==Step.LOAD.ordinal();}
    /** -1: hand has its ordinary animation. Otherwise 0 = holding, 1 = seated at the actual pocket. */
    public static float transfer(Player p, ItemStack stack,float partial) {
        var t=state(p,stack);if(t==null||t.getInt("Step")==Step.LOAD.ordinal())return -1;
        long stamp=t.getLong("Start");int step=t.getInt("Step");
        float age=p.level().getGameTime()-stamp;
        if(p.level().isClientSide){
            int i=stack==p.getOffhandItem()?1:0;var entries=visuals.computeIfAbsent(p,k->new VisualStart[2]);var v=entries[i];
            if(v==null||v.stamp()!=stamp||v.step()!=step)entries[i]=v=new VisualStart(stamp,step,p.tickCount);
            age=p.tickCount-v.tick();
        }
        float u=(float)net.minecraft.util.Mth.smoothstep(net.minecraft.util.Mth.clamp((age+partial)/TRANSFER_TICKS,0,1));
        return t.getInt("Step")==Step.DRAW.ordinal()?1-u:u;
    }
    public static InteractionHand loadingHand(net.minecraft.world.entity.LivingEntity actor){
        if(!(actor instanceof Player p)||!DualPistols.paired(p))return null;
        if(parked(p,p.getOffhandItem()))return InteractionHand.MAIN_HAND;
        if(parked(p,p.getMainHandItem()))return InteractionHand.OFF_HAND;
        return null;
    }
    private static void mark(ServerPlayer p,ItemStack st,Step step){CustomData.update(DataComponents.CUSTOM_DATA,st,n->{if(step==null)n.remove(PARK);else{var t=new net.minecraft.nbt.CompoundTag();t.putUUID("Owner",p.getUUID());t.putInt("Step",step.ordinal());t.putLong("Start",p.level().getGameTime());t.putLong("Until",p.level().getGameTime()+450);n.put(PARK,t);}});}
    private static boolean can(ServerPlayer p,ItemStack st){var g=GunData.from(st);return !g.reloading() && g.reload.time()==0 && g.bolt.actionTimer.get()==0 && !g.useBackpackAmmo() && (BoxMagazine.uses(p,g)?BoxMagazine.reserve(p,g)>0:(g.ammo.get()<g.get(GunProp.MAGAZINE)+(g.item.hasBulletInBarrel(g)?1:0)&&g.hasBackupAmmo(p)));}
    private static void start(ServerPlayer p,ItemStack st){GunEventHandler.INSTANCE.tryStartReload(p,GunData.from(st),true);}
    static void auto(ServerPlayer p,ItemStack st){if(!turning(p)&&can(p,st)){if(st.is(RoundLoading.REVOLVERS)){if(CowboyHolster.hasPocket(p))parkFor(p,st,false);}else start(p,st);}}
    private static void parkFor(ServerPlayer p,ItemStack loading,boolean more){var l=p.getItemInHand(DualPistols.side(p,false));var r=DualPistols.edit(p);
        var s=new Turn(l,r,p.getInventory().selected,p.level().getGameTime(),loading==r,Step.INSERT,false,more);
        turns.put(p,s);mark(p,s.stored(),s.step);p.inventoryMenu.broadcastChanges();}
    public static void request(ServerPlayer p,boolean both){
        if(!DualPistols.paired(p)||!p.isAlive()||p.isSpectator()||p.containerMenu!=p.inventoryMenu||turning(p)||p.hasEffect(com.atsuishio.superbwarfare.init.ModMobEffects.SHOCK))return;
        var l=p.getItemInHand(DualPistols.side(p,false));var r=p.getItemInHand(DualPistols.side(p,true));boolean a=can(p,l),b=can(p,r);
        if(both && (a&&l.is(RoundLoading.REVOLVERS)||b&&r.is(RoundLoading.REVOLVERS))&&!CowboyHolster.hasPocket(p)){p.displayClientMessage(Component.translatable(CowboyHolster.wornBy(p)?"junran.dual.need_pocket":"junran.dual.need_belt"),true);return;}
        if(!a&&!b){if(both){BoxMagazine.noSpare(p,l);BoxMagazine.noSpare(p,r);}return;}
        if(both&&twins(p)){
            if(!CowboyHolster.wornBy(p)){p.displayClientMessage(Component.translatable("junran.dual.need_belt"),true);return;}
            if(GunData.from(l).reloading()||GunData.from(r).reloading())return;
            if(!CowboyHolster.hasPocket(p)){p.displayClientMessage(Component.translatable("junran.dual.need_pocket"),true);return;}
            parkFor(p,a?l:r,a&&b);
        }else if(both && (a&&l.is(RoundLoading.REVOLVERS)||b&&r.is(RoundLoading.REVOLVERS)) && CowboyHolster.hasPocket(p)){parkFor(p,a&&l.is(RoundLoading.REVOLVERS)?l:r,a&&b);}
        else if(both){if(a)start(p,l);if(b)start(p,r);}
        else {var loading=a&&(!b||GunData.from(l).ammo.get()<GunData.from(r).ammo.get())?l:r;if(loading.is(RoundLoading.REVOLVERS)){if(!CowboyHolster.hasPocket(p)){p.displayClientMessage(Component.translatable(CowboyHolster.wornBy(p)?"junran.dual.need_pocket":"junran.dual.need_belt"),true);return;}parkFor(p,loading,false);}else start(p,loading);}
        p.inventoryMenu.broadcastChanges();
    }
    private static void end(ServerPlayer p){var s=turns.remove(p);if(s!=null){mark(p,s.left,null);mark(p,s.right,null);p.inventoryMenu.broadcastChanges();}}
    public static void register(){NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e)->{if(!(e.getEntity() instanceof ServerPlayer p))return;var s=turns.get(p);if(s==null)return;
        var now=p.level().getGameTime();if(!p.isAlive()||p.containerMenu!=p.inventoryMenu||!CowboyHolster.hasPocket(p)||!DualPistols.paired(p)||s.slot!=p.getInventory().selected||s.left!=p.getItemInHand(DualPistols.side(p,false))||s.right!=p.getItemInHand(DualPistols.side(p,true))||now-s.start>440){end(p);return;}
        if(s.step==Step.INSERT){
            if(now-s.start<TRANSFER_TICKS)return;
            if(!can(p,s.loading())){end(p);return;}
            mark(p,s.stored(),Step.LOAD);turns.put(p,new Turn(s.left,s.right,s.slot,now,s.second,Step.LOAD,false,s.continueOther));start(p,s.loading());p.inventoryMenu.broadcastChanges();return;
        }
        if(s.step==Step.DRAW){
            if(now-s.start<TRANSFER_TICKS)return;
            end(p);if(s.continueOther&&can(p,s.stored())){if(s.stored().is(RoundLoading.REVOLVERS))parkFor(p,s.stored(),false);else start(p,s.stored());}return;
        }
        var g=GunData.from(s.loading());if(g.reloading()||g.reload.time()>0){if(!s.seen)turns.put(p,new Turn(s.left,s.right,s.slot,s.start,s.second,s.step,true,s.continueOther));return;}
        if(!s.seen&&now-s.start<5)return;
        mark(p,s.stored(),Step.DRAW);turns.put(p,new Turn(s.left,s.right,s.slot,now,s.second,Step.DRAW,false,s.seen&&s.continueOther));p.inventoryMenu.broadcastChanges();
    });NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{if(e.getEntity() instanceof ServerPlayer p)end(p);});}
}
