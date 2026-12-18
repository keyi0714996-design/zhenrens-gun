package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.data.attachment.AttachmentDefinition;
import com.atsuishio.superbwarfare.init.ModTabs;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import com.atsuishio.superbwarfare.item.misc.PerkItem;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

public record CreativeGrade(String id, int order) {
    public static final Comparator<CreativeGrade> ORDER=Comparator.comparingInt(CreativeGrade::order).thenComparing(CreativeGrade::id);
    private static final List<String> RESEARCH_ORDER=List.of("common","uncommon","rare","epic","legendary");
    private static final CreativeGrade UNGRADED=new CreativeGrade("ungraded",Integer.MAX_VALUE);

    public static List<CreativeGrade> of(CreativeModeTab tab, ItemStack stack){
        if(tab==ModTabs.GUN_TAB.get() && stack.getItem() instanceof GunItem){
            var rarity=stack.getRarity();
            return List.of(new CreativeGrade(rarity.name().toLowerCase(java.util.Locale.ROOT),rarity.ordinal()));
        }
        if(tab==ModTabs.ATTACHMENT_TAB.get()){
            var definition=AttachmentDefinition.from(BuiltInRegistries.ITEM.getKey(stack.getItem()));
            if(definition!=null)return List.of(new CreativeGrade("level."+definition.getLevel(),definition.getLevel()));
        }
        if(tab==ModTabs.PERK_TAB.get() && stack.getItem() instanceof PerkItem){
            var grades=stack.getTags().map(tag->tag.location())
                    .filter(id->id.getNamespace().equals("superbwarfare") && id.getPath().startsWith("perk/researchable/"))
                    .map(id->id.getPath().split("/")).filter(parts->parts.length==4)
                    .map(parts->parts[3]).distinct().map(name->{
                        int index=RESEARCH_ORDER.indexOf(name);
                        return new CreativeGrade(name,index<0?100:index);
                    }).toList();
            return grades.isEmpty()?List.of(UNGRADED):grades;
        }
        return List.of();
    }

    public Component label(){
        if(id.startsWith("level."))return Component.translatable("junran_gun_workshop.grade.level",order);
        String local="junran_gun_workshop.grade."+id;
        if(I18n.exists(local))return Component.translatable(local);
        String nativeKey="rarity."+id.replace(':','_');
        return I18n.exists(nativeKey)?Component.translatable(nativeKey):Component.literal(id);
    }

    public static ItemStack representative(String namespace){
        var guns=ModTabs.GUN_TAB.get();
        for(var stack:guns.getDisplayItems()){
            if(stack.getItem() instanceof GunItem && BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(namespace))return stack;
        }
        return guns.getIconItem();
    }
}
