package dev.junran.gunworkshop;

import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;

/** Optional overrides in fixed workshop points per second. */
public final class FireRates {
    private FireRates(){}
    public static String key(GunHandling family){return "#"+family.name().toLowerCase(Locale.ROOT);}
    public static double base(GunHandling family){
        return switch(family){
            case SIDEARM -> 1.0;
            case COMPACT -> 1.3;
            case RIFLE, UNCLASSIFIED -> 1.8;
            case SHOTGUN, PRECISION -> 2.2;
            case SUPPORT -> 2.4;
            case BOW, CROSSBOW, HANDHELD_LAUNCHER -> 3.0;
            case SPECIAL_HEAVY -> 3.2;
        };
    }
    static boolean valid(Object entry){
        if(!(entry instanceof String s))return false;
        int i=s.indexOf('=');if(i<1)return false;
        var name=s.substring(0,i);
        if(name.startsWith("#")?Arrays.stream(GunHandling.values()).noneMatch(f->key(f).equals(name)):
                !name.contains(":")||ResourceLocation.tryParse(name)==null)return false;
        try{double d=Double.parseDouble(s.substring(i+1));return d>=0&&d<=100;}
        catch(NumberFormatException ex){return false;}
    }
    public static double read(String name,double fallback){
        return read(name,fallback,false);
    }
    public static double read(String name,double fallback,boolean impulse){
        for(String s:(impulse?WorkshopOptions.FIRE_IMPULSES:WorkshopOptions.FIRE_RATES).get())
            if(s.startsWith(name+"="))return Double.parseDouble(s.substring(name.length()+1));
        return fallback;
    }
    public static double rate(String id,GunHandling family){return read(id,read(key(family),base(family)));}
    public record Effort(double rate,double impulse,boolean bow){}
    private static double value(Number raw,double fallback){
        return raw!=null&&Double.isFinite(raw.doubleValue())?Math.abs(raw.doubleValue()):fallback;
    }
    // Tuned to SBW's animation properties, not per projectile. The reference
    // support profile has weight 6, vertical kick .02 and a 400 RPM cycle.
    public static Effort resolve(ItemStack stack){
        return resolve(stack,false);
    }
    public static Effort resolve(ItemStack stack,boolean automatic){
        var data=GunData.from(stack);
        var family=GunHandling.worldFamily(stack);
        String id=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        boolean bow=family==GunHandling.BOW||GunHandling.nativeBow(stack);
        double weight=Math.min(30,value(data.get(GunProp.WEIGHT),4));
        double cycle=net.minecraft.util.Mth.clamp(value(data.get(GunProp.RPM),400),40,2400);
        double kick=net.minecraft.util.Mth.clamp(Math.max(value(data.get(GunProp.RECOIL_Y),.02)*50,
                value(data.get(GunProp.RECOIL_X),0)*200),0,4);
        double factor=bow?1:net.minecraft.util.Mth.clamp(1+.033*(weight-6)+.18*(kick-1)+.07*Math.log(cycle/400),.55,1.85);
        double rate=read(key(family),base(family))*factor;
        if(!automatic)rate=read(id,rate);
        // Ordinary bursts already pay for recoil in the time rate. Only a
        // pronounced, spaced impulse needs an extra debit on confirmation.
        double peak=Math.max(0,kick*(.45+.1*weight)-1.15)*net.minecraft.util.Mth.clamp((400-cycle)/280,0,1);
        double impulse=Math.min(6,peak*1.7);
        if(!automatic)impulse=read(id,impulse,true);
        if(bow||rate==0)impulse=0;
        return new Effort(rate,impulse,bow);
    }
    public static void put(String name,double value){
        put(name,value,false);
    }
    public static void put(String name,double value,boolean impulse){
        var target=impulse?WorkshopOptions.FIRE_IMPULSES:WorkshopOptions.FIRE_RATES;
        var list=new ArrayList<String>(target.get());
        list.removeIf(s->s.startsWith(name+"="));
        if(value>=0)list.add(name+"="+value);
        target.set(list);
    }
}
