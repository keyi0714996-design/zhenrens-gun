package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.data.PMC;
import com.atsuishio.superbwarfare.data.gun.DefaultGunData;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import com.atsuishio.superbwarfare.data.gun.ReloadType;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import dev.junran.gunworkshop.RoundLoading;
import java.util.Set;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=GunItem.class,remap=false)
abstract class WorkshopRoundLoadMixin {
    @Inject(method="modifyProperty",at=@At("RETURN"))
    private void workshop$rounds(PMC<GunData,DefaultGunData> props,CallbackInfo ci) {
        var stack=props.getData().stack;
        if(!stack.is(RoundLoading.REVOLVERS)||dev.junran.gunworkshop.bridge.PackBridge.originalMotion(stack))return;
        props.set(GunProp.RELOAD_TYPES,Set.of(ReloadType.ITERATIVE));
        props.set(GunProp.PREPARE_TIME,37);
        props.set(GunProp.ITERATIVE_TIME,16);
        props.set(GunProp.ITERATIVE_AMMO_LOAD_TIME,4);
        props.set(GunProp.ITERATIVE_LOAD_AMOUNT,1);
        props.set(GunProp.FINISH_TIME,27);
    }

    @Inject(method="onFireKeyPress",at=@At("HEAD"),cancellable=true)
    private void workshop$interrupt(GunData data,Player player,boolean zoom,CallbackInfo ci) {
        if(dev.junran.gunworkshop.WorkshopAbilities.displayOnly(player,data.stack) || RoundLoading.stopAfterCurrentRound(data)
                || player instanceof net.minecraft.server.level.ServerPlayer p && dev.junran.gunworkshop.CowboyDraw.press(p,data))ci.cancel();
    }
}
