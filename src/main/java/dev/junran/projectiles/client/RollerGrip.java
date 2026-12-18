package dev.junran.projectiles.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Item-model pixels. The cable meets the underside of both grooves at (8,11,8).
 * The two hand centres lie on the same rubber bar, at (6.5,3,5) and (6.5,3,11). */
public final class RollerGrip {
    private static final float SCALE=.90f;
    private static Quaternionf orientation(Vec3 tangent) {
        return new Quaternionf().rotationYXZ((float)Math.atan2(tangent.x,tangent.z),
            (float)-Math.atan2(tangent.y,Math.hypot(tangent.x,tangent.z)),0);
    }
    public static Vec3 contact(Vec3 tangent, boolean front) {
        var offset = new Vector3f(-1.5f,-8f,front ? 3f : -3f).mul(SCALE/16f);
        return new Vec3(orientation(tangent).transform(offset));
    }
    public static void place(PoseStack pose,Vec3 tangent,double height) {
        pose.translate(0,height,0);
        pose.mulPose(orientation(tangent));
        pose.scale(SCALE,SCALE,SCALE);
        // ItemRenderer centres NONE at (8,8,8); align the groove bottom with the cable.
        pose.translate(0,-3f/16f,0);
    }
    private RollerGrip() {}
}
