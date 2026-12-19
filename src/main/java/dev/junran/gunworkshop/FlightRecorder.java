package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.api.event.ProjectileHitEvent;
import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.bus.api.EventPriority;
import java.util.*;

/** Server thread only. One private, ephemeral session per opted-in shooter. */
final class FlightRecorder {
    private static final int MAX_ACTIVE=32, MAX_TICKS=200;
    private static final Map<UUID,FlightRecorder> sessions=new HashMap<>();
    private final ServerPlayer owner;
    private final ServerLevel level;
    private final Map<ProjectileEntity,Active> active=new LinkedHashMap<>();
    private record Active(long start,FlightLog log){}

    private FlightRecorder(ServerPlayer player){owner=player;level=player.serverLevel();}
    private static void refresh(ServerPlayer p){BlockHoles.sync(p);HoleRules.sync(p);}
    static void register(){
        var bus=NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST,FlightRecorder::entity);
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{if(e.getEntity() instanceof ServerPlayer p)set(p,false);});
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e)->{if(e.getEntity() instanceof ServerPlayer p)refresh(p);});
        bus.addListener((PlayerEvent.PlayerRespawnEvent e)->{if(e.getEntity() instanceof ServerPlayer p){set(p,false);refresh(p);}});
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e)->{if(e.getEntity() instanceof ServerPlayer p){set(p,false);refresh(p);}});
        bus.addListener((ServerStoppedEvent e)->sessions.clear());
    }
    static boolean enabled(ServerPlayer p){
        var s=sessions.get(p.getUUID());
        return s!=null&&s.owner==p&&s.level==p.level();
    }
    static void set(ServerPlayer p,boolean on){
        if(!on||!BlockHoles.editable(p))sessions.remove(p.getUUID());
        else if(!enabled(p))sessions.put(p.getUUID(),new FlightRecorder(p));
    }
    private static FlightRecorder session(ProjectileEntity p){
        if(sessions.isEmpty()||!(p.level() instanceof ServerLevel level))return null;
        var mark=p.getPersistentData().getCompound(HoleRules.MARK);
        UUID id=mark.hasUUID("Player")?mark.getUUID("Player"):p.getOwner() instanceof ServerPlayer player?player.getUUID():null;
        var s=sessions.get(id);
        return s!=null&&s.level==level?s:null;
    }
    static void sample(ProjectileEntity p,Vec3 from){
        var s=session(p);if(s==null)return;
        var a=s.active.get(p);
        if(a==null){
            // Never begin halfway through a shot when a slot is released or recording is enabled.
            if(p.tickCount>1||s.active.size()>=MAX_ACTIVE||!BallisticTrace.validPoint(from))return;
            var mark=p.getPersistentData().getCompound(HoleRules.MARK);
            var gun=mark.getString("Gun");
            if(gun.isEmpty())gun=Objects.toString(p.getGunItemId(),"");
            a=new Active(s.level.getGameTime(),new FlightLog(gun,mark.getString("Ammo")));
            s.active.put(p,a);
        }
        a.log.sample(from,p.tickCount);
    }
    private static FlightLog log(ProjectileEntity p){
        var s=session(p);var a=s==null?null:s.active.get(p);
        return a==null?null:a.log;
    }
    static void block(ProjectileHitEvent.HitBlock e){
        if(!(e.getProjectile() instanceof ProjectileEntity p))return;
        var log=log(p);if(log==null)return;
        log.hit(e.getHitVec(),p.tickCount,BuiltInRegistries.BLOCK.getKey(e.getState().getBlock()).toString(),
                ImpactBallistics.material(e.getState()),Vec3.atLowerCornerOf(e.getFace().getNormal()),p.getDeltaMovement(),p.getDamage());
    }
    private static void entity(ProjectileHitEvent.HitEntity e){
        if(!(e.getProjectile() instanceof ProjectileEntity p)||!(p.level() instanceof ServerLevel))return;
        var log=log(p);if(log==null)return;
        log.hit(e.getHitVec(),p.tickCount,BuiltInRegistries.ENTITY_TYPE.getKey(e.getTarget().getType()).toString(),
                null,null,p.getDeltaMovement(),p.getDamage());
    }
    static void impact(ProjectileEntity p,double power,double radiusPercent,double resistance,double limit,double before,double after){
        var log=log(p);
        if(log!=null)log.impact(new BallisticTrace.Impact((float)power,(float)radiusPercent,(float)resistance,
                (float)Math.toDegrees(Math.asin(limit)),(float)before,(float)after));
    }
    static void redirect(ProjectileEntity p,BallisticTrace.Kind kind){
        var log=log(p);
        if(log!=null)log.redirect(kind,(float)p.getDeltaMovement().length(),p.getDamage());
    }
    static void tick(ServerLevel level){
        if(sessions.isEmpty())return;
        var iter=sessions.values().iterator();
        while(iter.hasNext()){
            var s=iter.next();if(s.level!=level)continue;
            if(s.owner.isRemoved()||s.owner.level()!=level||level.getServer().getPlayerList().getPlayer(s.owner.getUUID())!=s.owner){
                iter.remove();continue;
            }
            if(!BlockHoles.editable(s.owner)){iter.remove();BlockHoles.sync(s.owner);continue;}
            var flights=s.active.entrySet().iterator();
            while(flights.hasNext()){
                var entry=flights.next();var p=entry.getKey();var a=entry.getValue();
                boolean interrupted=p.level()!=level||level.getGameTime()-a.start>=MAX_TICKS||a.log.full();
                if(!p.isRemoved()&&!interrupted)continue;
                flights.remove();
                var result=a.log.finish(level.dimension().location(),p.position(),p.tickCount,interrupted);
                if(result!=null)PacketDistributor.sendToPlayer(s.owner,result);
            }
        }
    }
}
