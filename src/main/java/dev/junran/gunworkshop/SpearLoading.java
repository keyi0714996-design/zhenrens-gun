package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class SpearLoading {
    public static final TagKey<Item> SINGLE_SHAFT = TagKey.create(Registries.ITEM,
        ResourceLocation.parse("junran_gun_workshop:single_shaft"));

    static int arrowIndex(ItemStack bow,ItemStack arrow){
        if(arrow.isEmpty()||!dev.junran.projectiles.BowShaftRules.bocek(bow))return -1;
        var all=GunData.from(bow).get(GunProp.AMMO_CONSUMER);
        for(int i=0;i<all.size();i++)if(all.get(i).isAmmoItem(arrow))return i;
        return -1;
    }
    static int selectedArrow(net.minecraft.world.entity.player.Player player){
        return arrowIndex(player.getOffhandItem(),player.getMainHandItem());
    }
    /** Observe vanilla hotbar changes on the server. A stack count change is not another selection. */
    private record Pick(int slot,Item item,java.lang.ref.WeakReference<ItemStack> bow){}
    private static final java.util.WeakHashMap<ServerPlayer,Pick> picks=new java.util.WeakHashMap<>();
    static void quickSelect(ServerPlayer player){
        var bow=player.getOffhandItem();var arrow=player.getMainHandItem();
        if(!player.isAlive()||player.isSpectator()||!dev.junran.projectiles.BowShaftRules.bocek(bow)||arrow.isEmpty()){
            picks.remove(player);return;
        }
        int slot=player.getInventory().selected;var prev=picks.get(player);
        if(prev!=null&&prev.slot==slot&&prev.item==arrow.getItem()&&prev.bow.get()==bow)return;
        if(player.containerMenu!=player.inventoryMenu||player.isUsingItem())return;
        int index=selectedArrow(player);
        if(index<0){picks.remove(player);return;}
        var gun=GunData.from(bow);
        if(gun.reloading()||gun.reload.time()>0)return;
        picks.put(player,new Pick(slot,arrow.getItem(),new java.lang.ref.WeakReference<>(bow)));
        if(gun.selectedAmmoType.get()!=index){
            if(player.isCreative())gun.ammo.set(0);
            gun.changeAmmoConsumer(index,player);
        }
        if(gun.ammo.get()==0&&!gun.reloading())gun.startReload();
        gun.save();
    }

    /** The explicit reload key may select the shaft held in the other hand. */
    public static void selectOffhand(ServerPlayer player) {
        ItemStack weapon = player.getMainHandItem();
        ItemStack shaft = player.getOffhandItem();
        if (shaft.isEmpty() || !(weapon.is(SINGLE_SHAFT) || dev.junran.projectiles.BowShaftRules.bocek(weapon))) return;
        var data = GunData.from(weapon);
        if (data.reloading()) return;
        var types = data.get(GunProp.AMMO_CONSUMER);
        for (int index = 0; index < types.size(); index++) {
            if (!types.get(index).isAmmoItem(shaft)) continue;
            if (index == data.selectedAmmoType.get()) return;
            // Survival refunds the chambered shaft in its original type via SBW.
            // Creative skips that refund, but still needs to run the loading animation.
            if (player.isCreative()) data.ammo.set(0);
            data.changeAmmoConsumer(index, player);
            return;
        }
    }

    private SpearLoading() {}
}
