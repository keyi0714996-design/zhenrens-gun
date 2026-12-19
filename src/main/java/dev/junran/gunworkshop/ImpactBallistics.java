package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.api.event.ProjectileHitEvent;
import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import dev.junran.gunworkshop.bridge.ImportedBullet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.tags.*;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static dev.junran.gunworkshop.ImpactGrid.Material;

/** All changes, including a continuing projectile, run only after the world protection checks. */
final class ImpactBallistics {
    private static final String BOUNCES="ZhenrenDeflections";
    private static final Map<Material,TagKey<Block>> OVERRIDES=new EnumMap<>(Material.class);
    static {
        for(var m:Material.values())OVERRIDES.put(m,tag(m.name().toLowerCase(Locale.ROOT)));
    }
    static final TagKey<Block> EXCLUDED=tag("excluded");
    private static TagKey<Block> tag(String name){return TagKey.create(Registries.BLOCK,ResourceLocation.parse("junran_gun_workshop:impact/"+name));}
    static Material material(BlockState s){
        for(var e:OVERRIDES.entrySet())if(s.is(e.getValue()))return e.getKey();
        if(s.is(Blocks.IRON_DOOR))return Material.METAL;
        if(s.is(BlockTags.WOODEN_DOORS))return Material.TIMBER;
        var sound=s.getSoundType();
        if(sound==SoundType.METAL||sound==SoundType.COPPER||sound==SoundType.NETHERITE_BLOCK||sound==SoundType.ANVIL)return Material.METAL;
        if(sound==SoundType.GLASS||sound==SoundType.CALCITE||s.is(Blocks.ICE))return Material.BRITTLE;
        if(s.is(BlockTags.LOGS)||s.is(BlockTags.PLANKS)||sound==SoundType.WOOD||sound==SoundType.BAMBOO_WOOD
                ||sound==SoundType.CHERRY_WOOD||sound==SoundType.NETHER_WOOD||sound==SoundType.STEM
                ||s.is(Blocks.BAMBOO_BLOCK)||s.is(Blocks.STRIPPED_BAMBOO_BLOCK))return Material.TIMBER;
        if(s.is(BlockTags.DIRT)||s.is(BlockTags.SAND)||s.is(BlockTags.MINEABLE_WITH_SHOVEL))return Material.EARTH;
        if(s.is(BlockTags.MINEABLE_WITH_PICKAXE)||sound==SoundType.STONE)return Material.MASONRY;
        return Material.GENERIC;
    }
    // Break vanilla glazing, not every block that shares its sound (ice, calcite, reinforced glass).
    static boolean glass(BlockState s){
        if(s.is(Blocks.GLASS)||s.is(Blocks.GLASS_PANE)||s.is(Blocks.TINTED_GLASS))return true;
        var block=s.getBlock();
        return (block instanceof StainedGlassBlock||block instanceof StainedGlassPaneBlock)
                && BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("minecraft");
    }
    static boolean eligible(ServerLevel level,BlockPos pos,BlockState state){
        if(state.is(EXCLUDED))return false;
        if(glass(state))return true;
        if(state.getBlock() instanceof DoorBlock)return ImpactBounds.of(state)!=null;
        return state.isCollisionShapeFullBlock(level,pos)&&Block.isShapeFullBlock(state.getShape(level,pos));
    }
    static boolean kinetic(Projectile p){
        return p instanceof ProjectileEntity b && !b.hasHoming() && b.getProjectileSplitCount()<=0 && b.getExplosionDamage()<=0 && b.getExplosionRadius()<=0 && b.getFireLevel()==0
            && (b instanceof ImportedBullet imported?imported.workshopKinetic():BlockHoles.standard(b));
    }
    // A trace advances to the segment start; a contact advances only to the actual hit.
    // Never charge the pre-impact remainder of SBW's original ray, nor the entry-to-exit span twice.
    private static final String PATH="ZhenrenImpactPath";
    static net.minecraft.nbt.CompoundTag advance(Projectile p,Vec3 at){
        var data=p.getPersistentData();var path=data.getCompound(PATH);
        if(path.isEmpty()){
            path.putDouble("Damage",p instanceof ProjectileEntity b?b.getDamage():12);
            path.putDouble("Speed",p.getDeltaMovement().length());
            path.putDouble("Reserve",1);data.put(PATH,path);
        }else{
            double dx=at.x-path.getDouble("X"),dy=at.y-path.getDouble("Y"),dz=at.z-path.getDouble("Z");
            path.putDouble("Distance",path.getDouble("Distance")+Math.sqrt(dx*dx+dy*dy+dz*dz));
        }
        path.putDouble("X",at.x);path.putDouble("Y",at.y);path.putDouble("Z",at.z);
        return path;
    }
    static void apply(ServerLevel level,BlockPos pos,BlockState state,Vec3 hit,Projectile p,String gun,String ammo,double scale,ProjectileHitEvent.HitBlock event,net.minecraft.server.level.ServerPlayer owner){
        var motion=p.getDeltaMovement();var dir=motion.normalize();
        if(!Double.isFinite(dir.lengthSqr())||dir.lengthSqr()<.5||p.isRemoved()||level.getBlockState(pos)!=state)return;
        boolean shatter=glass(state);
        var m=shatter?Material.BRITTLE:material(state);var rules=HoleRules.world(level).values;
        boolean canContinue=event!=null&&kinetic(p)&&p instanceof BlockHoles.Continuation;
        int count=p.getPersistentData().getInt(BOUNCES);
        var path=advance(p,hit);
        var profile=HoleRules.profile(rules,gun,ammo,scale,path.getDouble("Damage"),path.getDouble("Speed"));
        double distance=path.getDouble("Distance")+path.getDouble("Cover");
        double reserve=path.getDouble("Reserve"),power=profile.power(distance,reserve);
        double resistance=ImpactProfile.resistance(state.getDestroySpeed(level,pos));
        double budget=power/resistance;
        double limit=power>0&&!shatter&&canContinue&&count<2&&motion.length()>=.8&&HoleRules.enabled(rules,HoleRules.BOUNCE)
                ?ImpactProfile.graze(m,power,resistance):0;
        ImpactGrid.Flight bounce=null;
        if(limit>0){
            var n=event.getFace();
            bounce=ImpactGrid.reflect(m,motion.x,motion.y,motion.z,n.getStepX(),n.getStepY(),n.getStepZ(),count,limit);
        }
        boolean carved=false;
        double remaining;
        if(shatter){
            // Vanilla removes exactly the struck block and sends its own break sound and debris.
            // A pane pays for a single skin; a hollow glass block for two. Never leave a scar.
            if(!level.destroyBlock(pos,false,owner))return;
            remaining=budget-m.skin*(state.getBlock() instanceof IronBarsBlock?1:2);
        }else{
            var world=ImpactWorld.get(level);var before=world.at(pos,state);
            var old=before==null?new BitSet():before.mask;
            var local=hit.subtract(Vec3.atLowerCornerOf(pos));
            var cut=ImpactGrid.carve(old,m,local.x,local.y,local.z,dir.x,dir.y,dir.z,budget,profile.radius(),bounce!=null,ImpactBounds.of(state));
            carved=!cut.removed().equals(old);
            // A shallow contact can bounce without paying for a hole. Otherwise let SBW leave its decal.
            if(carved&&!world.put(pos,new ImpactWorld.Scar(state,cut.removed(),level.getGameTime(),m)))return;
            remaining=cut.exit()?cut.remaining():0;
        }
        boolean pass=canContinue&&bounce==null&&remaining>.5&&HoleRules.enabled(rules,HoleRules.PASS);
        double fraction=bounce!=null?bounce.retained()*bounce.retained():pass?remaining/budget:0;
        double cost=profile.rangeCost(1-fraction);
        if(p instanceof ProjectileEntity shot)FlightRecorder.impact(shot,10*power,profile.destruction(),resistance,limit,
                Math.max(0,profile.range()-distance),pass||bounce!=null?Math.max(0,profile.range()-distance-cost):0);
        if(pass||bounce!=null){
            path.putDouble("Cover",path.getDouble("Cover")+cost);
            path.putDouble("Reserve",reserve*fraction);
        }
        var fx=hit.subtract(dir.scale(.04));
        if(carved)level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,state),fx.x,fx.y,fx.z,4,.035,.035,.035,.09);
        if(!canContinue)return;
        var bullet=(ProjectileEntity)p;
        if(bounce!=null){
            p.getPersistentData().putInt(BOUNCES,count+1);
            var start=hit.add(Vec3.atLowerCornerOf(event.getFace().getNormal()).scale(.002));
            redirect(event,bullet,start,new Vec3(bounce.x(),bounce.y(),bounce.z()),bounce.retained());
            FlightRecorder.redirect(bullet,BallisticTrace.Kind.BOUNCE);
            level.playSound(null,hit.x,hit.y,hit.z,m==Material.METAL?SoundEvents.ANVIL_LAND:SoundEvents.TRIDENT_HIT_GROUND,SoundSource.BLOCKS,.30f,1.85f);
            level.sendParticles(m==Material.METAL?ParticleTypes.ELECTRIC_SPARK:ParticleTypes.CRIT,start.x,start.y,start.z,6,.04,.04,.04,.15);
        }else if(pass){
            // Restart at the entry, not beyond the exit: the next cast also checks any backing block and target.
            double retained=Math.min(.88,Math.sqrt(fraction));
            redirect(event,bullet,hit.add(dir.scale(.0001)),motion.scale(retained),retained);
            FlightRecorder.redirect(bullet,BallisticTrace.Kind.PASS);
        }
    }
    private static void redirect(ProjectileHitEvent.HitBlock event,ProjectileEntity b,Vec3 start,Vec3 motion,double k){
        event.setCanceled(true);
        b.setPos(start);b.setDeltaMovement(motion);b.setVelocity((float)motion.length());b.setDamage((float)(b.getDamage()*k*k));
        ((BlockHoles.Continuation)b).workshop$redirect();
    }
}
