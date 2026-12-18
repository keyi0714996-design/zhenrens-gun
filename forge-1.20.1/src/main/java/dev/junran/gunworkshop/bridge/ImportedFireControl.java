package dev.junran.gunworkshop.bridge;

import net.minecraft.world.entity.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

/** Select a visible point for aim assist or the initial lock of a guided round. */
public final class ImportedFireControl {
    private ImportedFireControl() {}
    public record Mark(LivingEntity entity, Vec3 point) {}
    static String script(PackCompiler c,PackCompiler.Entry source,String id,String folder)throws java.io.IOException{
        var ref=c.find(source.pack(),PackCompiler.resource(id,folder,".lua"));if(ref==null)return "";
        try(var in=ref.source().open(ref.file())){byte[] bytes=in.readNBytes(65537);return bytes.length<=65536?new String(bytes,java.nio.charset.StandardCharsets.UTF_8):"";}
    }
    static com.google.gson.JsonObject declaration(PackCompiler c,PackCompiler.Entry source,com.google.gson.JsonObject data)throws java.io.IOException{
        var g=PackInput.object(PackInput.object(data.get("gunsmithlib_extension")).get("fire_control"));
        double cone=PackInput.num(g,"angular_range",0),range=PackInput.num(g,"range_override",0),torque=PackInput.num(g,"torque",0),blend=PackInput.num(g,"torque_lerp_rate",0);
        if(cone<=0||range<=0||torque<=0||blend<=0)return null;
        String lua=script(c,source,PackInput.str(data,"script",""),"data/%/scripts/");
        boolean semi=lua.contains("api:getFireMode() == SEMI")&&lua.contains("cache.guided = true")&&lua.contains("cache.guided = false");
        boolean aim=semi&&lua.contains("api:getAimingProgress() >= 0.9")&&lua.contains("api:setOverheatLocked(lock)");
        double directSpeed=semi?property(lua,"ammo_speed"):0, directLife=semi?property(lua,"bullet_life"):0;
        return PackCompiler.obj("cone",net.minecraft.util.Mth.clamp(cone,0,89),"range",net.minecraft.util.Mth.clamp(range,0,512),"torque",net.minecraft.util.Mth.clamp(torque,0,45),
                "blend",net.minecraft.util.Mth.clamp(blend,0,1),"semiOnly",semi,"aimOnly",aim,"directSpeed",ProjectileProfile.speed(directSpeed),"directLife",(int)Math.ceil(20*directLife));
    }
    private static double property(String lua,String name){
        var m=java.util.regex.Pattern.compile("(?s)id\\s*==\\s*\""+name+"\"[^\\n]*\\n\\s*if not\\(cache.guided\\) then\\s*return\\s+([0-9]+(?:\\.[0-9]+)?)").matcher(lua);
        return m.find()?net.minecraft.util.Mth.clamp(Double.parseDouble(m.group(1)),0,2000):0;
    }
    public static ProjectileProfile activeProfile(net.minecraft.world.item.ItemStack stack){
        var p=PackBridge.flight(stack);
        if(p==null||p.guidance()==null)return p;
        var data=com.atsuishio.superbwarfare.data.gun.GunData.from(stack);
        return p.guidance().mode(data)&&(!p.guidance().aimOnly()||data.zooming.get())?p:null;
    }
    static Vec3 steer(Vec3 velocity,Vec3 direct,ProjectileProfile.Guidance guide){
        double speed=velocity.length();if(speed<1e-6||direct.lengthSqr()<1e-6)return velocity;
        var from=velocity.scale(1/speed);var to=direct.normalize();
        double angle=Math.acos(net.minecraft.util.Mth.clamp(from.dot(to),-1,1));if(angle<1e-6)return velocity;
        double step=Math.min(Math.toRadians(guide.torque()),angle*guide.blend());
        Vec3 tangent=to.subtract(from.scale(from.dot(to))).normalize();
        if(tangent.lengthSqr()<.5)return velocity;
        return from.scale(Math.cos(step)).add(tangent.scale(Math.sin(step))).scale(speed);
    }
    public static Mark select(LivingEntity viewer, ProjectileProfile profile) {
        if (profile == null || profile.cone() < .5 || profile.range() <= 0) return null;
        double range = profile.range(), cone = Math.toRadians(profile.cone()), limit = Math.cos(cone);
        Vec3 eye = viewer.getEyePosition(), look = viewer.getViewVector(1);
        // The swept ray box omits targets that are inside the authored cone but
        // more than two blocks from the sightline, especially at long range.
        AABB area = viewer.getBoundingBox().expandTowards(look.scale(range))
                .inflate(range*Math.sin(Math.min(cone,Math.PI/2))+1);
        double best = Double.POSITIVE_INFINITY;
        Mark mark = null;
        for (var mob : viewer.level().getEntitiesOfClass(LivingEntity.class, area,
                e -> e != viewer && e.isAlive() && viewer.canAttack(e))) {
            Vec3 point = visiblePoint(viewer, eye, mob);
            if (point == null) continue;
            Vec3 delta = point.subtract(eye);
            double d2 = delta.lengthSqr();
            if (d2 < 1e-6 || d2 > range * range) continue;
            double cos = look.dot(delta) / Math.sqrt(d2);
            if (cos < limit) continue;
            double angle = Math.acos(net.minecraft.util.Mth.clamp(cos, -1, 1)) / cone;
            double score = .5 * d2 / (range * range) + angle * angle;
            if (score < best) { best = score; mark = new Mark(mob, point); }
        }
        return mark;
    }
    private static Vec3 visiblePoint(LivingEntity viewer, Vec3 start, LivingEntity mob) {
        Vec3 eyes = mob.getEyePosition();
        if (clear(viewer, start, eyes)) return eyes;
        AABB box = mob.getBoundingBox();
        if (mob.getPose() != Pose.STANDING || box.getYsize() <= Math.max(box.getXsize(), box.getZsize())) return null;
        Vec3 feet = mob.position(), middle = eyes.lerp(feet, .5);
        return clear(viewer, start, middle) ? middle : clear(viewer, start, feet) ? feet : null;
    }
    private static boolean clear(LivingEntity viewer, Vec3 start, Vec3 end) {
        return viewer.level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, viewer)).getType() == HitResult.Type.MISS;
    }
    static void release(ImportedBullet round, LivingEntity viewer, ProjectileProfile profile) {
        double speed = round.getDeltaMovement().length();
        if (speed <= .001 || viewer.level().isClientSide) return;
        Mark mark = select(viewer, profile);
        if (mark == null) return;
        Vec3 motion = mark.entity().getDeltaMovement();
        if (!(mark.entity() instanceof FlyingMob) && !mark.entity().isNoGravity()) motion = motion.multiply(1,0,1);
        double ticks = Math.floor(mark.point().distanceTo(round.position()) / speed) - 1;
        Vec3 delta = mark.point().add(motion.scale(ticks)).subtract(round.position());
        if (delta.lengthSqr() < 1e-6) return;
        round.setDeltaMovement(delta.normalize().scale(speed));
        round.updateHeading();
    }
}
