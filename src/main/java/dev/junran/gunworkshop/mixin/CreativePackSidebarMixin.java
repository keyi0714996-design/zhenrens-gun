package dev.junran.gunworkshop.mixin;

import dev.junran.gunworkshop.WorkshopOptions;
import dev.junran.gunworkshop.client.PackTabButton;
import dev.junran.gunworkshop.client.*;
import dev.junran.gunworkshop.client.CatalogIndex.Axis;
import java.util.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CreativeModeInventoryScreen.class)
abstract class CreativePackSidebarMixin extends EffectRenderingInventoryScreen<CreativeModeInventoryScreen.ItemPickerMenu> {
    @Shadow private static CreativeModeTab selectedTab;
    @Shadow private float scrollOffs;
    @Shadow private void refreshCurrentTabContents(Collection<ItemStack> stacks){throw new AssertionError();}
    @Unique private final List<Button> workshop$buttons=new ArrayList<>();
    @Unique private final Map<String,ItemStack> workshop$groups=new TreeMap<>();
    @Unique private final Map<ItemStack,CatalogIndex.Entry> workshop$index=new IdentityHashMap<>();
    @Unique private Map<net.minecraft.world.item.Item,Set<String>> workshop$ammo=Map.of();
    @Unique private CreativeModeTab workshop$tabKey;
    @Unique private Axis workshop$mode=Axis.PACK,workshop$pick;
    @Unique private final EnumMap<Axis,String> workshop$filters=new EnumMap<>(Axis.class);
    @Unique private String workshop$group="";
    @Unique private boolean workshop$open;
    @Unique private int workshop$page,workshop$panelPage,workshop$panel;

    private CreativePackSidebarMixin(CreativeModeInventoryScreen.ItemPickerMenu menu,Inventory inv,Component title){
        super(menu,inv,title);
    }

    @Unique private static String workshop$source(ItemStack stack){
        String imported=dev.junran.gunworkshop.bridge.PackBridge.pack(stack);if(imported!=null)return "sbw_tacz/"+imported;
        if(stack.getItem() instanceof com.atsuishio.superbwarfare.item.container.ContainerBlockItem){
            var data=stack.get(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA);
            if(data!=null && data.getUnsafe().contains("EntityType")){
                var vehicle=net.minecraft.resources.ResourceLocation.tryParse(data.getUnsafe().getString("EntityType"));
                if(vehicle!=null)return vehicle.getNamespace();
            }
        }
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace();
    }
    @Unique private boolean workshop$enabled(){
        var id=BuiltInRegistries.CREATIVE_MODE_TAB.getKey(selectedTab);
        return WorkshopOptions.PACK_SIDEBAR.get() && id!=null
                && id.getNamespace().equals("superbwarfare") && selectedTab.getType()==CreativeModeTab.Type.CATEGORY;
    }

    @Inject(method="selectTab",at=@At("RETURN"))
    private void workshop$tab(CreativeModeTab tab,CallbackInfo ci){
        workshop$page=0;
        workshop$refresh();
    }
    @Inject(method="refreshCurrentTabContents",at=@At("RETURN"))
    private void workshop$contents(Collection<ItemStack> stacks,CallbackInfo ci){workshop$refresh();}

