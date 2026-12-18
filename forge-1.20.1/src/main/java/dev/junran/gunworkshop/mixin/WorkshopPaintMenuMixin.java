package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.screens.WeaponEditScreen;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.sighs.apricityui.element.Select;
import dev.junran.gunworkshop.GunPaint;
import dev.junran.gunworkshop.client.GunPaintScreen;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=Select.class,remap=false)
abstract class WorkshopPaintMenuMixin {
    // Apricity's change event is intentionally silent when the current option is selected again.
    // Intercept the user's choice in this one selector so a saved design can always be reopened.
    @Inject(method="commitUserSelection",at=@At("HEAD"),cancellable=true)
    private void workshop$openCanvas(int index,CallbackInfo callback){
        var mc=Minecraft.getInstance();
        if(!(mc.screen instanceof WeaponEditScreen menu) || mc.player==null)return;
        var select=(Select)(Object)this;
        var doc=menu.getLinkedDocument();
        if(doc==null || doc.getElementById("gun-skin")!=select)return;
        var options=select.getOptions();
        if(index<0 || index>=options.size())return;
        var option=options.get(index);
        if(!GunPaint.SKIN.equals(option.getAttribute("value")) || option.isOptionEffectivelyDisabled())return;
        var held=dev.junran.gunworkshop.DualPistols.edit(mc.player);
        if(!GunPaint.supported(held))return;
        int slot=mc.player.getInventory().selected;
        var current=GunData.from(held);
        var uuid=current.getUuid();
        String gunId=current.id;
        callback.cancel();
        // Finish the dropdown's mouse/key dispatch before disposing of its document.
        mc.tell(()->{
            if(mc.screen!=menu || mc.player==null || mc.player.getInventory().selected!=slot)return;
            var stack=dev.junran.gunworkshop.DualPistols.edit(mc.player);
            if(!GunPaint.supported(stack))return;
            var gun=GunData.from(stack);
            if(gunId.equals(gun.id) && java.util.Objects.equals(uuid,gun.getUuid()))
                mc.setScreen(new GunPaintScreen(stack,true));
        });
    }
}
