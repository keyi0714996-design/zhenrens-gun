package dev.junran.gunworkshop.bridge;

import com.google.gson.JsonObject;

/** Per gun, even when two guns share the same registered ammo item and entity model. */
public record ProjectileProfile(float drag, int interval, int rgb, double cone, double range, Guidance guidance) {
    public record Guidance(double torque,double blend,boolean semiOnly,boolean aimOnly,double directSpeed,int directLife){
        public boolean mode(com.atsuishio.superbwarfare.data.gun.GunData gun){return !semiOnly||gun.selectedFireModeInfo().mode.name().equals("SEMI");}
    }
    public ProjectileProfile(float drag,int interval,int rgb,double cone,double range){this(drag,interval,rgb,cone,range,null);}
    static ProjectileProfile from(JsonObject o) {
        var g=PackInput.object(o.get("guidance"));
        var guide=(g.size()==0)?null:new Guidance(PackInput.num(g,"torque",0),PackInput.num(g,"blend",0),
                g.get("semiOnly").getAsBoolean(),g.get("aimOnly").getAsBoolean(),PackInput.num(g,"directSpeed",0),(int)PackInput.num(g,"directLife",0));
        return new ProjectileProfile(o.get("drag").getAsFloat(), o.get("interval").getAsInt(),
                o.get("color").getAsInt(), o.get("cone").getAsDouble(), o.get("range").getAsDouble(),guide);
    }
    // TaCZ 1.21.1 GlobalBulletSpeedModifier default; speed and additive modifiers share the same units.
    static double speed(double blocksPerSecond) { return blocksPerSecond * 2.0 / 20.0; }
    static int color(String text, int fallback) {
        return text.matches("#[0-9a-fA-F]{6}") ? Integer.parseInt(text.substring(1), 16) : fallback;
    }
}
