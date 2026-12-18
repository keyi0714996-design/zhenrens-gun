package dev.junran.projectiles;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A collision surface and the model's origin need not be the same point. */
public final class EmbeddedShaft {
    private EmbeddedShaft(){}
    static boolean supported(net.minecraft.server.level.ServerLevel world,BlockPos block,Vec3 tip){
        if(block==null||!world.hasChunkAt(block))return true;
        var shape=world.getBlockState(block).getCollisionShape(world,block);
        for(var box:shape.toAabbs())if(box.move(block).inflate(.065).contains(tip))return true;
        return false;
    }
    public static Vec3 origin(Vec3 surface,Vec3 forward,double nose,double depth){
        return surface.add(forward.scale(depth-nose));
    }
    public static Vec3 livingSurface(Vec3 start,Vec3 contact,Vec3 forward,AABB body){
        if(body.contains(contact))return contact;
        // The forgiving damage envelope extends beyond the visible body. Use the real body for contact.
        return body.clip(start,contact.add(forward.scale(.4))).orElseGet(()->new Vec3(
                inner(contact.x,body.minX,body.maxX),inner(contact.y,body.minY,body.maxY),inner(contact.z,body.minZ,body.maxZ)));
    }
    private static double inner(double n,double min,double max){
        double pad=Math.min(.014,(max-min)*.25);
        return net.minecraft.util.Mth.clamp(n,min+pad,max-pad);
    }
    public static double livingDepth(Vec3 surface, Vec3 forward, AABB body, double requested) {
        Vec3 inside=surface.add(forward.scale(requested));
        if(body.contains(inside))return requested;
        double low=0,high=requested;
        for(int i=0;i<10;i++){double m=(low+high)*.5;if(body.contains(surface.add(forward.scale(m))))low=m;else high=m;}
        return Math.max(.001,low*.85);
    }
    static Vec3 blockOrigin(Vec3 contact,Vec3 forward,double nose,double depth,Direction face,BlockPos pos,VoxelShape shape){
        var normal=Vec3.atLowerCornerOf(face.getNormal());
        // Start just inside the struck face, then limit axial penetration to its actual collision solid.
        var near=contact.subtract(normal.scale(.002));
        for(var local:shape.toAabbs()){
            var box=local.move(pos);
            if(!box.inflate(.002).contains(near))continue;
            var inset=near.subtract(normal.scale(Math.min(.032,depth*.16)));
            if(!box.contains(inset))inset=near;
            return origin(inset,forward,nose,livingDepth(inset,forward,box,depth));
        }
        return origin(near,forward,nose,0);
    }
    static InteractionResult pull(Entity shaft,Entity target,ItemStack round,Player p,InteractionHand hand,boolean allowed){
        if(!allowed||!shaft.isAlive()||p.isSpectator()||hand!=InteractionHand.MAIN_HAND||!p.getMainHandItem().isEmpty())return InteractionResult.PASS;
        if(!p.level().isClientSide){
            if(round.isEmpty())return InteractionResult.PASS;
            shaft.discard();
            p.setItemInHand(hand,round.copy());
            p.playSound(SoundEvents.ARROW_HIT_PLAYER,.45f,.85f);
            if(target instanceof LivingEntity mob&&mob.isAlive()&&mob!=p&&WorkshopSpear.mayDamage(p,mob))
                mob.hurt(p.damageSources().playerAttack(p),2);
        }
        return InteractionResult.sidedSuccess(p.level().isClientSide);
    }
}
