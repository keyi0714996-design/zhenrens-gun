package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.GunData;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

public final class RoundLoading {
    public static final TagKey<Item> REVOLVERS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("junran_gun_workshop","handling/revolver"));

    private RoundLoading() {}

    public static boolean stopAfterCurrentRound(GunData gun) {
        var reload=gun.reload;
        int stage=reload.stage();
        if(stage<1 || stage>3)return false;
        if(stage!=3){
            gun.forceStop.set(true);
            // At 1 the native loader already committed the round and checked its
            // finish condition. Do not let it start another loop on the next tick.
            if(stage==2 && reload.iterativeLoadTimer.get()==1)finishAtBoundary(gun);
            gun.save();
        }
        return true;
    }

    // Some native guns load their first round during preparation on an empty
    // chamber. Honour a queued click at THAT boundary, before the normal loop.
    public static void beforeIteration(GunData gun) {
        if(gun.reload.stage()==1 && gun.forceStop.get() && gun.reload.prepareLoadTimer.get()==2)
            finishAtBoundary(gun);
    }

    private static void finishAtBoundary(GunData gun) {
        gun.stopped.set(true);
        gun.reload.stage3Starter.markStart();
    }
}
