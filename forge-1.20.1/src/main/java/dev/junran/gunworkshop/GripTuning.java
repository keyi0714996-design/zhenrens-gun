package dev.junran.gunworkshop;

import java.util.*;
import net.minecraft.resources.ResourceLocation;

/** Sparse client-side visual choices; never reclassify the item for gameplay. */
public final class GripTuning {
    private GripTuning() {}
    public enum Style {
        AUTO, NATIVE, SINGLE, PISTOL, COMPACT, RIFLE, SHOTGUN, SPECIAL_SHOTGUN,
        MARKSMAN, SNIPER, GRENADE, SHOULDER, SUPPORT, MACHINE, PAIRED_HANDLES
    }
    public record Choice(Style base,Style stocked) {
        public Style select(boolean equipped){return equipped && stocked!=Style.AUTO?stocked:base;}
    }
    private static final Choice DEFAULT=new Choice(Style.AUTO,Style.AUTO);
    private static final Map<String,Choice> values=new TreeMap<>();
    private static List<? extends String> loaded;
    private static Map.Entry<String,Choice> parse(String line){
        int eq=line.indexOf('=');
        if(eq<1)throw new IllegalArgumentException();
        String id=line.substring(0,eq);
        if(id.indexOf(':')<=0||id.endsWith(":")||ResourceLocation.tryParse(id)==null)throw new IllegalArgumentException();
        String[] names=line.substring(eq+1).split(",",-1);
        if(names.length!=2)throw new IllegalArgumentException();
        return Map.entry(id,new Choice(Style.valueOf(names[0]),Style.valueOf(names[1])));
    }
    static boolean valid(Object row){
        if(!(row instanceof String line))return false;
        try{parse(line);return true;}catch(IllegalArgumentException e){return false;}
    }
    private static void refresh(){
        var rows=WorkshopOptions.GRIPS.get();
        if(rows==loaded)return;
        values.clear();
        for(String row:rows){var e=parse(row);values.put(e.getKey(),e.getValue());}
        loaded=rows;
    }
    public static Choice get(String id){refresh();return values.getOrDefault(id,DEFAULT);}
    public static void set(String id,boolean equipped,Style style){
        var old=get(id);
        var next=equipped?new Choice(old.base,style):new Choice(style,old.stocked);
        if(next.equals(DEFAULT))values.remove(id);else values.put(id,next);
        var rows=new ArrayList<String>();
        values.forEach((k,v)->rows.add(k+"="+v.base+","+v.stocked));
        WorkshopOptions.GRIPS.set(rows);
        loaded=rows;
    }
}
