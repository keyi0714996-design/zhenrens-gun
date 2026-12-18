package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.data.StringOrObject;
import com.atsuishio.superbwarfare.data.attachment.AvailableAttachments;
import com.atsuishio.superbwarfare.data.gun.AttachmentOption;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.llamalad7.mixinextras.sugar.Local;
import dev.junran.gunworkshop.GunWorkshop;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value=AvailableAttachments.class,remap=false)
abstract class WorkshopCylinderCoverMixin {
    @Unique private static final ResourceLocation workshop$trachelium=ResourceLocation.parse("superbwarfare:trachelium");

    // Extend SBW's resolved list once per cache generation alongside other packs' options.
    @ModifyArg(method="resolve(Lcom/atsuishio/superbwarfare/data/gun/GunData;Ljava/lang/String;)Ljava/util/List;",
            at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/attachment/AvailableAttachments;build(Ljava/util/List;)Ljava/util/List;"),index=0)
    private static List<StringOrObject<AttachmentOption>> workshop$cover(List<StringOrObject<AttachmentOption>> options,
                    @Local(argsOnly=true) GunData gun,@Local(argsOnly=true) String slot){
        if(!AttachmentType.CHARM.getAttachmentName().equals(slot) || !workshop$trachelium.equals(BuiltInRegistries.ITEM.getKey(gun.stack.getItem())))return options;
        var expanded=new ArrayList<>(options);
        expanded.add(new StringOrObject<>(new AttachmentOption(GunWorkshop.COVER_ID.toString(),null)));
        return expanded;
    }
}
