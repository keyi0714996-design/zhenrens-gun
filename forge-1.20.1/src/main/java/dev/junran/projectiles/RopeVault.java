package dev.junran.projectiles;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;

/** First clear the lip; only then move over the supported, unobstructed top. */
final class RopeVault {
    record Landing(Vec3 feet,BlockPos support){}
    private record Attempt(ServerLevel level,Landing landing,long until,double rangeSq){}
    private static final Map<ServerPlayer,Attempt> attempts=new WeakHashMap<>();
    static Landing find(ServerPlayer player,Vec3 facing){
        return find(player,facing,3.65);
    }
    static Landing find(ServerPlayer player,Vec3 facing,double maxRise){
        var start=player.position();
        Vec3 forward=facing.multiply(1,0,1).normalize();
        if(forward.lengthSqr()<.001)return null;
        var world=player.serverLevel();var body=player.getBoundingBox();
        Landing best=null;double bestScore=Double.POSITIVE_INFINITY;
        var near=start.add(forward.scale(.9));
        for(var pos:BlockPos.betweenClosed(BlockPos.containing(near.add(-1.6,-.85,-1.6)),BlockPos.containing(near.add(1.6,maxRise,1.6)))){
            for(var local:world.getBlockState(pos).getCollisionShape(world,pos).toAabbs()){
                AABB surface=local.move(pos);
                double marginX=Math.min(.38,surface.getXsize()*.5),marginZ=Math.min(.38,surface.getZsize()*.5);
                double x=Mth.clamp(start.x+forward.x*1.4,surface.minX+marginX,surface.maxX-marginX);
                double z=Mth.clamp(start.z+forward.z*1.4,surface.minZ+marginZ,surface.maxZ-marginZ);
                Vec3 to=new Vec3(x-start.x,0,z-start.z);
                double rise=surface.maxY-start.y,range=to.length(),along=to.dot(forward);
                if(rise<.12 || rise>maxRise || range>1.85 || along<.08 || along<.62*range)continue;
                double score=range+1.4*(range-along)+.1*rise;
                if(score>=bestScore)continue;
                double lift=rise+.06;
                if(!world.noCollision(player,body.expandTowards(0,lift,0)) ||
                   !world.noCollision(player,body.move(0,lift,0).expandTowards(to)))continue;
                bestScore=score;best=new Landing(new Vec3(x,surface.maxY,z),pos.immutable());
            }
        }
        return best;
    }
    static void launch(ServerPlayer p,Landing landing){
        attempts.put(p,new Attempt(p.serverLevel(),landing,p.level().getGameTime()+28,Math.max(15,p.position().distanceToSqr(landing.feet)+2)));
        double rise=Math.max(0,landing.feet.y-p.getY());
        p.setDeltaMovement(0,Math.max(.48,Math.sqrt(.16*rise+.08)+.12),0);
        p.fallDistance=0;p.hurtMarked=true;
    }
    static void tick(PlayerTickEvent e){if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
        if(!(e.player instanceof ServerPlayer p))return;
        var attempt=attempts.get(p);if(attempt==null)return;
        var dest=attempt.landing.feet;
        if(!p.isAlive() || p.isPassenger() || p.serverLevel()!=attempt.level || p.level().getGameTime()>attempt.until
                || p.position().distanceToSqr(dest)>attempt.rangeSq){attempts.remove(p);return;}
        var delta=dest.subtract(p.position()).multiply(1,0,1);
        double remaining=delta.length();
        if(p.level().getBlockState(attempt.landing.support).getCollisionShape(p.level(),attempt.landing.support).isEmpty()){
            attempts.remove(p);return;
        }
        if(remaining<.13 && p.getY()>=dest.y-.03){
            // The landing may be a single narrow block. Cancel only the assisted forward impulse.
            p.setDeltaMovement(0,p.getDeltaMovement().y,0);p.hurtMarked=true;attempts.remove(p);return;
        }
        double clearance=dest.y+.06-p.getY();
        if (clearance>.045) {
            // Server players move from client input. Keep assisting the climb if a local jump
            // or the last grapple correction consumed the initial launch before clearing the lip.
            double up=net.minecraft.util.Mth.clamp(clearance*.55,.14,.50);
            if (!p.level().noCollision(p,p.getBoundingBox().expandTowards(0,Math.min(up,clearance),0))) {
                attempts.remove(p);
                return;
            }
            p.setDeltaMovement(0,Math.max(up,p.getDeltaMovement().y),0);
            p.hurtMarked=true;
            p.fallDistance=0;
            return;
        }
        var step=delta.normalize().scale(Math.min(.32,remaining));
        if(!p.level().noCollision(p,p.getBoundingBox().expandTowards(step))){attempts.remove(p);return;}
        // Give the feet time to cross the edge; normal gravity takes over once supported.
        p.setDeltaMovement(step.x,Math.max(.01,p.getDeltaMovement().y*.60),step.z);
        p.hurtMarked=true;p.fallDistance=0;
    }
    private RopeVault(){}
}
