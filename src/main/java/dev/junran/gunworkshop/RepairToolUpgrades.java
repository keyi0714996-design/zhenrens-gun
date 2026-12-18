package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.item.gun.special.RepairToolItem;
import com.google.gson.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/** Persistent tool fittings use SBW's existing per-stack property override and FE container. */
public final class RepairToolUpgrades {
    private static final String KEY="junran_gun_workshop";
    public enum Kind { BATTERY, THERMAL }
    public record Preview(boolean allowed,String reason,int level,int capacity,double heatPerShot){}
    private record Plan(Preview preview,GunData data,CompoundTag upgrades,JsonObject properties){}
    private RepairToolUpgrades(){}

    public static Preview preview(ItemStack tool,Kind kind){return plan(tool,kind).preview();}
    public static Preview install(ItemStack tool,Kind kind){
        var plan=plan(tool,kind);if(!plan.preview().allowed())return plan.preview();
        var data=plan.data();
        // Re-express the existing absolute heat in the enlarged thermal capacity. No instant cooling.
        int previous=plan.upgrades().getInt("thermal");
        if(kind==Kind.THERMAL){
            data.heat.set(data.heat.get()*(1.0+previous)/(2.0+previous));
            plan.upgrades().putInt("thermal",previous+1);
        }else plan.upgrades().putInt("battery",plan.upgrades().getInt("battery")+1);
        data.tag().put(KEY,plan.upgrades());
        data.propertyOverrideString.set(plan.properties().toString());
        data.save();
        return plan.preview();
    }
    private static Plan denied(String reason){return new Plan(new Preview(false,reason,0,0,0),null,null,null);}
    private static Plan plan(ItemStack tool,Kind kind){
        if(tool.getCount()!=1||!(tool.getItem() instanceof RepairToolItem))return denied("副手需要一把卓越维修枪");
        try{
            var data=GunData.from(tool);var state=data.tag().getCompound(KEY).copy();
            int battery=state.getInt("battery"),thermal=state.getInt("thermal");
            if(battery<0||battery>3||thermal<0||thermal>3)return denied("升级记录无效，保留原工具");
            int level=kind==Kind.BATTERY?battery:thermal;
            if(level==3)return denied("这类升级已达到三级");
            String raw=data.propertyOverrideString.get();
            var properties=raw==null||raw.isBlank()?new JsonObject():JsonParser.parseString(raw).getAsJsonObject();
            if(!state.contains("schema")){
                state.putInt("schema",1);
                state.putInt("base_capacity",properties.has("MaxEnergy")?properties.get("MaxEnergy").getAsInt():data.getDefault().getMaxEnergy());
                state.putDouble("base_heat",properties.has("HeatPerShoot")?properties.get("HeatPerShoot").getAsDouble():data.getDefault().getHeatPerShoot());
            }
            int base=state.getInt("base_capacity");double heat=state.getDouble("base_heat");
            if(state.getInt("schema")!=1||base<1||base>Integer.MAX_VALUE/8||!Double.isFinite(heat)||heat<=0)return denied("工具基础属性无效，保留原工具");
            // Do not silently overwrite another add-on's later changes to our fitted properties.
            if(battery>0&&(!properties.has("MaxEnergy")||properties.get("MaxEnergy").getAsInt()!=base*(1<<battery)))return denied("电容属性已被其他改装改变，请先检查兼容性");
            if(thermal>0&&(!properties.has("HeatPerShoot")||Math.abs(properties.get("HeatPerShoot").getAsDouble()-heat/(1+thermal))>1e-10))return denied("耐热属性已被其他改装改变，请先检查兼容性");
            int capacity=base*(1<<(battery+(kind==Kind.BATTERY?1:0)));
            double nextHeat=heat/(1+thermal+(kind==Kind.THERMAL?1:0));
            if(kind==Kind.BATTERY)properties.addProperty("MaxEnergy",capacity);
            else properties.addProperty("HeatPerShoot",nextHeat);
            return new Plan(new Preview(true,"",level+1,capacity,nextHeat),data,state,properties);
        }catch(RuntimeException malformed){return denied("无法读取此工具改装，未消耗升级件");}
    }
}
