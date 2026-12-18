package dev.junran.gunworkshop;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Sparse local settings. Missing items stay in the list when their packs are disabled. */
public final class PointingTuning {
    private PointingTuning(){}
    public record Values(int turn,int horizontal,int vertical) {
        public Values {
            if(turn<15||turn>200||horizontal<0||horizontal>30||vertical<0||vertical>25)
                throw new IllegalArgumentException("Invalid pointing override");
        }
    }
    private static final Values INHERIT=new Values(100,0,0);
    private static final Map<String,Values> values=new TreeMap<>();
    private static List<? extends String> loaded;

    public static String family(GunHandling category){return "#"+category.name().toLowerCase(Locale.ROOT);}
    public static String item(ItemStack stack){return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();}

    private static Map.Entry<String,Values> parse(String line){
        int split=line.indexOf('=');
        if(split<=0)throw new IllegalArgumentException();
        String key=line.substring(0,split);
        String[] fields=line.substring(split+1).split(",",-1);
        if(fields.length!=3)throw new IllegalArgumentException();
        var v=new Values(Integer.parseInt(fields[0]),Integer.parseInt(fields[1]),Integer.parseInt(fields[2]));
        if(key.startsWith("#")){
            if(v.turn!=100||!family(GunHandling.valueOf(key.substring(1).toUpperCase(Locale.ROOT))).equals(key))
                throw new IllegalArgumentException();
        }else if(key.indexOf(':')<=0||key.endsWith(":")||ResourceLocation.tryParse(key)==null)throw new IllegalArgumentException();
        return Map.entry(key,v);
    }
    static boolean valid(Object entry){
        if(!(entry instanceof String s))return false;
        try{parse(s);return true;}catch(IllegalArgumentException ex){return false;}
    }
    private static void refresh(){
        var current=WorkshopOptions.POINTING_TUNING.get();
        if(loaded==current)return;
        values.clear();
        for(String row:current){
            var e=parse(row);
            values.put(e.getKey(),e.getValue());
        }
        loaded=current;
    }
    public static Values get(String key){
        refresh();
        return values.getOrDefault(key,INHERIT);
    }
    public static void set(String key,Values v){
        refresh();
        if(v.equals(INHERIT))values.remove(key);else values.put(key,v);
        var rows=new ArrayList<String>();
        values.forEach((k,e)->rows.add(k+"="+e.turn+","+e.horizontal+","+e.vertical));
        WorkshopOptions.POINTING_TUNING.set(rows);
        loaded=rows;
    }
}
