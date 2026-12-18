package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.gun.GunActionLock;
import com.atsuishio.superbwarfare.event.ClientEventHandler;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import dev.junran.gunworkshop.GunHandling;
import dev.junran.gunworkshop.ObservedPose.Phase;
import dev.junran.gunworkshop.WorkshopProne;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

final class PoseReporter {
    private PoseReporter(){}
    private static LocalPlayer owner;
    private static Phase sent;
    private static int when;
    static void tick(Minecraft mc){
        var p=mc.player;
        if(owner!=p){owner=p;sent=null;}
        if(p==null||mc.isPaused())return;
        var stack=GunHandling.heldStack(p);
        boolean active=stack.getItem() instanceof GunItem&&p.isAlive()&&!p.isPassenger()&&!p.isSpectator()&&!p.isSleeping();
        int brace=active&&WorkshopProne.lowered(p)?Mth.clamp((int)Math.round(ClientEventHandler.bipodViewTime*100),0,100):0;
        int duration=0,elapsed=0,peak=0;
        if(active&&stack==p.getMainHandItem()&&ClientEventHandler.isGunMeleeActive(stack)){
            var a=GunActionLock.of(stack);
            if(a.getMeleeDuration()>=2&&a.getMeleeTicks()>0){
                duration=a.getMeleeDuration();
                elapsed=Math.max(0,duration-a.getMeleeTicks());
                var hits=a.getMeleeHitTicks();
                if(hits.length>0)peak=Mth.clamp(duration-hits[0],1,duration-1);
            }
        }
        if(sent==null&&duration==0&&brace==0)return;
        var next=new Phase(BuiltInRegistries.ITEM.getKey(stack.getItem()),p.getInventory().selected,duration,elapsed,peak,brace);
        // Observers run the native clock between edges. Only refresh a held pose twice per second.
        int age=p.tickCount-when;
        if(sent!=null&&next.active()&&age>=0&&age<10&&next.equals(sent.advance(age)))return;
        PacketDistributor.sendToServer(next);
        sent=next.active()?next:null;
        when=p.tickCount;
    }
}
