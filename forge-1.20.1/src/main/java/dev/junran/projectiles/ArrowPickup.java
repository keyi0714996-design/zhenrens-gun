package dev.junran.projectiles;

import io.netty.buffer.ByteBuf;
import dev.junran.forge.ByteBufCodecs;
import dev.junran.forge.StreamCodec;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.IEventBus;
import dev.junran.forge.RegisterPayloadHandlersEvent;

/** Test the actual visible shaft. The server repeats the trace and owns the item transfer. */
public final class ArrowPickup {
    private static final double RADIUS=.18;
    static final double TAIL=17.0/16;
    private ArrowPickup(){}

    public static WorkshopArrow selected(Player player){
        if(player==null||!player.isAlive()||player.isSpectator()||!player.getMainHandItem().isEmpty())return null;
        Vec3 eye=player.getEyePosition(),view=player.getLookAngle();
        Vec3 end=eye.add(view.scale(player.getEntityReach()));
        var solid=player.level().clip(new ClipContext(eye,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player));
        if(solid.getType()!=HitResult.Type.MISS)end=eye.add(view.scale(Math.max(0,eye.distanceTo(solid.getLocation())-.015)));
        var corridor=new AABB(eye,end).inflate(Math.max(TAIL,WorkshopArrow.NOSE)+RADIUS+.10);
        WorkshopArrow hit=null;double best=Double.POSITIVE_INFINITY;
        for(var arrow:player.level().getEntitiesOfClass(WorkshopArrow.class,corridor,a->a.canPull(player))){
            Vec3 axis=arrow.axis(),start=arrow.position().subtract(axis.scale(TAIL)),tip=arrow.position().add(axis.scale(WorkshopArrow.NOSE));
            double distance=contact(eye,end,start,tip,RADIUS);
            if(distance<best){best=distance;hit=arrow;}
        }
        return hit;
    }

    // Distance along the sight ray at the closest point of two finite segments.
    static double contact(Vec3 eye,Vec3 end,Vec3 tail,Vec3 tip,double radius){
        var u=end.subtract(eye);var v=tip.subtract(tail);var w=eye.subtract(tail);
        double uu=u.lengthSqr(),vv=v.lengthSqr();
        if(uu<1e-8 || vv<1e-8)return Double.POSITIVE_INFINITY;
        double uv=u.dot(v),uw=u.dot(w),vw=v.dot(w),det=uu*vv-uv*uv;
        double s=det<1e-8?0:net.minecraft.util.Mth.clamp((uv*vw-uw*vv)/det,0,1);
        double t=net.minecraft.util.Mth.clamp((uv*s+vw)/vv,0,1);
        s=net.minecraft.util.Mth.clamp((uv*t-uw)/uu,0,1);
        // A second projection keeps the candidate on both finite segments after clamping.
        t=net.minecraft.util.Mth.clamp((uv*s+vw)/vv,0,1);
        if(eye.add(u.scale(s)).distanceToSqr(tail.add(v.scale(t)))>radius*radius)return Double.POSITIVE_INFINITY;
        return s*Math.sqrt(uu);
    }

    public record Pull(int id) implements CustomPacketPayload {
        private static final Type<Pull> ID=new Type<>(Pull.class,WorkshopProjectiles.id("pull_arrow"));
        private static final StreamCodec<Pull> CODEC=ByteBufCodecs.VAR_INT.map(Pull::new,Pull::id);
        @Override public Type<Pull> type(){return ID;}
    }
    static void register(IEventBus bus){
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->e.registrar("1").playToServer(Pull.ID,Pull.CODEC,(m,c)->{
            if(!(c.player() instanceof ServerPlayer player))return;
            var arrow=selected(player);
            if(arrow!=null&&arrow.getId()==m.id())arrow.interact(player,InteractionHand.MAIN_HAND);
        }));
    }
}
