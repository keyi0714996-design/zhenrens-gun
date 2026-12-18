package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.data.attachment.AttachmentDefinition;
import com.atsuishio.superbwarfare.data.gun.*;
import com.atsuishio.superbwarfare.item.ammo.AmmoSupplierItem;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import com.atsuishio.superbwarfare.item.misc.PerkItem;
import dev.junran.gunworkshop.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import java.util.*;

public final class CatalogIndex {
    public enum Axis {PACK,KIND,GRADE,AMMO,FITS,SLOT,HAND,DAMAGE,RELOAD}
    public static final String OTHER="other";
    private static final String PREFIX="junran.catalog.";
    public static String axis(Axis a){return PREFIX+"axis."+a.name().toLowerCase(Locale.ROOT);}
    public static net.minecraft.network.chat.MutableComponent text(String k){return Component.translatable(PREFIX+k);}
    public static Component label(Axis a,String v){
        if(v.equals(OTHER))return text(OTHER);
        if((a==Axis.AMMO||a==Axis.FITS)&&v.contains(":"))return BuiltInRegistries.ITEM.get(ResourceLocation.parse(v)).getDescription();
        if(a==Axis.PACK && v.startsWith("sbw_tacz/"))return Component.literal(dev.junran.gunworkshop.bridge.PackBridge.label(v.substring(9)));
        if(a==Axis.PACK && net.minecraft.client.resources.language.I18n.exists("junran_gun_workshop.pack."+v))return Component.translatable("junran_gun_workshop.pack."+v);
        if(a==Axis.PACK)return net.neoforged.fml.ModList.get().getModContainerById(v).map(x->Component.literal(x.getModInfo().getDisplayName())).orElse(Component.literal(v));
        if(a==Axis.GRADE)return new CreativeGrade(v,v.startsWith("level.")?Integer.parseInt(v.substring(6)):0).label();
        if(a==Axis.SLOT&&v.startsWith("curio."))return Component.translatableWithFallback("curios.identifier."+v.substring(6),v.substring(6));
        if(a==Axis.SLOT&&v.startsWith("mount."))return Component.translatableWithFallback("attachment.superbwarfare.slot."+v.substring(6),v.substring(6));
        return text(v);
    }
    private static String id(ItemStack s){return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();}
    private static final EnumSet<Axis> ALL=EnumSet.allOf(Axis.class);
    public record Entry(EnumMap<Axis,Set<String>> values){
        public Set<String> get(Axis a){return values.get(a);}
    }
    public static Entry read(CreativeModeTab tab,ItemStack s,String pack,Map<Item,Set<String>> ammoUsers){
        var m=new EnumMap<Axis,Set<String>>(Axis.class);for(var a:ALL)m.put(a,new LinkedHashSet<>());
        m.get(Axis.PACK).add(pack);var kind=m.get(Axis.KIND);var ammo=m.get(Axis.AMMO);var slot=m.get(Axis.SLOT);var damage=m.get(Axis.DAMAGE);var reload=m.get(Axis.RELOAD);
        var it=s.getItem();var rl=BuiltInRegistries.ITEM.getKey(it);
        s.getTags().map(t->t.location()).forEach(t->{
            if(t.getNamespace().equals("curios")&&!t.getPath().contains("/"))slot.add("curio."+t.getPath());
            if(t.getNamespace().equals("junran_gun_workshop")&&t.getPath().startsWith("catalog/damage/"))damage.add(t.getPath().substring(15));
        });
        if(it instanceof GunItem){
            m.get(Axis.FITS).add(id(s));
            var g=GunData.from(s);var t=g.get(GunProp.GUN_TYPE);if(t!=null)kind.add("gun."+t.name().toLowerCase(Locale.ROOT));
            boolean one=GunHandling.canHoldOneHanded(s)||GunHandling.classify(s)==GunHandling.SIDEARM;
            m.get(Axis.HAND).add(one?"onehand":"twohand");
            var feed=FeedKind.of(g);
            if(feed==FeedKind.FUEL)ammo.add("junran_hd2:cremator_pack");
            else if(feed!=FeedKind.DISPOSABLE)for(var c:g.get(GunProp.AMMO_CONSUMER)){
                var round=RevolverCylinder.model(c);if(!round.isEmpty()){ammo.add(id(round));round.getTags().map(k->k.location()).filter(k->k.getNamespace().equals("junran_gun_workshop")&&k.getPath().startsWith("catalog/damage/")).forEach(k->damage.add(k.getPath().substring(15)));}
            }
            switch(feed){case FUEL,BACKPACK->reload.add("backpack");case BOX->reload.add("box");case REVOLVER,PER_ROUND,ENERGY->reload.add("direct_reload");default->{}}
            if(g.get(GunProp.EXPLOSION_DAMAGE)>0)damage.add("explosive");
            if(g.get(GunProp.DAMAGE)>0&&damage.isEmpty()&&t!=GunType.SPECIAL&&t!=GunType.MELEE)damage.add("direct");
        }else if(it instanceof BoxMagazine){kind.add("mag");if(!BoxMagazine.weapon(s).isEmpty())m.get(Axis.FITS).add(BoxMagazine.weapon(s));if(!BoxMagazine.ammo(s).isEmpty())ammo.add(BoxMagazine.ammo(s));reload.add("box");}
        else if(it instanceof CrematorPack){kind.add("accessory");ammo.add(id(s));m.get(Axis.FITS).add(CrematorPack.GUN.toString());reload.add("backpack");}
        else if(it instanceof AmmoStrip){kind.add("strip");reload.add("direct_reload");BuiltInRegistries.ITEM.getTag(RevolverCylinder.FAMILY).ifPresent(items->items.forEach(h->ammo.add(BuiltInRegistries.ITEM.getKey(h.value()).toString())));BuiltInRegistries.ITEM.getTag(RoundLoading.REVOLVERS).ifPresent(items->items.forEach(h->m.get(Axis.FITS).add(BuiltInRegistries.ITEM.getKey(h.value()).toString())));}
        else if(it instanceof AmmoSupplierItem supply){kind.add(supply.getAmmoToAdd()>1?"ammo_box":"loose");if(supply.getAmmoToAdd()==1)reload.add("direct_reload");var base=supply.getType().getItemStack(1);if(!base.isEmpty())ammo.add(id(base));}
        else if(ammoUsers.containsKey(it)){kind.add("loose");reload.add("direct_reload");ammo.add(id(s));}
        else if(AttachmentDefinition.from(rl)!=null){kind.add("attachment");for(var mount:AttachmentDefinition.from(rl).getAcceptedSlots())slot.add("mount."+mount.getAttachmentName().toLowerCase(Locale.ROOT));}
        else if(it instanceof PerkItem)kind.add("perk");
        else if(it instanceof ArmorItem armor){kind.add("armor");slot.add("wear."+armor.getEquipmentSlot().getName());}
        else if(!slot.isEmpty()&&!(it instanceof ShieldItem)&&!BallisticShields.isShield(s))kind.add("accessory");
        else if(it instanceof ShieldItem||BallisticShields.isShield(s)){kind.add("shield");m.get(Axis.HAND).add("onehand");}
        else if(it instanceof com.atsuishio.superbwarfare.item.container.ContainerBlockItem)kind.add("container");
        else if(s.has(net.minecraft.core.component.DataComponents.FOOD))kind.add("food");
        else if(it instanceof PotionItem)kind.add("potion");
        else if(it instanceof BlockItem)kind.add("block");
        else if(s.getTags().anyMatch(k->k.location().getNamespace().equals("c") && Set.of("ingots","nuggets","gems","plates","dusts","rods","raw_materials").contains(k.location().getPath().split("/")[0])))kind.add("material");
        else if(it instanceof DiggerItem||it instanceof SwordItem)kind.add("tool");
        if(kind.isEmpty()&&rl.getNamespace().equals("superbwarfare")&&Set.of("type_88_cluster_grenades","m18_smoke_grenade","m84_stun_grenade","rgo_grenade","decoy_grenade","hand_grenade").contains(rl.getPath()))kind.add("throwable");
        if(kind.contains("ammo_box")||kind.contains("loose"))for(var a:ammo){var base=BuiltInRegistries.ITEM.get(ResourceLocation.parse(a));m.get(Axis.FITS).addAll(ammoUsers.getOrDefault(base,Set.of()));}
        var grade=CreativeGrade.of(tab,s);for(var v:grade)m.get(Axis.GRADE).add(v.id().equals("ungraded")?OTHER:v.id());
        if(m.get(Axis.GRADE).isEmpty())m.get(Axis.GRADE).add(s.getRarity().getSerializedName());
        for(var keys:m.values())if(keys.isEmpty())keys.add(OTHER);
        return new Entry(m);
    }
    public static Map<Item,Set<String>> ammoUsers(){
        var out=new HashMap<Item,Set<String>>();
        for(var s:com.atsuishio.superbwarfare.init.ModTabs.getGUN_TAB().get().getDisplayItems())if(s.getItem() instanceof GunItem && FeedKind.of(GunData.from(s))!=FeedKind.FUEL && FeedKind.of(GunData.from(s))!=FeedKind.DISPOSABLE)
            for(var c:GunData.from(s).get(GunProp.AMMO_CONSUMER)){var round=RevolverCylinder.model(c);if(!round.isEmpty())out.computeIfAbsent(round.getItem(),k->new HashSet<>()).add(id(s));}
        return out;
    }
}
