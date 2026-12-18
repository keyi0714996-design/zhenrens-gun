package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import dev.junran.forge.CustomData;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;

/** The native magazine stores the rounds. The stack records its one-time issue and spent state. */
public final class SealedMagazine {
    private static final TagKey<Item> SEALED=TagKey.create(Registries.ITEM,new ResourceLocation("junran_gun_workshop","sealed_magazines"));
    private static final String STATE="workshop_sealed_state";
    public static final int LOADED=1,SPENT=2,GROUND_TICKS=20*60*6;
    public static int state(ItemStack stack){
        var data=dev.junran.forge.CustomData.get(stack);
        return data==null?0:data.getUnsafe().getInt(STATE);
    }
    private static void setState(ItemStack stack,int state){
        CustomData.update(stack,tag->tag.putInt(STATE,state));
    }
    private static final String RELEASE="workshop_toss_at",HAND="workshop_toss_hand";
    public static final int RELEASE_TICKS=6;
    public static long releaseAt(ItemStack stack){
        var data=dev.junran.forge.CustomData.get(stack);
        return data==null?0:data.getUnsafe().getLong(RELEASE);
    }
    private static void finish(ItemStack empty){
        CustomData.update(empty,t->{t.putInt(STATE,SPENT);t.remove(RELEASE);t.remove(HAND);});
    }
    private static boolean replaceDrop(ItemEntity item){
        var stack=item.getItem();
        if(!stack.is(SEALED) || state(stack)!=SPENT && releaseAt(stack)==0)return false;
        if(releaseAt(stack)>0)finish(stack);
        return item.level().addFreshEntity(SpentGun.fromDrop(item));
    }
    public static void register(){
        MinecraftForge.EVENT_BUS.addListener((EntityJoinLevelEvent e)->{
            if(!e.getLevel().isClientSide && e.getEntity() instanceof ItemEntity item && replaceDrop(item))e.setCanceled(true);
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerTickEvent e)->{if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
            if(!(e.player instanceof ServerPlayer p))return;
            var inventory=p.getInventory();
            for(int slot=0;slot<inventory.getContainerSize();slot++){
                var stack=inventory.getItem(slot);
                if(!stack.is(SEALED))continue;
                var gun=GunData.from(stack);
                int state=state(stack);
                if(state==0){
                    if(gun.ammo.get()<=0)gun.ammo.set(gun.get(GunProp.MAGAZINE));
                    setState(stack,LOADED);
                } else if(state==SPENT){
                    if(gun.ammo.get()!=0)gun.ammo.set(0);
                } else if(gun.ammo.get()<=0 && !p.isSpectator()){
                    long now=p.level().getGameTime(),release=releaseAt(stack);
                    if(release==0){
                        if(stack!=p.getMainHandItem() && stack!=p.getOffhandItem()){finish(stack);continue;}
                        int hand=SpentGun.handSign(p,stack==p.getOffhandItem());
                        CustomData.update(stack,t->{t.putLong(RELEASE,now+RELEASE_TICKS);t.putInt(HAND,hand);});
                        continue;
                    }
                    if(release>now && release-now<=RELEASE_TICKS)continue;
                    var empty=stack.copy();finish(empty);
                    var drop=SpentGun.toss(p,empty,dev.junran.forge.CustomData.get(stack).getUnsafe().getInt(HAND));
                    if(p.level().addFreshEntity(drop))inventory.setItem(slot,ItemStack.EMPTY);
                }
            }
        });
    }
}
