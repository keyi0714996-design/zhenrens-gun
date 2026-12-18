package dev.junran.gunworkshop;
import com.atsuishio.superbwarfare.data.gun.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
/** Single source for the catalog and detachable-feed eligibility. */
public enum FeedKind {
    FUEL,DISPOSABLE,REVOLVER,PER_ROUND,ENERGY,BACKPACK,BOX,OTHER;
    private static final TagKey<Item> SEALED=TagKey.create(Registries.ITEM,ResourceLocation.parse("junran_gun_workshop:sealed_magazines"));
    public static FeedKind of(GunData g){
        if(CrematorPack.isGun(g.stack))return FUEL;
        if(g.stack.is(SEALED))return DISPOSABLE;
        if(g.get(GunProp.GUN_TYPE)==GunType.MELEE)return OTHER;
        if(g.useBackpackAmmo())return g.selectedAmmoConsumer()==null||RevolverCylinder.model(g.selectedAmmoConsumer()).isEmpty()?OTHER:BACKPACK;
        if(g.stack.is(RoundLoading.REVOLVERS))return REVOLVER;
        if(g.stack.is(SpearLoading.SINGLE_SHAFT)||g.get(GunProp.RELOAD_TYPES).contains(ReloadType.ITERATIVE))return PER_ROUND;
        if(g.isEnergyMagazine())return ENERGY;
        
        if(g.get(GunProp.RELOAD_TYPES).contains(ReloadType.MAGAZINE)&&BoxMagazine.INDEXED.contains(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(g.stack.getItem()).toString())&&g.get(GunProp.MAGAZINE)>0&&!RevolverCylinder.model(g.selectedAmmoConsumer()).isEmpty())return BOX;
        return g.get(GunProp.MAGAZINE)>0?PER_ROUND:OTHER;
    }
}
