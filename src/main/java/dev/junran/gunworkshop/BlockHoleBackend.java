package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import dev.perforation.Grid;
import dev.perforation.ModHoles;
import dev.perforation.Scars;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.lang.reflect.*;
import java.util.*;

/** Versioned adapter: the external jar owns all voxel geometry, networking, rendering and recovery. */
final class BlockHoleBackend {
    private static Constructor<?> create;
    private static Field entries,holes,impulse,shotTime;
    private static Method shape,track,changed,detach,active;
    static void prepare() throws ReflectiveOperationException{
        var scar=type("BlockScar");var recovery=type("Recovery");
        create=access(scar.getDeclaredConstructor());entries=access(Scars.class.getDeclaredField("entries"));
        holes=access(scar.getDeclaredField("holes"));impulse=access(scar.getDeclaredField("shotImpulse"));shotTime=access(scar.getDeclaredField("shotTick"));
        shape=access(scar.getDeclaredMethod("remainingShape",VoxelShape.class));
        track=access(recovery.getDeclaredMethod("track",LevelChunk.class,scar));
        active=access(recovery.getDeclaredMethod("hasDamage",ServerLevel.class));
        changed=access(type("ScarUpdates").getDeclaredMethod("changed",ServerLevel.class,long.class));
        detach=access(type("Fracture").getDeclaredMethod("detach",ServerLevel.class,BlockPos.class,BitSet.class,BitSet.class,scar));
    }
    private static Class<?> type(String name)throws ClassNotFoundException{return Class.forName("dev.perforation."+name,false,BlockHoleBackend.class.getClassLoader());}
    private static <T extends AccessibleObject> T access(T obj)throws IllegalAccessException{
        if(!obj.trySetAccessible())throw new IllegalAccessException(obj.toString());return obj;
    }
    @SuppressWarnings("unchecked")
    private static Map<Long,Object> entries(LevelChunk chunk)throws IllegalAccessException{return (Map<Long,Object>)entries.get(chunk.getData(ModHoles.SCARS));}
    private static IllegalStateException failure(ReflectiveOperationException e){return new IllegalStateException("BLOCK-HOLES 1.1.0-beta.7 adapter failure",e instanceof InvocationTargetException ? e.getCause():e);}
    static boolean active(ServerLevel world){
        try{return (boolean)active.invoke(null,world);}catch(ReflectiveOperationException e){throw failure(e);}
    }
    static VoxelShape remaining(ServerLevel world,BlockPos pos,VoxelShape original){
        if(original.isEmpty())return original;
        var chunk=world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        if(chunk==null || !chunk.hasData(ModHoles.SCARS))return original;
        try{var scar=entries(chunk).get(pos.asLong());return scar==null?original:(VoxelShape)shape.invoke(scar,original);}
        catch(ReflectiveOperationException e){throw failure(e);}
    }
    static void impact(ServerLevel world,BlockPos pos,BlockState state,Vec3 hit,net.minecraft.world.entity.projectile.Projectile projectile,double scale){
        var dir=projectile.getDeltaMovement().normalize();
        var original=state.getCollisionShape(world,pos);
        if(!Double.isFinite(dir.lengthSqr()) || dir.lengthSqr()<.5 || original.isEmpty())return;
        var start=hit.subtract(Vec3.atLowerCornerOf(pos)).add(dir.scale(.00001));
        var chunk=world.getChunkAt(pos);long key=pos.asLong();
        try{
            var scars=entries(chunk);var scar=scars.get(key);if(scar==null)scar=create.newInstance();
            var mask=(BitSet)holes.get(scar);var previous=(BitSet)mask.clone();var solid=Grid.solid(original);
            // Units are fractions of a Minecraft block; repeated hits work further into this same cut.
            double depth=Math.clamp(.85*scale/(1+state.getDestroySpeed(world,pos)),.04,1.25);
            Grid.carve(solid,mask,start,dir,1.75,1.45*Math.sqrt(scale),projectile.getId(),depth,true);
            if(previous.equals(mask))return;
            scars.put(key,scar);impulse.set(scar,dir.scale(.24));shotTime.setLong(scar,world.getGameTime());
            detach.invoke(null,world,pos,solid,previous,scar);
            track.invoke(null,chunk,scar);chunk.setUnsaved(true);changed.invoke(null,world,key);
        }catch(ReflectiveOperationException e){throw failure(e);}
    }
}
