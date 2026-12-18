package dev.junran.gunworkshop.bridge;

import com.atsuishio.superbwarfare.data.gun.FireMode;
import com.atsuishio.superbwarfare.data.gun.ShootParameters;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;

import static dev.junran.gunworkshop.bridge.PackCompiler.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** Ports two verified gameplay scripts to the Minecraft projectile and charge APIs. */
public final class ImportedPayload {
    private static final String STAGED="c024664b269a4a21cd1fd99598cc51fbd8fab1b7ddd3f4ec387bc61038e8efa6";
    private static final String CLUSTER="2620d846ea4f65a48de6a34cd006f4ae9ac9a8d4336ae934124b4a21961e8ef6";
    private static final String CHARGE_RECHARGE="fdab6cfd68d158af50fa98ff2d78a7d2df0e2bf5bd70d28280778c0a745d70c1";
    private static final String INFINITE="e63b4fe2d07b9ed79bd921450cdc9f2225fae7fbc2366b1a760ba6029bbc8a5b";
    private static final String AUTOMATIC_FEED="6f895789594aa76d2e955bb39e814e4156db27b28e688448ababe35d2214c3d2";
    public static final double MINIMUM=24d/66d,FULL=55d/66d;
    private static void charge(JsonObject def,JsonObject client,JsonObject clips,int duration,double min,String power){
        var modes=new JsonArray();
        modes.add(obj("Mode","Charge","Charge",obj("Duration",duration,"Trigger","AutoAtFull","PowerMode",power,"MinPower",min)));
        def.add("AvailableFireModes",modes);
        def.addProperty("DefaultFireMode","Charge");
        def.addProperty("ClearHoldProgressAfterShoot",true);
        var animations=object(client.get("Animation"));
        if(clips.has("charge"))animations.addProperty("Charge","charge");
        else if(clips.has("charge_spin"))animations.addProperty("Charge","charge_spin");
        client.add("Animation",animations);
    }
    static void noManualReload(String digest,JsonObject data,JsonObject def,JsonObject client,JsonObject clips,JsonObject meta){
        if(AUTOMATIC_FEED.equals(digest)){
            def.addProperty("HasBarrelBullet",false);
            def.add("ReloadTypes",new JsonArray());
            meta.addProperty("sourceNoReload",true);meta.addProperty("feed","automatic");meta.addProperty("reloadMethod","automatic");
            meta.addProperty("autoload",true);
            return;
        }
        if(!INFINITE.equals(digest)&&!CHARGE_RECHARGE.equals(digest))return;
        def.addProperty("Magazine",0);def.addProperty("HasBarrelBullet",false);
        def.addProperty("AmmoCostPerShoot",0);def.add("ReloadTypes",new JsonArray());
        meta.addProperty("sourceNoReload",true);meta.addProperty("feed","none");meta.addProperty("reloadMethod","none");
        if(CHARGE_RECHARGE.equals(digest)){
            int rpm=(int)net.minecraft.util.Mth.clamp(num(data,"rpm",1200),20,2000);
            charge(def,client,clips,(int)Math.ceil(81*1200d/rpm),1,"Full");
            meta.addProperty("rechargeTicks",(int)Math.ceil(num(object(data.get("heat")),"max",480)/2));
        }
    }
    static void compile(String digest,JsonObject data,JsonObject def,JsonObject payload,JsonObject meta,JsonObject client,JsonObject clips){
        if(CLUSTER.equals(digest)){
            def.addProperty("Projectile",NS+":kinetic");
            def.addProperty("ProjectileAmount",1);
            def.addProperty("ProjectileLife",200);
            // The pack's alternate mode chooses a payload. It is not a sequence of launcher shots.
            def.add("AvailableFireModes",JSON.toJsonTree(java.util.List.of("Semi","Burst")));
            def.addProperty("DefaultFireMode","Semi");
            def.addProperty("BurstAmount",1);
            payload.addProperty("adaptation","core_and_fragments");
            payload.addProperty("scriptBurstUnverified",false);
        }else if(STAGED.equals(digest)){
            int rpm=(int)net.minecraft.util.Mth.clamp(num(data,"rpm",1200),20,2000);
            int duration=(int)Math.ceil(66*1200d/rpm);
            charge(def,client,clips,duration,MINIMUM,"Current");
            def.addProperty("Projectile",NS+":kinetic");
            payload.addProperty("adaptation","staged_charge");
            payload.addProperty("scriptChargeUnverified",false);
            meta.addProperty("chargeTicks",duration);
        }
    }
    public static boolean staged(ItemStack stack){
        var w=PackBridge.weapon(stack);
        return w!=null&&w.has("chargeTicks");
    }
    public static boolean cooldownManaged(ItemStack stack){
        var w=PackBridge.weapon(stack);
        return w!=null&&(w.has("chargeTicks")||w.has("rechargeTicks"));
    }
    public static boolean cluster(ItemStack stack){
        var w=PackBridge.weapon(stack);
        return w!=null&&"core_and_fragments".equals(str(object(w.get("explosivePayload")),"adaptation",""));
    }
    static int tier(double power){return power>=1?3:power>=FULL?2:power>=MINIMUM?1:0;}
    public static boolean validCharge(ShootParameters shot){return !staged(shot.data.stack)||Double.isFinite(shot.power)&&tier(shot.power)>0;}
    public static void afterShot(ShootParameters shot){
        var w=PackBridge.weapon(shot.data.stack);
        if(w==null||!(shot.shooter instanceof net.minecraft.server.level.ServerPlayer player))return;
        int delay=w.has("chargeTicks")?(tier(shot.power)==3?20:5):(int)num(w,"rechargeTicks",0);
        if(delay>0)player.getCooldowns().addCooldown(shot.data.stack.getItem(),delay);
    }
    static void tickFeed(net.minecraft.server.level.ServerPlayer player,ItemStack stack){
        var weapon=PackBridge.weapon(stack);
        if(weapon==null||!weapon.has("autoload")||player.isSpectator()||!player.isAlive())return;
        var gun=com.atsuishio.superbwarfare.data.gun.GunData.from(stack);
        if(gun.ammo.get()!=0||gun.reloading())return;
        if(!player.getAbilities().instabuild&&gun.selectedAmmoConsumer().consume(gun,player,1)!=1)return;
        gun.ammo.set(gun.get(com.atsuishio.superbwarfare.data.gun.GunProp.MAGAZINE));
        gun.cachedBackupAmmo=-1;
        gun.save();
    }
    static int rangedFuse(double distance,double speed){
        double range=distance>=128?256:distance;
        return Math.max(1,(int)Math.ceil(Math.max(range-5,5)/Math.max(.25,speed)-.1));
    }
    public static boolean jet(ShootParameters shot){
        return new ResourceLocation(NS,"a/zeta/jet").equals(shot.data.attachment.id(AttachmentType.MAGAZINE));
    }
    static void cluster(ImportedBullet bullet,ShootParameters shot){
        boolean frag=shot.data.selectedFireModeInfo().mode==FireMode.BURST;
        if(jet(shot)){
            bullet.setDamage(12);bullet.setExplosionDamage(40);bullet.setExplosionRadius(8);
            bullet.setDeltaMovement(bullet.getDeltaMovement().scale(.7));
            bullet.setCustomGravity(.098f);bullet.setDrag(.001f);return;
        }
        double speed=bullet.getDeltaMovement().length();
        var start=shot.shooter==null?shot.shootPosition:shot.shooter.getEyePosition();
        var end=start.add(shot.shootDirection.normalize().scale(128));
        var trace=shot.level.clip(new ClipContext(start,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,shot.shooter==null?bullet:shot.shooter));
        var mob=shot.shooter==null?null:net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(
                shot.level,shot.shooter,start,trace.getLocation(),new net.minecraft.world.phys.AABB(start,trace.getLocation()).inflate(1),
                target->target.isAlive()&&target.isPickable()&&!target.isSpectator());
        double distance=mob==null?(trace.getType()==HitResult.Type.MISS?128:start.distanceTo(trace.getLocation())):start.distanceTo(mob.getLocation());
        int fuse=frag?rangedFuse(distance,speed):8;
        if(frag){
            bullet.setDeltaMovement(bullet.getDeltaMovement().scale(8d/11d));
            bullet.setCustomGravity(0);bullet.setDrag((float)net.minecraft.util.Mth.clamp(speed*.05/Math.max(1,distance/20),0,.6));
        }
        bullet.setDamage(frag?16:32);bullet.setExplosionRadius(frag?16:12);bullet.setExplosionDamage(frag?64:48);
        bullet.setCluster(frag?2:1,fuse);
    }
}
