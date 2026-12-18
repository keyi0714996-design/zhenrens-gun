package dev.junran.forge;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import java.util.function.Consumer;
public record CustomData(CompoundTag getUnsafe) {
    public static CustomData get(ItemStack s){return s.hasTag()?new CustomData(s.getTag()):null;}
    public static CustomData block(ItemStack s){var n=s.getTagElement("BlockEntityTag");return n==null?null:new CustomData(n);}
    public static CustomData read(ItemStack s){return new CustomData(s.hasTag()?s.getTag():new CompoundTag());}
    public boolean contains(String key){return getUnsafe.contains(key);}
    public CompoundTag copyTag(){return getUnsafe.copy();}
    public static void update(ItemStack s,Consumer<CompoundTag> edit){
        if(s.isEmpty())return;
        var tag=s.getOrCreateTag();edit.accept(tag);
        if(tag.isEmpty())s.setTag(null);
    }
}
