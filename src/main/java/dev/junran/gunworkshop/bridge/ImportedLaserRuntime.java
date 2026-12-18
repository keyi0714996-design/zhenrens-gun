package dev.junran.gunworkshop.bridge;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunDataKt;
import com.atsuishio.superbwarfare.data.gun.value.ReloadState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.component.CustomData;

/** Native gun heat and reload animations; the coolant cartridge is paid at the authored feed step. */
public final class ImportedLaserRuntime {
    private static final String LAST = "WorkshopLaserLastShot";
    private ImportedLaserRuntime() {}

    private static ImportedLaserSpec.Heat heat(GunData gun) {
        var laser=PackBridge.laser(gun.stack);
        return laser==null?null:laser.heat();
    }
    public static boolean hasSink(GunData gun) { return heat(gun)!=null; }

    public static double heatPerShot(GunData gun,double nativeHeat) {
        var heat=heat(gun);
        return heat==null?nativeHeat:heat.shotAt(GunDataKt.magazineLevel(gun));
    }

    public static void shot(GunData gun,Entity shooter,long now) {
        if (!hasSink(gun)) return;
        // Source clamps to its capacity, including fractional attachment levels.
        if(gun.heat.get()>=100-1e-8){
            gun.heat.set(100.0);
            if(!gun.overHeat.get()){
                gun.overHeat.set(true);
                if(shooter instanceof net.minecraft.server.level.ServerPlayer p)
                    p.playNotifySound(com.atsuishio.superbwarfare.init.ModSounds.OVERHEAT.get(),
                            net.minecraft.sounds.SoundSource.PLAYERS,2f,1f);
            }
        }
        CustomData.update(DataComponents.CUSTOM_DATA,gun.stack,t->t.putLong(LAST,now));
    }

    public static boolean cooldown(Entity holder,GunData gun,int ticks) {
        var heat=heat(gun);
        if (heat==null) return false;
        // Older imports used the source's large timestamp field as a real magazine.
        // Avoid exposing it as rounds or allowing it to fill the one-sink reload slot.
        if(gun.ammo.get()!=0) gun.ammo.set(0);
        if (holder!=null && !holder.level().isClientSide && !gun.overHeat.get() && !gun.reloading()) {
            double before=gun.heat.get();
            long now=holder.level().getGameTime();
            var state=gun.stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe();
            long last=state.contains(LAST)?state.getLong(LAST):now-heat.delay()-1;
            int elapsed=(int)Math.clamp(now-last-heat.delay()+1,0,Math.max(0,ticks));
            double next=Math.max(0,before-heat.coolingAt(GunDataKt.magazineLevel(gun))*elapsed);
            if (next!=before){gun.heat.set(next);gun.invalidateProperties();}
        }
        return true;
    }

    public static void seat(Entity holder,GunData gun,int total) {
        var heat=heat(gun);
        if (heat==null || holder==null || holder.level().isClientSide) return;
        var state=gun.reload.state();
        if(state!=ReloadState.NORMAL_RELOADING && state!=ReloadState.EMPTY_RELOADING) return;
        int feed=state==ReloadState.EMPTY_RELOADING?heat.lockedFeed():heat.warmFeed();
        if (total-gun.reload.time()!=feed || !gun.hasBackupAmmo(holder)) return;
        gun.consumeBackupAmmo(holder,1);
        gun.heat.set(0.0);
        gun.overHeat.set(false);
        gun.invalidateProperties();
    }
}
