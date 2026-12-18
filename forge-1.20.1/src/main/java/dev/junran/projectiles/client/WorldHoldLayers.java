package dev.junran.projectiles.client;

import dev.junran.gunworkshop.GunHandling;

/** The regular world hold stays underneath temporary movement and interaction layers. */
final class WorldHoldLayers {
    private WorldHoldLayers() {}

    record Carry(float pitch, float yaw, float roll, float drop, float tuck, float stride) {}

    static Carry carry(GunHandling family) {
        return switch (family) {
            case SIDEARM -> new Carry(-18, 11, 8, 1.25f, 1.8f, .86f);
            case COMPACT -> new Carry(22, 12, 12, 1.45f, 1.55f, .72f);
            case RIFLE -> new Carry(30, 8, 9, 1.70f, 1.40f, .65f);
            case SHOTGUN -> new Carry(35, 6, 7, 1.75f, 1.45f, .60f);
            case PRECISION -> new Carry(38, 4, 4, 1.65f, 1.35f, .53f);
            case SUPPORT -> new Carry(12, 5, 5, 1.10f, 1.00f, .41f);
            case HANDHELD_LAUNCHER -> new Carry(23, 9, 8, 1.55f, 1.30f, .44f);
            case BOW -> new Carry(8, 12, 24, 1.60f, 1.10f, .62f);
            case CROSSBOW -> new Carry(28, 7, 7, 1.55f, 1.30f, .52f);
            default -> null;
        };
    }

    static float smooth(float x) {
        x = net.minecraft.util.Mth.clamp(x, 0, 1);
        return x*x*(3-2*x);
    }

    static float approach(float previous, boolean active, float elapsed) {
        float step = net.minecraft.util.Mth.clamp(elapsed, 0, 10) / (active ? 5f : 4f);
        return active ? Math.min(1, previous + step) : Math.max(0, previous - step);
    }

    static float actionWeight(float phase, float enter, float leave) {
        return smooth(phase / enter) * smooth((1-phase) / leave);
    }
}
