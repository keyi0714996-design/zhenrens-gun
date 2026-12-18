package dev.junran.gunworkshop.bridge;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.atsuishio.superbwarfare.item.gun.GeoGunItem;
import com.google.gson.JsonObject;
import java.util.EnumMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

/** The original item UUID is the initialization boundary, including for old saves. */
final class InitialOptionsItem extends GeoGunItem {
    private final EnumMap<AttachmentType,ResourceLocation> options=new EnumMap<>(AttachmentType.class);

    InitialOptionsItem(JsonObject initial){
        super(new Item.Properties().stacksTo(1));
        for(var type:AttachmentType.values()){
            var value=initial.get(type.getAttachmentName());
            if(value==null)continue;
            var id=ResourceLocation.tryParse(value.getAsString());
            if(id!=null)options.put(type,id);
        }
    }

    @Override public void init(GunData data){
        boolean fresh=!isInitialized(data);
        super.init(data);
        if(!fresh)return;
        boolean changed=false;
        for(var entry:options.entrySet()){
            var type=entry.getKey();
            var id=entry.getValue();
            if(!data.attachment.has(type)&&data.canInstall(type,id)){
                // SBW returns true for a stacked optic, false even for a normal write.
                data.attachment.set(type,id);
                changed=true;
            }
        }
        if(changed)data.save();
    }
}
