package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.data.gun.ActiveGun;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import dev.isxander.yacl3.api.*;
import dev.isxander.yacl3.api.controller.IntegerSliderControllerBuilder;
import dev.junran.gunworkshop.*;
import dev.junran.gunworkshop.PointingTuning.Values;
import dev.junran.gunworkshop.bridge.PackBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.*;

/** Built on demand, so a large collection does not slow down opening the main settings. */
final class PointingSettings {
    private static Component text(String name,Object... args){
        return Component.translatable("junran_gun_workshop.panel.tuning."+name,args);
    }
    private enum Field {
        TURN, HORIZONTAL, VERTICAL;
        int read(Values v){
            return switch(this){case TURN->v.turn();case HORIZONTAL->v.horizontal();case VERTICAL->v.vertical();};
        }
        void write(String key,int number){
            var v=PointingTuning.get(key);
            PointingTuning.set(key,new Values(this==TURN?number:v.turn(),this==HORIZONTAL?number:v.horizontal(),
                    this==VERTICAL?number:v.vertical()));
        }
        Option<Integer> option(String key,String label,String detail){
            var name=label+" · "+text(name()).getString();
            return Option.<Integer>createBuilder().name(Component.literal(name))
                    .description(OptionDescription.of(Component.literal(detail+"\n"),text(this==TURN?"speedHelp":"boundsHelp")))
                    .binding(this==TURN?100:0,()->read(PointingTuning.get(key)),v->write(key,v))
                    .controller(o->IntegerSliderControllerBuilder.create(o).range(this==TURN?15:0,this==TURN?200:this==HORIZONTAL?30:25)
                            .step(this==TURN?5:1).formatValue(v->this==TURN?Component.literal(v+"%"):
                                    v==0?text("inherit"):Component.literal(v+"°"))).build();
        }
    }
    private static String title(GunHandling type){
        return Component.translatable("junran_gun_workshop.handling."+type.name().toLowerCase(Locale.ROOT)).getString();
    }
    private static String base(PointingMotion.Profile p){
        return text("base",p.horizontal(),p.vertical()).getString();
    }
    private record Entry(String key,String name,String detail){}
    private static Option<GripTuning.Style> grip(Entry e,boolean stocked){
        return Option.<GripTuning.Style>createBuilder()
                .name(Component.literal(e.name+" · "+text(stocked?"stocked":"basic").getString()))
                .description(OptionDescription.of(Component.literal(e.key+"\n"),text(stocked?"stockHelp":"gripHelp")))
                .binding(GripTuning.Style.AUTO,()->{
                    var v=GripTuning.get(e.key);
                    return stocked?v.stocked():v.base();
                },v->GripTuning.set(e.key,stocked,v))
                .controller(o->dev.isxander.yacl3.api.controller.EnumControllerBuilder.create(o)
                        .enumClass(GripTuning.Style.class).formatValue(v->text("grip."+v.name()))).build();
    }
    static Screen open(Screen parent){
        var byItem=ConfigCategory.createBuilder().name(text("items"));
        var byFamily=ConfigCategory.createBuilder().name(text("families"));
        var byGrip=ConfigCategory.createBuilder().name(text("grips"));
        var mc=Minecraft.getInstance();
        var held=mc.player==null?ItemStack.EMPTY:ActiveGun.stackOf(mc.player);
        var sections=new TreeMap<String,List<Entry>>();
        for(var item:BuiltInRegistries.ITEM){
            if(!(item instanceof GunItem))continue;
            var stack=item.getDefaultInstance();
            if(mc.level!=null&&GunData.from(stack).meleeOnly())continue;
            var id=BuiltInRegistries.ITEM.getKey(item);
            String pack=PackBridge.pack(stack);
            String source=pack!=null?PackBridge.label(pack):id.getNamespace().equals("superbwarfare")?
                    text("native").getString():id.getNamespace();
            String label=stack.getHoverName().getString();
            String detail=id.toString();
            if(mc.level!=null)detail+="\n"+title(GunHandling.worldFamily(stack))+" · "+base(PointingReticle.profile(stack));
            sections.computeIfAbsent(held.is(item)?"":source,k->new ArrayList<>()).add(new Entry(id.toString(),label,detail));
        }
        sections.forEach((pack,entries)->{
            var group=OptionGroup.createBuilder().name(pack.isEmpty()?text("held"):Component.literal(pack+" ("+entries.size()+")"))
                    .collapsed(!pack.isEmpty());
            entries.sort(Comparator.comparing(Entry::name).thenComparing(Entry::key));
            for(var entry:entries)for(var field:Field.values())group.option(field.option(entry.key,entry.name,entry.detail));
            byItem.group(group.build());
            var grips=OptionGroup.createBuilder().name(pack.isEmpty()?text("held"):Component.literal(pack+" ("+entries.size()+")"))
                    .collapsed(!pack.isEmpty());
            for(var entry:entries)grips.option(grip(entry,false)).option(grip(entry,true));
            byGrip.group(grips.build());
        });
        var limits=OptionGroup.createBuilder().name(text("defaultBounds")).collapsed(false);
        for(var type:GunHandling.values()){
            var key=PointingTuning.family(type);
            var defaults=base(PointingReticle.template(type));
            limits.option(Field.HORIZONTAL.option(key,title(type),defaults));
            limits.option(Field.VERTICAL.option(key,title(type),defaults));
        }
        byFamily.group(limits.build());
        return YetAnotherConfigLib.createBuilder().title(text("title")).category(byItem.build()).category(byFamily.build())
                .category(byGrip.build()).save(WorkshopOptions.GRIPS::save).build().generateScreen(parent);
    }
}
