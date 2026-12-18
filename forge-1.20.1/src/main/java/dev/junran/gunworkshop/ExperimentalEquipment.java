package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.init.ModRarities;
import com.atsuishio.superbwarfare.init.ModTabs;
import com.atsuishio.superbwarfare.item.attachment.BasicAttachmentItem;
import com.atsuishio.superbwarfare.item.gun.GeoGunItem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;

/** Preserve saved stack IDs when replacing the old standalone test pack. */
final class ExperimentalEquipment {
    private static final String ID="junran_hd2";
    private ExperimentalEquipment(){}
    static void register(IEventBus bus){
        if(ModList.get().isLoaded(ID))return;
        var items=DeferredRegister.create(net.minecraftforge.registries.ForgeRegistries.ITEMS,ID);
        var guns=List.of(
                items.register("s11",()->gun(Rarity.EPIC)),
                items.register("cremator",()->gun(ModRarities.LEGENDARY)),
                items.register("mgx42",()->gun(Rarity.COMMON)));
        var attachments=List.of(
                items.register("s11_optic",()->new BasicAttachmentItem(ID+":s11_optic")),
                items.register("s11_reel",()->new BasicAttachmentItem(ID+":s11_reel")));
        var ammo=new ArrayList<RegistryObject<Item>>();
        for(var name:List.of("s11_ammo","s11_smoke_ammo","s11_impact_ammo","s11_delayed_ammo","s11_tether_ammo","s11_plain_ammo"))
            ammo.add(items.register(name,()->new Item(new Item.Properties())));
        items.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e)->{
            var tab=e.getTabKey();
            if(tab.equals(ModTabs.GUN_TAB.getKey()))guns.forEach(i->e.accept(i));
            if(tab.equals(ModTabs.ATTACHMENT_TAB.getKey()))attachments.forEach(i->e.accept(i));
            if(tab.equals(ModTabs.AMMO_TAB.getKey())||tab.location().toString().equals("superbwarfare:item"))
                ammo.forEach(i->e.accept(i));
        });
    }
    private static GeoGunItem gun(Rarity rarity){
        return new GeoGunItem(new Item.Properties().stacksTo(1).rarity(rarity));
    }
}
