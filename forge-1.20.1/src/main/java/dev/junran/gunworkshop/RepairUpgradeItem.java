package dev.junran.gunworkshop;

import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;

/** Hold the repair gun in the offhand and right-click a fitting; no new tool or upgrade screen. */
public final class RepairUpgradeItem extends Item {
    private final RepairToolUpgrades.Kind kind;
    public RepairUpgradeItem(RepairToolUpgrades.Kind kind){super(new Properties());this.kind=kind;}
    @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand){
        var fitting=player.getItemInHand(hand);
        if(!net.minecraftforge.fml.ModList.get().isLoaded("superbwarfare"))return InteractionResultHolder.pass(fitting);
        if(hand!=InteractionHand.MAIN_HAND)return InteractionResultHolder.pass(fitting);
        var tool=player.getOffhandItem();var preview=RepairToolUpgrades.preview(tool,kind);
        if(!preview.allowed()){
            if(!level.isClientSide)player.displayClientMessage(Component.literal(preview.reason()),true);
            return InteractionResultHolder.fail(fitting);
        }
        if(!level.isClientSide){
            var installed=RepairToolUpgrades.install(tool,kind);
            if(!installed.allowed())return InteractionResultHolder.fail(fitting);
            if(!player.getAbilities().instabuild)fitting.shrink(1);
            player.getInventory().setChanged();
            player.displayClientMessage(Component.literal((kind==RepairToolUpgrades.Kind.BATTERY?"电容":"耐热")+"升级 · "+installed.level()+" / 3"),true);
        }
        return InteractionResultHolder.sidedSuccess(fitting,level.isClientSide);
    }
    @Override public void appendHoverText(ItemStack stack,net.minecraft.world.level.Level context,java.util.List<Component> lines,TooltipFlag flag){
        lines.add(Component.literal("副手持卓越维修枪，主手持本件右键安装；最多三级"));
        lines.add(Component.literal(kind==RepairToolUpgrades.Kind.BATTERY?"容量依次为原容量的 2 / 4 / 8 倍；安装不补充电量":"耐热依次为原来的 2 / 3 / 4 倍；不改变焊接进度速度"));
    }
}
