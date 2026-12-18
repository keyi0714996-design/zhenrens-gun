package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.api.event.ShootEvent;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.item.gun.special.RepairToolItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** A confirmed discharge transfers a bounded impulse to the shooter or the weapon's platform. */
public final class WeaponReaction {
    private static final TagKey<Item> NO_IMPULSE=TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("junran_gun_workshop","no_recoil_impulse"));
    private WeaponReaction(){}
    static void register(){net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(WeaponReaction::sbw);}

    public static void sbw(ShootEvent.Post event){
        var shot=event.getParameters();
        if(shot.data.item instanceof RepairToolItem||shot.shooter==null)return;
        if(shot.shooter instanceof net.minecraft.server.level.ServerPlayer player){
            // Z and queued hip shots have no native client-predicted report. Normal
            // revolvers likewise suppress it until the current chamber is confirmed.
            // SBW has already played the separate near/far reports to everyone else.
            if(CowboyDraw.dispatchedShot(player,shot.data) || !player.isPassenger() &&
                    shot.data.stack==player.getMainHandItem() && shot.data.stack.is(RoundLoading.REVOLVERS)){
                for(var sound:shot.data.item.resolveFire1PSounds(shot.data,shot.data.stack))
                    com.atsuishio.superbwarfare.tools.SoundTool.playLocalSound(player,sound.getSound(),sound.getVolume(),sound.getPitch());
            }
            PairFlash.notify(player,shot.data.stack);
            CowboyDraw.fired(player,shot.data.stack);
        }
        WorkshopShot.record(shot.data.stack,shot.level.getGameTime());
        if(!WorkshopRecoilOption.enabled(shot.level))return;
        if(shot.data.item.builtInRegistryHolder().is(NO_IMPULSE))return;
        if(shot.shooter instanceof Player shooter && shot.data.stack == shooter.getMainHandItem()
                && dev.junran.projectiles.WorkshopRecoil.disabled(shooter.getMainHandItem()))return;
        double damage=Math.max(0,shot.data.get(GunProp.DAMAGE));
        double explosive=Math.max(0,shot.data.get(GunProp.EXPLOSION_DAMAGE));
        if(damage+explosive<=0)return;
        double recoil=Math.abs(shot.data.get(GunProp.RECOIL_FORCE));
        // Supply ownership is independent of the gun mount (e.g. a connected ammunition truck).
        var mount=shot.shooter instanceof VehicleEntity vehicle?vehicle:null;
        if(mount==null&&shot.shooter.getVehicle() instanceof VehicleEntity vehicle
            &&vehicle.getGunDataMap().containsValue(shot.data))mount=vehicle;
        if(mount!=null){
            double impulse=Math.clamp(.035+.034*Math.sqrt(damage+explosive)+.065*recoil,.05,.78);
            platform(mount,shot.shootDirection,impulse,shot.shootPosition);
        }else if(shot.shooter instanceof Player player){
            double impulse=Math.clamp(.024+.018*Math.sqrt(damage+explosive)+.035*recoil,.04,.36);
            handheld(player,shot.shootDirection,impulse);
        }
    }

    public static void handheld(Player player,Vec3 direction,double impulse){
        if(player.level().isClientSide||player.isSpectator()||!player.isAlive())return;
        if(player.getVehicle() instanceof VehicleEntity platform){
            platform(platform,direction,impulse*.47,player.getEyePosition());
            return;
        }
        double bracing=player.isShiftKeyDown()&&player.onGround()?.45:1;
        var reverse=direction.normalize().scale(-impulse*bracing);
        apply(player,new Vec3(reverse.x,Math.clamp(reverse.y,-.09,.12),reverse.z),.6);
    }

    private static void platform(VehicleEntity vehicle,Vec3 direction,double impulse,Vec3 muzzle){
        if(vehicle.level().isClientSide||vehicle.isWreck()||vehicle.isRemoved())return;
        if(!Double.isFinite(impulse)||impulse<=0||!Double.isFinite(direction.lengthSqr())||direction.lengthSqr()<1e-12||!Double.isFinite(muzzle.lengthSqr()))return;
        if(GunWorkshop.engineApiAvailable()&&PhysicalPlatform.apply(vehicle,direction,impulse,muzzle))return;
        double mass=vehicle.getMass();
        double resistance=mass/3;
        double strength=impulse/Math.clamp(resistance,.65,12);
        var reverse=direction.normalize().scale(-strength);
        apply(vehicle,new Vec3(reverse.x,Math.clamp(reverse.y,-.12,.12),reverse.z),.95);
        var arm=muzzle.subtract(vehicle.position().add(0,.45,0));
        double torque=arm.x*reverse.z-arm.z*reverse.x;
        vehicle.setYRot(vehicle.getYRot()+(float)Math.clamp(torque*4,-4,4));
    }

    private static void apply(Entity entity,Vec3 delta,double limit){
        if(!Double.isFinite(delta.lengthSqr())||delta.lengthSqr()<1e-9)return;
        var velocity=entity.getDeltaMovement();
        // Cap the added push against existing movement, without braking a fast vehicle.
        var horizontal=new Vec3(delta.x,0,delta.z);
        if(horizontal.lengthSqr()>1e-9){
            var axis=horizontal.normalize();
            double along=velocity.dot(axis);
            horizontal=axis.scale(Math.min(horizontal.length(),Math.max(0,limit-along)));
        }
        entity.setDeltaMovement(velocity.add(horizontal.x,delta.y,horizontal.z));
        entity.hasImpulse=true;
        entity.hurtMarked=true;
    }
}
