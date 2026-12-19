package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.data.gun.*;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import dev.junran.gunworkshop.*;
import dev.junran.gunworkshop.bridge.PackBridge;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/** Current load, not the item default. The same server-synced values drive the impact editor. */
public final class ImpactTooltip {
    private ImpactTooltip() {}
    public static void append(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event){
        var stack=event.getItemStack();var player=event.getEntity();
        if(player==null||!(stack.getItem() instanceof GunItem))return;
        var lines=event.getToolTip();
        if(PackBridge.laser(stack)!=null){
            lines.add(Component.translatable("junran.link.laserImpact").withStyle(ChatFormatting.AQUA));
            return;
        }
        var data=GunData.from(stack);
        if(data.get(GunProp.GUN_TYPE)==GunType.MELEE)return;
        var consumers=data.get(GunProp.AMMO_CONSUMER);int selected=data.selectedAmmoType.get();
        String gun=HoleRules.gun(stack);
        String ammo=selected>=0&&selected<consumers.size()?HoleRules.key(gun,consumers.get(selected),selected):"";
        var values=player.getPersistentData().getCompound("JunranImpactRules");
        double scale=HoleRules.scale(values,"",gun,ammo,true);
        var stats=HoleRules.profile(values,gun,ammo,scale>0?scale:1,data.get(GunProp.DAMAGE),data.get(GunProp.VELOCITY));
        boolean manual=values.contains(gun)||values.contains(ammo);
        for(var f:ImpactProfile.Field.values())manual|=HoleRules.setting(values,f,ammo)>0||HoleRules.setting(values,f,gun)>0;
        String source=manual?"manualValue":ImpactProfile.preset(gun,ammo)==null?"autoValue":"presetValue";
        var heading=Component.translatable("junran.link.impact").withStyle(ChatFormatting.DARK_AQUA)
                .append(Component.literal(" · ").append(Component.translatable("junran.link."+source)).withStyle(ChatFormatting.GRAY));
        if(scale==0)
            heading.append(Component.translatable("junran.link.impactInactive").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(heading);
        for(var f:ImpactProfile.Field.values())lines.add(Component.translatable("junran.link."+f.id).withStyle(ChatFormatting.GRAY)
                .append(Component.literal("  "+f.get(stats)+(f==ImpactProfile.Field.DESTRUCTION?"%":"")).withStyle(ChatFormatting.WHITE)));
        if(scale>0&&stats.bodyExits()>0&&HoleRules.enabled(values,HoleRules.BODIES))
            lines.add(Component.translatable("junran.link.bodyLimits",stats.bodyExits(),stats.armorLimit()).withStyle(ChatFormatting.GRAY));
        if((player.getPersistentData().getInt("JunranHoleUi")&4)==0)
            lines.add(Component.translatable("junran.link.coverOff").withStyle(ChatFormatting.DARK_GRAY));
    }
}
