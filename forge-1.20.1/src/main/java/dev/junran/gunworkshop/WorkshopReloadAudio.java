package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.GunData;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;
import java.util.WeakHashMap;

final class WorkshopReloadAudio {
    private static final TagKey<Item> TAG=TagKey.create(Registries.ITEM,new ResourceLocation("junran_gun_workshop","reload_audio"));
    private static final WeakHashMap<ServerPlayer,ItemStack> active=new WeakHashMap<>();
    static void register(){
        MinecraftForge.EVENT_BUS.addListener((PlayerTickEvent event)->{if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
            if(!(event.player instanceof ServerPlayer p))return;
            var stack=p.getMainHandItem();
            if(!stack.is(TAG) || !GunData.from(stack).reloading()){active.remove(p);return;}
            if(active.put(p,stack)==stack)return;
            var gun=GunData.from(stack);
            var info=gun.getDefault().getSoundInfo();
            var cue=gun.ammo.get()==0?info.getReloadEmpty():info.getReloadNormal();
            if(cue!=null)p.level().playSound(null,p.getX(),p.getY(),p.getZ(),cue,SoundSource.PLAYERS,1f,1f);
        });
    }
}
