package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.api.event.ProjectileHitEvent;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

/** Server-side; use the segment ending at the actual entity hit, never a ray to the player's centre. */
final class MovingShieldImpact {
    private record Contact(UUID target,long tick,Vec3 start,Vec3 end,boolean blocked) {
        boolean matches(ServerPlayer p){return target.equals(p.getUUID()) && tick==p.level().getGameTime();}
        Contact asBlocked(){return new Contact(target,tick,start,end,true);}
    }

    private static final Map<Projectile,Contact> CONTACTS=new WeakHashMap<>();
    private MovingShieldImpact(){}

    static void register(){
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,MovingShieldImpact::vanillaHit);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,MovingShieldImpact::gunHit);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,MovingShieldImpact::damage);
    }
    private static void vanillaHit(ProjectileImpactEvent e){
        if(e.getProjectile() instanceof AbstractArrow arrow && e.getRayTraceResult() instanceof ShieldSweep.ArrowContact plate){
            ShieldSweep.deflect(arrow,plate);e.setCanceled(true);return;
        }
        if(!(e.getRayTraceResult() instanceof EntityHitResult hit) || !(hit.getEntity() instanceof ServerPlayer p))return;
        // ProjectileUtil's vanilla arrow overload throws away its clip point and returns
        // new EntityHitResult(entity), whose "location" is the player's feet.
        if(hit.getLocation().equals(p.position()))return;
        remember(e.getProjectile(),p,hit.getLocation());
    }
    private static void gunHit(ProjectileHitEvent.HitEntity e){
        remember(e.getProjectile(),e.getTarget(),e.getHitVec());
    }
    private static void remember(Projectile shot,Entity target,Vec3 hit){
        if(!(target instanceof ServerPlayer p) || ShieldReloadPose.sample(p,0f)==null)return;
        Vec3 start=shot.position();
        if(start.distanceToSqr(hit)<1.e-12){
            if(shot.tickCount<=1)return;
            start=new Vec3(shot.xo,shot.yo,shot.zo);
            if(start.distanceToSqr(hit)<1.e-12)return;
        }
        CONTACTS.put(shot,new Contact(p.getUUID(),p.level().getGameTime(),start,hit,false));
    }
    private static Contact bodyContact(ServerPlayer p,Vec3 start,Vec3 end){
        var bounds=p.getBoundingBox();
        if(bounds.contains(start) || start.distanceToSqr(end)<1.e-12)return null;
        return bounds.clip(start,end).map(hit->new Contact(p.getUUID(),p.level().getGameTime(),start,hit,false)).orElse(null);
    }
    private static Contact currentFlight(Projectile shot,ServerPlayer p){
        Vec3 here=shot.position();
        // Some projectiles call hurt() after moving; others do so while tracing their current step.
        if(shot.tickCount>1 && p.getBoundingBox().contains(here))
            return bodyContact(p,new Vec3(shot.xo,shot.yo,shot.zo),here);
        return bodyContact(p,here,here.add(shot.getDeltaMovement()));
    }
    private static void damage(LivingHurtEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p) || e.getAmount()<=0 || !BallisticShields.ballistic(e.getSource())
                || !(e.getSource().getDirectEntity() instanceof Projectile shot))return;
        Contact impact=CONTACTS.get(shot);
        if(impact!=null && !impact.matches(p))impact=null;
        // One SBW impact can call hurt() twice, once for normal and once for armour-bypassing damage.
        if(impact!=null && impact.blocked()){
            e.setCanceled(true);
            return;
        }
        var frame=ShieldReloadPose.sample(p,0f);
        if(frame==null)return;
        if(impact==null)impact=currentFlight(shot,p);
        if(impact==null || !ShieldReloadPose.blocks(p,frame,impact.start(),impact.end()))return;
        CONTACTS.put(shot,impact.asBlocked());
        wear(p,e.getAmount());
        e.setCanceled(true);
    }
    static void wear(ServerPlayer p,float amount){
        var slot=BallisticShields.isShield(p.getOffhandItem()) ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND;
        var shield=p.getItemBySlot(slot);
        if(!BallisticShields.isShield(shield))return;
        ShieldPayment.notify(p,amount);
        if(amount>=3)shield.hurtAndBreak(1+(int)amount,p,actor->actor.broadcastBreakEvent(slot));
        p.level().playSound(null,p,SoundEvents.SHIELD_BLOCK,p.getSoundSource(),.8f,1f);
    }
}
