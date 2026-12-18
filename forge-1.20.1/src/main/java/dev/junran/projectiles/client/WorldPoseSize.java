package dev.junran.projectiles.client;

import com.google.gson.*;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import dev.junran.gunworkshop.studio.NativeStudio.HandStyle;

/** A scoped preview uses a private dummy's stack. A published item reads the same multiplier. */
public final class WorldPoseSize extends SimpleJsonResourceReloadListener {
  private static final Map<ResourceLocation,Float> scales=new HashMap<>();
  private static ItemStack trial; private static float preview; private static HandStyle hand;
  WorldPoseSize(){super(new Gson(),"workshop_third_scale");}
  protected void apply(Map<ResourceLocation,JsonElement> defs,ResourceManager rm,ProfilerFiller p){
    scales.clear();defs.forEach((k,v)->{
      try{float s=v.getAsJsonObject().get("scale").getAsFloat();if(s>=.5f&&s<=2)scales.put(k,s);}
      catch(RuntimeException e){com.mojang.logging.LogUtils.getLogger().warn("Invalid third-person scale for {}",k);}
    });
  }
  public static void preview(ItemStack stack,float scale,HandStyle style,Runnable draw){
    var old=trial;var prev=preview;var held=hand;
    try{trial=stack;preview=scale;hand=style;draw.run();}
    finally{trial=old;preview=prev;hand=held;}
  }
  public static float originalScale(ItemStack stack){return scales.getOrDefault(BuiltInRegistries.ITEM.getKey(stack.getItem()),1f);}
  public static float scale(ItemStack stack){if(trial==stack)return preview;var id=BuiltInRegistries.ITEM.getKey(stack.getItem());return NativePoseLayers.scale(id,scales.getOrDefault(id,1f));}
  static boolean single(ItemStack stack,boolean value){if(stack==trial&&hand!=null)return hand==HandStyle.AUTO?value:hand==HandStyle.SINGLE;return NativePoseLayers.single(BuiltInRegistries.ITEM.getKey(stack.getItem()),value);}
}