    @Unique private CatalogIndex.Entry workshop$entry(ItemStack s){return workshop$index.computeIfAbsent(s,k->CatalogIndex.read(selectedTab,k,workshop$source(k),workshop$ammo));}
    @Unique private boolean workshop$accept(ItemStack s,Axis skip){var e=workshop$entry(s);for(var f:workshop$filters.entrySet())if(f.getKey()!=skip&&!e.get(f.getKey()).contains(f.getValue()))return false;return true;}
    @Unique private void workshop$refresh(){
        if(workshop$tabKey!=selectedTab){workshop$tabKey=selectedTab;workshop$open=false;workshop$group="";workshop$index.clear();workshop$ammo=Map.of();workshop$page=workshop$panelPage=workshop$panel=0;workshop$filters.clear();if(workshop$mode!=Axis.PACK)workshop$group="";}
        workshop$groups.clear();if(workshop$enabled() && workshop$open)for(var s:selectedTab.getDisplayItems())if(workshop$accept(s,null))for(var k:workshop$entry(s).get(workshop$mode))workshop$groups.putIfAbsent(k,s);
        if(!workshop$groups.containsKey(workshop$group))workshop$group="";
        workshop$layout();workshop$filter();
    }
    @Inject(method="refreshSearchResults",at=@At("RETURN"))
    private void workshop$searched(CallbackInfo ci){if(workshop$enabled())workshop$filter();}
    @Unique private void workshop$filter(){if(!workshop$enabled()||!workshop$open||(workshop$filters.isEmpty()&&workshop$group.isEmpty()))return;
        menu.items.removeIf(s->!workshop$accept(s,null)||!workshop$group.isEmpty()&&!workshop$entry(s).get(workshop$mode).contains(workshop$group));menu.scrollTo(scrollOffs);}
    @Unique private void workshop$update(){scrollOffs=0;refreshCurrentTabContents(selectedTab.getDisplayItems());}
    @Unique private void workshop$btn(int x,int y,int w,Component name,boolean active,Runnable action){workshop$buttons.add(addRenderableWidget(new CatalogButton(x,y,w,name,active,b->action.run())));}
    @Unique private List<String> workshop$sort(Axis axis,Collection<String> names){var result=new ArrayList<>(names);result.sort(Comparator.comparingInt((String k)->k.equals(CatalogIndex.OTHER)?10000:axis==Axis.GRADE?workshop$rank(k):0).thenComparing(k->CatalogIndex.label(axis,k).getString()));return result;}
    @Unique private int workshop$rank(String key){var common=List.of("common","uncommon","rare","epic","legendary");if(common.contains(key))return common.indexOf(key);if(key.startsWith("level."))try{return Integer.parseInt(key.substring(6));}catch(NumberFormatException ignored){}return 100;}
    @Unique private void workshop$layout(){workshop$buttons.forEach(this::removeWidget);workshop$buttons.clear();if(!workshop$enabled()||selectedTab.getDisplayItems().isEmpty())return;
        int x=Math.max(0,leftPos-PackTabButton.WIDTH),y=topPos+3;
        workshop$buttons.add(addRenderableWidget(new PackTabButton(x,y,"",ItemStack.EMPTY,workshop$group.isEmpty(),b->{workshop$open=!workshop$open;workshop$panel=workshop$open?1:0;workshop$panelPage=workshop$page=0;workshop$group="";workshop$filters.clear();workshop$index.clear();workshop$ammo=workshop$open?CatalogIndex.ammoUsers():Map.of();workshop$update();})));
        if(!workshop$open)return;
        int step=workshop$mode==Axis.PACK?24:18,rows=Math.max(1,(Math.min(height-y,imageHeight)-42)/step);var groups=workshop$sort(workshop$mode,workshop$groups.keySet());int pages=Math.max(1,(groups.size()+rows-1)/rows);workshop$page=Math.min(workshop$page,pages-1);
        int lw=Math.min(94,Math.max(30,leftPos-1));int j=0;for(int i=workshop$page*rows;i<Math.min(groups.size(),(workshop$page+1)*rows);i++,j++){String k=groups.get(i);int yy=y+24+j*step;Runnable choose=()->{workshop$group=k.equals(workshop$group)?"":k;workshop$update();};if(workshop$mode==Axis.PACK)workshop$buttons.add(addRenderableWidget(new PackTabButton(x,yy,k,k.startsWith("sbw_tacz/")?workshop$groups.get(k):CreativeGrade.representative(k),k.equals(workshop$group),b->choose.run())));else workshop$btn(Math.max(0,leftPos-lw),yy,lw,CatalogIndex.label(workshop$mode,k),k.equals(workshop$group),choose);}
        if(pages>1){int bx=Math.max(0,leftPos-lw),by=y+24+j*step;int prev=lw>=54?17:0;
            if(prev>0)workshop$btn(bx,by,prev,Component.literal("‹"),false,()->{workshop$page=(workshop$page+pages-1)%pages;workshop$layout();});
            workshop$btn(bx+prev,by,lw-prev,Component.literal((workshop$page+1)+"/"+pages+(lw>=54?"  ›":"")),false,()->{workshop$page=(workshop$page+1)%pages;workshop$layout();});}
        if(workshop$panel==0)return;int free=width-leftPos-imageWidth-1,w=Math.min(100,Math.max(67,free)),rx=Math.min(width-w,leftPos+imageWidth+1),ry=Math.max(1,topPos+2);
        // 1: grouping, 2: filter categories, 3: options for a single tag family.
        var title=workshop$panel==1?CatalogIndex.text("grouping"):workshop$panel==2?CatalogIndex.text("filters"):Component.translatable(CatalogIndex.axis(workshop$pick));
        workshop$btn(rx,ry,w,title,true,()->{workshop$panel=workshop$panel==1?0:workshop$panel-1;workshop$panelPage=0;workshop$layout();});
        var labels=new ArrayList<Component>();var actions=new ArrayList<Runnable>();var marks=new ArrayList<Boolean>();
        if(workshop$panel<=2){for(var a:Axis.values()){if(a==Axis.GRADE&&!WorkshopOptions.PACK_GRADES.get())continue;boolean grouping=workshop$panel==1;var caption=Component.translatable(CatalogIndex.axis(a));if(!grouping&&workshop$filters.containsKey(a))caption.append(": ").append(CatalogIndex.label(a,workshop$filters.get(a)));labels.add(caption);marks.add(grouping?a==workshop$mode:workshop$filters.containsKey(a));actions.add(()->{if(grouping){workshop$mode=a;workshop$group="";workshop$page=0;workshop$panel=0;}else{workshop$pick=a;workshop$panel=3;}workshop$panelPage=0;workshop$update();});}}
        else{var values=new HashSet<String>();for(var s:selectedTab.getDisplayItems())if(workshop$accept(s,workshop$pick))values.addAll(workshop$entry(s).get(workshop$pick));for(var k:workshop$sort(workshop$pick,values)){labels.add(CatalogIndex.label(workshop$pick,k));marks.add(k.equals(workshop$filters.get(workshop$pick)));actions.add(()->{if(k.equals(workshop$filters.get(workshop$pick)))workshop$filters.remove(workshop$pick);else workshop$filters.put(workshop$pick,k);workshop$panel=2;workshop$panelPage=0;workshop$update();});}}
        int max=Math.max(1,(height-ry-54)/17-1),num=Math.max(1,(labels.size()+max-1)/max);workshop$panelPage=Math.min(workshop$panelPage,num-1);int iy=ry+17;
        for(int i=workshop$panelPage*max;i<Math.min(labels.size(),(workshop$panelPage+1)*max);i++,iy+=17)workshop$btn(rx,iy,w,labels.get(i),marks.get(i),actions.get(i));
        if(num>1){workshop$btn(rx,iy,w,Component.literal((workshop$panelPage+1)+" / "+num+"  ›"),false,()->{workshop$panelPage=(workshop$panelPage+1)%num;workshop$layout();});iy+=17;}
        if(workshop$panel==1){workshop$btn(rx,iy,w,CatalogIndex.text("tags").append(" ("+workshop$filters.size()+")"),false,()->{workshop$panel=2;workshop$panelPage=0;workshop$layout();});iy+=17;}
        if(!workshop$filters.isEmpty())workshop$btn(rx,iy,w,CatalogIndex.text("reset"),false,()->{workshop$filters.clear();workshop$panelPage=0;workshop$update();});
    }
}
