package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import dev.junran.gunworkshop.bridge.ImportedScopeAdapters;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=GunData.class,remap=false)
abstract class ImportedScopeAdapterMixin {
    @Inject(method="availableAttachments",at=@At("RETURN"),cancellable=true)
    private void workshop$adapterChoices(AttachmentType slot,CallbackInfoReturnable<List<ResourceLocation>> cb) {
        if (slot!=AttachmentType.SCOPE)return;
        var choices=cb.getReturnValue();
        var filtered=ImportedScopeAdapters.filter((GunData)(Object)this,choices);
        if (filtered!=choices) cb.setReturnValue(filtered);
    }
}
