package dev.junran.projectiles;

import com.atsuishio.superbwarfare.data.SingleOrList;
import com.atsuishio.superbwarfare.data.gun.AmmoConsumer;
import java.util.ArrayList;
import java.util.List;
import kotlinx.serialization.json.Json;
import kotlinx.serialization.json.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.registries.DeferredRegister;

/** Additive consumers keep existing slots and other packs' definitions intact. */
public final class BowAmmoTypes {
    private static final String[] NAMES={null,null,"spectral_arrow","weighted_arrow","impact_arrow","tether_arrow","smoke_arrow","mist_arrow","delayed_arrow"};
    private static final DeferredRegister<net.minecraft.world.item.Item> ITEMS=DeferredRegister.create(net.minecraftforge.registries.ForgeRegistries.ITEMS,WorkshopProjectiles.ID);
    private static final List<net.minecraftforge.registries.RegistryObject<Item>> EXTRAS=
            java.util.Arrays.stream(NAMES).skip(3).map(name->ITEMS.register(name,()->new Item(new Item.Properties()))).toList();
    public static String name(int style){return style>=2&&style<NAMES.length?NAMES[style]:null;}
    public static boolean utility(ResourceLocation id){
        return id!=null&&WorkshopProjectiles.ID.equals(id.getNamespace())&&java.util.Arrays.asList(NAMES).indexOf(id.getPath())>=5;
    }
    private BowAmmoTypes(){}

    static void register(IEventBus bus){
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e)->{
            if(e.getTabKey().equals(com.atsuishio.superbwarfare.init.ModTabs.AMMO_TAB.getKey())){
                EXTRAS.forEach(item->e.accept(item));
            }
        });
    }
    private static AmmoConsumer type(String id,String icon,String props){
        return new AmmoConsumer(new SingleOrList<>(id),"Default",null,new SingleOrList<>(),
                (JsonObject)Json.Default.parseToJsonElement(props),icon,true);
    }
    private static final class Extra {
        static final List<AmmoConsumer> ALL=java.util.stream.IntStream.range(2,NAMES.length).mapToObj(i->{
            var id=(i==2?"minecraft:":"junran_projectiles:")+NAMES[i];
            String props=switch(i){
                case 4->"{\"ExplosionDamage\":12,\"ExplosionRadius\":1.5,\"ExplosionDestroy\":false}";
                case 5,6,7,8->"{\"Projectile\":{\"Type\":\"junran_projectiles:spear\",\"Data\":{\"Ammo\":\""+id+"\",\"Owner\":\"@sbw:owner\"}},\"Damage\":0,\"ProjectileAmount\":1}";
                default->"{}";
            };
            return type(id,"junran_projectiles:textures/item/"+NAMES[i]+".png",props);
        }).toList();
    }
    static List<AmmoConsumer> append(List<AmmoConsumer> original){
        var result=new ArrayList<>(original);
        for(var candidate:Extra.ALL)if(original.stream().noneMatch(c->c.isAmmoItem(candidate.stack()))) result.add(candidate);
        return List.copyOf(result);
    }

    record Profile(byte style,double speedScale,double gravity,double drag,int durability,boolean recover) {}
    public static byte style(ItemStack ammo){
        if(ammo.is(net.minecraft.world.item.Items.SPECTRAL_ARROW))return 2;
        var id=BuiltInRegistries.ITEM.getKey(ammo.getItem());
        if(WorkshopProjectiles.ID.equals(id.getNamespace()))for(byte i=3;i<NAMES.length;i++)if(NAMES[i].equals(id.getPath()))return i;
        return 0;
    }
    static Profile profile(ItemStack ammo,boolean shatter){
        if(shatter)return new Profile((byte)1,.225,.148,.98,0,false);
        var id=BuiltInRegistries.ITEM.getKey(ammo.getItem());
        byte style=style(ammo);
        var base=switch(style){
            case 2->new Profile(style,.225,.082,.989,5,true);
            case 3->new Profile(style,.210,.141,.989,7,true);
            case 4->new Profile(style,.200,.186,.975,0,false);
            default->new Profile(style,.225,.110,.989,5,true);
        };
        return ArrowTuning.resolve(id,base);
    }
}
