package dev.junran.gunworkshop;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.*;
final class MagazineFoley {
    static final DeferredRegister<SoundEvent> SOUNDS=DeferredRegister.create(Registries.SOUND_EVENT,"junran_gun_workshop");
    private static DeferredHolder<SoundEvent,SoundEvent> sound(String key){return SOUNDS.register(key,()->SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("junran_gun_workshop",key)));}
    static final DeferredHolder<SoundEvent,SoundEvent> CLACK=sound("magazine.clack"),MUTED=sound("magazine.muted");
}
