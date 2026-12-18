package dev.junran.gunworkshop.mixin;
import com.atsuishio.superbwarfare.client.overlay.*;
import com.atsuishio.superbwarfare.client.overlay.ammo.AmmoBarHud;
import com.atsuishio.superbwarfare.data.gun.*;
import dev.junran.gunworkshop.DualPistols;
import dev.junran.gunworkshop.client.PairHudScope;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
@Mixin(value=AmmoBarOverlay.class,remap=false)
abstract class PairHudMixin {
    @Redirect(method="render",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/gun/ActiveGun;stackOf(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack workshop$right(Player p){return DualPistols.paired(p)?DualPistols.edit(p):ActiveGun.stackOf(p);}
    @Redirect(method="render",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/client/overlay/ammo/AmmoBarHud;render(Lcom/atsuishio/superbwarfare/data/gun/GunData;Lnet/minecraft/world/entity/player/Player;)V"))
    private void workshop$hud(AmmoBarHud bar,GunData gun,Player p,RenderContext ctx){if(dev.junran.gunworkshop.client.WeaponHudArt.drawHeld(ctx.getGuiGraphics(),gun,p,false))((PairHudScope)(Object)bar).workshop$closeRight();else bar.render(gun,p);}
    @Inject(method="render",at=@At("TAIL"))
    private void workshop$left(RenderContext ctx,org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci){
        var p=ctx.getPlayer();if(!DualPistols.paired(p))return;var scope=(PairHudScope)(Object)AmmoBarHud.INSTANCE;
        if(dev.junran.gunworkshop.client.WeaponHudArt.drawHeld(ctx.getGuiGraphics(),GunData.from(p.getItemInHand(DualPistols.side(p,false))),p,true))scope.workshop$closeLeft();else scope.workshop$left(p);
    }
}
