package dev.junran.projectiles;

import com.atsuishio.superbwarfare.entity.projectile.SmokeDecoyEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Uses the colored particle and smoke marker used by Superb Warfare's M18. */
final class SuperbSmoke {
    static void marker(ServerLevel level, Vec3 center, SpearProfiles.Profile profile) {
        SmokeDecoyEntity marker = new SmokeDecoyEntity(level);
        marker.setPos(center);
        marker.setLife(profile.smokeTicks());
        marker.setIgniteTime(-1);
        marker.setReleaseSmoke(false);
        int c=profile.smokeColor();
        marker.setColor(((c >> 16) & 255)/255f, ((c >> 8) & 255)/255f, (c & 255)/255f);
        level.addFreshEntity(marker);
    }
}
