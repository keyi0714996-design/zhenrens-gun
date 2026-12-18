package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.*;
import dev.junran.gunworkshop.bridge.ImportedMagazineMotion;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** A shorter intro followed by the original timeline at its original playback rate. */
public record ReloadMotion(int base,int cut,int reach,float seat,String clip,boolean pocket,float sourceSpan) {
    static final String KEY="WorkshopMagazineMotion";
    /** Times are in ticks. Native TSV entries are normalized to a one-tick clip. */
    public record Mark(String clip,float pickup,float seat,float span){}
    private static final Map<String,Mark> clips=new HashMap<>();
    static {
        try(var r=new BufferedReader(new InputStreamReader(Objects.requireNonNull(ReloadMotion.class.getResourceAsStream("/magazine-motion.tsv")),StandardCharsets.UTF_8))){
            for(String line;(line=r.readLine())!=null;){var f=line.split("\t");clips.put(f[0]+"/"+f[1],new Mark(f[2],Float.parseFloat(f[3]),Float.parseFloat(f[4]),1));}
        }catch(IOException e){throw new ExceptionInInitializerError(e);}
    }
    public static Mark magazineMark(GunData g,boolean deployed){
        String id=BuiltInRegistries.ITEM.getKey(g.stack.getItem())+"/", mode=g.reload.empty()?"ReloadEmpty":"ReloadNormal";
        Mark m=clips.get(id+mode);
        for(String variant:new String[]{deployed?"Deploy":"",
                GunDataKt.isDrumLevel(g)?"Drum":"",HandGuardInfoKt.showsHandGuard(g)?"HandGuard":""}){
            if(!variant.isEmpty()&&clips.containsKey(id+mode+variant)){m=clips.get(id+mode+variant);break;}
        }
        if(m==null)m=clips.get(id+"ReloadNormal");
        return m;
    }
    static void start(ServerPlayer p,GunData g){
        int base=g.reload.time();if(base<5)return;
        Mark m=magazineMark(g,com.atsuishio.superbwarfare.event.DeployedWeaponHandler.isDeployed(p));
        if(m==null)m=ImportedMagazineMotion.find(g,base);
        if(m==null)return;
        boolean one=p.getMainHandItem()==g.stack && p.getOffhandItem().isEmpty() && GunHandling.singleReady(p);
        float scale=m.span==1?base:1;
        int cut=Mth.clamp(Math.round(m.pickup*scale),3,base-2);
        if(m.span!=1&&(m.seat<=cut||m.seat>=base-1))return;
        int reach=Math.clamp(Math.round(cut*(one?.16f:.34f)),one?2:4,one?5:10);
        reach=Math.min(cut-1,reach);
        final int lead=reach;final Mark mark=m;
        CustomData.update(DataComponents.CUSTOM_DATA,g.stack,t->{var v=new net.minecraft.nbt.CompoundTag();
            v.putInt("base",base);v.putInt("cut",cut);v.putInt("reach",lead);v.putFloat("seat",mark.seat*scale);
            if(mark.span!=1)v.putFloat("span",mark.span);
            v.putString("clip",mark.clip);v.putBoolean("pocket",one);t.put(KEY,v);});
        g.reload.setTime(base-cut+reach);
    }
    public static ReloadMotion read(ItemStack st){
        var t=st.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe();
        if(!t.contains(KEY))return null;var v=t.getCompound(KEY);
        return new ReloadMotion(v.getInt("base"),v.getInt("cut"),v.getInt("reach"),v.getFloat("seat"),v.getString("clip"),v.getBoolean("pocket"),v.getFloat("span"));
    }
    // These SBW clips key the wrist and the first contact of the incoming mag before its final seating motion.
    public static boolean authoredInsertion(ItemStack stack){var id=BuiltInRegistries.ITEM.getKey(stack.getItem());return id.getNamespace().equals("superbwarfare") && switch(id.getPath()){
        case "mp_5","vector","ak_47","ak_12","rpk" -> true;default -> false;};}
    public int total(){return base-cut+reach;}
    public float age(float phase){return Mth.clamp(phase,0,1)*total();}
    public float nativeTick(float age){return Mth.clamp(age-reach+cut,cut,base);}
    // Some imported clips have a visual tail after the author's unlock time. Preserve
    // the original insertion speed and fit only the recovery into the remaining time.
    public float sampleTime(float age,float length){
        float t=nativeTick(age);
        if(sourceSpan<=0)return length*t/base;
        if(t>seat)t=Mth.lerp((t-seat)/(base-seat),seat,sourceSpan);
        return length*t/sourceSpan;
    }
    public float cueTick(float time,float length){
        if(sourceSpan<=0)return time/length*base;
        float t=time/length*sourceSpan;
        return t<=seat?t:Mth.lerp((t-seat)/(sourceSpan-seat),seat,base);
    }
    public float release(){return Math.min(3,reach*.75f);}
    public float seated(){return reach+seat-cut;}
    public static float ramp(float t,float a,float b){float w=Mth.clamp((t-a)/Math.max(.001f,b-a),0,1);return w*w*(3-2*w);}
}
