package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.data.gun.GunData;
import dev.junran.gunworkshop.*;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;

/** Slot packets can arrive between two rendered frames in one simulation tick.
 * Start from the observed elapsed time, then draw continuously on the player's local clock. */
public final class ReloadViewClock {
    // Slot updates often arrive half way through a render tick. Keep a separate clock
    // per wearer and hand. Only correct small phase errors gradually; a changed clip
    // or a seek starts a new clock. Staged and quick clips own their own timing.
    private static final class Normal {
        Item item;int total,tick;float elapsed,part;
    }
    private static final java.util.Map<net.minecraft.world.entity.LivingEntity,Normal[]> normal=new java.util.WeakHashMap<>();
    // SBW clears the action before the last pair of render samples.
    public static float visibleTicks(int total){return total>=8?total-2f:Math.max(1,total);}
    public static float progress(net.minecraft.world.entity.LivingEntity p,GunData d,float partial){
        float raw=Mth.clamp(Mth.lerp(partial,d.reload.previousProgress(),d.reload.currentProgress()),0,1);
        int total=d.reload.totalTicks.get();
        if(p!=null&&!d.reloading()){
            var pair=normal.get(p);if(pair!=null)pair[d.stack==p.getOffhandItem()?1:0].item=null;
        }
        if(p==null||!d.reloading()||total<8||d.reload.stage()!=0||(MagazineReload.quick(d.stack)&&ShieldReloadPose.hand(p)==null))return raw;
        var clock=normal.computeIfAbsent(p,k->new Normal[]{new Normal(),new Normal()})[d.stack==p.getOffhandItem()?1:0];
        float dt=(p.tickCount-clock.tick)+(partial-clock.part);
        float observed=total-d.reload.time();
        if(clock.item!=d.stack.getItem()||clock.total!=total||dt>5||dt< -1.01f
                ||observed<=1&&clock.elapsed>Math.max(6,total*.6f)||observed-clock.elapsed-dt>5){
            clock.elapsed=Math.max(0,observed-1);
        }else if(dt>0){
            float error=observed-.5f-clock.elapsed-dt;
            clock.elapsed+=dt*(1+Mth.clamp(error*.08f,-.10f,.10f));
        }else return Mth.clamp(clock.elapsed/visibleTicks(total),0,1);
        clock.item=d.stack.getItem();clock.total=total;clock.tick=p.tickCount;clock.part=partial;
        return Mth.clamp(clock.elapsed/visibleTicks(total),0,1);
    }
    private static final class Track {Player owner;Item item;int slot,total,tick;long stamp,shot;float start;}
    private static final Track[] tracks={new Track(),new Track()};
    public static float phase(Player p,InteractionHand h,float partial,boolean finish){
        var s=p.getItemInHand(h);var track=tracks[h.ordinal()];
        if(!(s.getItem() instanceof com.atsuishio.superbwarfare.item.gun.GunItem)){track.owner=null;return -1;}
        var data=GunData.from(s);boolean running=MagazineReload.quick(s)&&data.reloading()&&data.reload.stage()==0&&data.reload.time()>0;
        boolean same=track.owner==p&&track.item==s.getItem()&&track.slot==p.getInventory().selected;
        if(running){
            long stamp=MagazineReload.stamp(s);int total=data.reload.totalTicks.get();
            if(total<1)return -1;
            if(!same||track.stamp!=stamp||track.total!=total){
                track.owner=p;track.item=s.getItem();track.slot=p.getInventory().selected;track.tick=p.tickCount;
                track.total=total;track.start=Math.max(0,total-data.reload.time())-Mth.clamp(partial,0,1);
                track.stamp=stamp;track.shot=WorkshopShot.time(s);
            }
        }else if(!finish)return -1;
        else if(!same||data.reloading()||track.shot!=WorkshopShot.time(s)){track.owner=null;return -1;}
        float age=track.start+(p.tickCount-track.tick)+Mth.clamp(partial,0,1);
        if(!running && (age>=track.total||age<track.total-6)){track.owner=null;return -1;}
        return Mth.clamp(age/track.total,0,1);
    }
    static float single(GunData data,float partial){
        var p=net.minecraft.client.Minecraft.getInstance().player;
        if(p!=null){float phase=phase(p,InteractionHand.MAIN_HAND,partial,false);if(phase>=0)return phase;}
        return progress(p,data,partial);
    }
}
