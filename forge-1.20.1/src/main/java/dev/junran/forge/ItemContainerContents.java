package dev.junran.forge;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.*;
import java.util.*;
public record ItemContainerContents(List<ItemStack> items) {
    private static final String KEY="JunranContents";
    public static final ItemContainerContents EMPTY=new ItemContainerContents(List.of());
    public static ItemContainerContents fromItems(List<ItemStack> items){return new ItemContainerContents(items);}
    public static ItemContainerContents read(ItemStack stack){
        if(!stack.hasTag())return EMPTY;
        var list=stack.getTag().getList(KEY,Tag.TAG_COMPOUND);
        var result=new ArrayList<ItemStack>();
        for(int i=0;i<list.size();i++)result.add(ItemStack.of(list.getCompound(i)));
        return fromItems(result);
    }
    public List<ItemStack> nonEmptyItems(){return items.stream().filter(i->!i.isEmpty()).toList();}
    public void copyInto(List<ItemStack> target){for(int i=0;i<target.size();i++)target.set(i,i<items.size()?items.get(i).copy():ItemStack.EMPTY);}
    public static void store(ItemStack stack,ItemContainerContents contents){
        var list=new ListTag();
        for(var i:contents.items)list.add(i.save(new CompoundTag()));
        if(list.isEmpty())stack.removeTagKey(KEY);else stack.getOrCreateTag().put(KEY,list);
    }
}
