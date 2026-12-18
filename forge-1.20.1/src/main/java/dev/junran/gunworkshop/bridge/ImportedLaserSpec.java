package dev.junran.gunworkshop.bridge;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.Set;
import static dev.junran.gunworkshop.bridge.PackCompiler.obj;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** Read only declarations. A display.laser on an ordinary gun is not a firing effect. */
public record ImportedLaserSpec(int color, float width, int visibleTicks, int igniteTicks, Heat heat, LaserScatter scatter) {
    public record Radiator(double capacity, double cooling) {}
    public record Heat(double perShot, double cooling, int delay, int warmFeed, int lockedFeed, List<Radiator> radiator) {
        public double shotAt(int level) { return level<=0?perShot:perShot/radiator.get(Math.min(level,radiator.size())-1).capacity; }
        public double coolingAt(int level) {
            if(level<=0)return cooling;
            var r=radiator.get(Math.min(level,radiator.size())-1);
            return r.cooling/r.capacity;
        }
    }
    private static final Set<String> SINK_SCRIPTS = Set.of("zeta:foxatl_heat", "zeta:trident_logic");

    static ImportedLaserSpec source(JsonObject data, JsonObject display) { return source(data,display,""); }
    static ImportedLaserSpec source(JsonObject data, JsonObject display,String scriptText) {
        var bullet = object(data.get("bullet"));
        var declared = object(bullet.get("workshop_laser"));
        var sourceHeat = object(data.get("heat"));
        var script = str(data, "script", "");
        double max = num(sourceHeat, "max", 0), perShot = num(sourceHeat, "per_shot", 0);
        boolean sink = SINK_SCRIPTS.contains(script) && str(data,"ammo","").equals("zeta:las_16_ammo")
                && str(object(data.get("reload")), "type", "").equals("fuel") && max > 0 && perShot > 0;
        if ((bullet.size()==0) || !sink && (declared.size()==0)) return null;
        var laser = object(display.get("laser"));
        var ammo = object(display.get("ammo"));
        String tint = str(declared, "color", str(laser, "default_color", str(ammo,"tracer_color","")));
        if (tint.startsWith("0x")) tint = "#" + tint.substring(2);
        var params = object(data.get("script_param"));
        double cooling=num(params,"cooldown",2);
        Heat heat = sink ? new Heat(net.minecraft.util.Mth.clamp(100 * perShot / max, .01, 100),
                net.minecraft.util.Mth.clamp(100 * cooling / max, 0, 100),
                (int)Math.ceil(net.minecraft.util.Mth.clamp(num(sourceHeat, "cooling_delay", 1000), 0, 60000) / 50),
                ticks(num(params, "reload_feed", 1)), ticks(num(params, "empty_feed", 1)),
                java.util.stream.IntStream.rangeClosed(1,3).mapToObj(i->new Radiator(
                        net.minecraft.util.Mth.clamp(num(params,"maxMag"+i,1),.1,100),
                        net.minecraft.util.Mth.clamp(100*num(params,"coolingMag"+i,cooling)/max,0,100))).toList()) : null;
        var ignite = object(bullet.get("ignite"));
        return new ImportedLaserSpec(ProjectileProfile.color(tint, 0xffe949),
                (float)net.minecraft.util.Mth.clamp(num(declared, "width", num(laser, "width", .025)), .018, .1),
                (int)net.minecraft.util.Mth.clamp(num(declared, "visible_ticks", (laser.size()==0) ? 2 : 3), 1, 6),
                "true".equals(str(ignite, "entity", "")) ? (int)net.minecraft.util.Mth.clamp(num(bullet, "ignite_entity_time", 2), 0, 1200) : 0,
                heat,LaserScatter.source(data,scriptText,(int)num(bullet,"bullet_amount",1)));
    }

    static int ticks(double seconds) { return (int)net.minecraft.util.Mth.clamp(Math.round(seconds * 20), 1, 1200); }

    JsonObject save() {
        var row = obj("rgb", color, "width", width, "visible", visibleTicks, "ignite", igniteTicks);
        if (scatter != null)row.add("scatter",scatter.save());
        if (heat != null) row.add("heat",obj("shot",heat.perShot,"cooling",heat.cooling,"delay",heat.delay,
                "warmFeed",heat.warmFeed,"lockedFeed",heat.lockedFeed,"radiator",
                JSON.toJsonTree(heat.radiator)));
        return row;
    }

    static ImportedLaserSpec load(JsonObject row) {
        var h=object(row.get("heat"));
        return new ImportedLaserSpec((int)num(row,"rgb",0xffe949),(float)num(row,"width",.025),
                (int)num(row,"visible",2),(int)num(row,"ignite",0),(h.size()==0)?null:
                new Heat(num(h,"shot",0),num(h,"cooling",0),(int)num(h,"delay",0),(int)num(h,"warmFeed",1),(int)num(h,"lockedFeed",1),
                        java.util.stream.IntStream.range(0,3).mapToObj(i->{
                            var tiers=array(h,"radiator");var r=i<tiers.size()?object(tiers.get(i)):new JsonObject();
                            return new Radiator(num(r,"capacity",1),num(r,"cooling",num(h,"cooling",0)));
                        }).toList()),LaserScatter.load(object(row.get("scatter"))));
    }
}
