package dev.junran.gunworkshop.mixin;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import net.minecraft.world.item.ItemStack;import dev.junran.gunworkshop.DualPistols;
import com.atsuishio.superbwarfare.data.gun.*;
@Mixin(value=com.atsuishio.superbwarfare.network.message.send.EditMessage.class,remap=false) abstract class DualEditModeMixin {
 @Redirect(method="handler",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/gun/ActiveGun;dataOf(Lnet/minecraft/world/entity/player/Player;)Lcom/atsuishio/superbwarfare/data/gun/GunData;")) private GunData workshop$rightMode(net.minecraft.world.entity.player.Player p){return DualPistols.paired(p)?GunData.from(DualPistols.edit(p)):ActiveGun.dataOf(p);}
}