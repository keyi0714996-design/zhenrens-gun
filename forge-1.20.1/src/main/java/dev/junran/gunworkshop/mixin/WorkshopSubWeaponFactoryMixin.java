package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.init.TestLoader;
import com.atsuishio.superbwarfare.init.ModRarities;
import com.atsuishio.superbwarfare.item.attachment.SubWeaponItem;
import dev.junran.gunworkshop.studio.StudioAttachmentBehavior;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The native runtime ignores BasicAttachmentItem for subweapon state; choose the native carrier for our entries. */
@Mixin(value=TestLoader.class,remap=false)
abstract class WorkshopSubWeaponFactoryMixin {
  @Inject(method="onRegister$lambda$8",at=@At("HEAD"),cancellable=true)
  private static void workshop$authoredCarrier(ResourceLocation id,Item.Properties properties,CallbackInfoReturnable<Item> result){
    if(!id.getNamespace().startsWith("ws_")||!id.getPath().matches("[a-z][a-z0-9_]{0,29}"))return;
    var mod=ModList.get().getModFileById(id.getNamespace());if(mod==null)return;
    var marker=mod.getFile().findResource(StudioAttachmentBehavior.SUBWEAPON_MARKERS+id.getPath());
    if(!Files.isRegularFile(marker))return;
    try{
      if(Files.size(marker)>16)throw new IOException("marker too long");
      String name=Files.readString(marker).strip().toUpperCase(Locale.ROOT);
      Rarity grade=switch(name){case "UNCOMMON"->Rarity.UNCOMMON;case "RARE"->Rarity.RARE;case "EPIC"->Rarity.EPIC;case "LEGENDARY"->ModRarities.LEGENDARY;default->Rarity.COMMON;};
      result.setReturnValue(new SubWeaponItem(id.toString(),grade));
    }catch(IOException e){throw new IllegalStateException("Invalid workshop subweapon declaration: "+id,e);}
  }
}
