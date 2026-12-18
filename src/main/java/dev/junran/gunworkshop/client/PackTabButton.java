package dev.junran.gunworkshop.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

public final class PackTabButton extends Button {
    public static final int WIDTH=26, HEIGHT=24;
    private final ItemStack icon;
    private final ResourceLocation logo;
    private final boolean selected;

    public static void registerOptions(ModContainer mod){
        mod.registerExtensionPoint(IConfigScreenFactory.class,(container,parent)->
                Minecraft.getInstance().player!=null || ModList.get().isLoaded("yet_another_config_lib_v3")
                        ?WorkshopControls.settings(parent):new ConfigurationScreen(container,parent));
    }

    public PackTabButton(int x,int y,String pack,ItemStack icon,boolean selected,OnPress action){
        super(x,y,WIDTH,HEIGHT,name(pack),action,DEFAULT_NARRATION);
        this.icon=icon;
        this.selected=selected;
        var location=pack.isEmpty()||pack.startsWith("sbw_tacz/")?null:ResourceLocation.fromNamespaceAndPath(pack,"textures/gui/workshop_pack.png");
        logo=location!=null && Minecraft.getInstance().getResourceManager().getResource(location).isPresent()?location:null;
        setTooltip(Tooltip.create(getMessage()));
    }

    private static Component name(String namespace){
        if(namespace.startsWith("sbw_tacz/"))return Component.literal(dev.junran.gunworkshop.bridge.PackBridge.label(namespace.substring(9)));
        if(namespace.isEmpty())return Component.translatable("junran_gun_workshop.sidebar.all");
        String key="junran_gun_workshop.pack."+namespace;
        if(I18n.exists(key))return Component.translatable(key);
        String label=ModList.get().getModContainerById(namespace)
                .map(mod->mod.getModInfo().getDisplayName()).orElse(namespace);
        return Component.literal(label);
    }

    @Override public void renderWidget(GuiGraphics g,int mx,int my,float partial){
        int x=getX(),y=getY();
        int right=x+WIDTH-(selected?0:2);
        g.fill(x,y,right,y+HEIGHT,0xff373737);
        g.fill(x+1,y+1,right-1,y+HEIGHT-2,selected?0xffd6d6d6:isHoveredOrFocused()?0xffbcbcbc:0xff939393);
        g.fill(x+1,y+1,right-1,y+2,0xffeeeeee);
        if(selected || isFocused())g.fill(x+1,y+3,x+3,y+HEIGHT-3,0xff43c4cf);
        int left=x+5,top=y+4;
        if(logo!=null)g.blit(logo,left,top,0,0,16,16,16,16);
        else if(!icon.isEmpty())g.renderItem(icon,left,top);
        else {
            for(int row=0;row<2;row++)for(int col=0;col<2;col++){
                int px=left+2+col*7,py=top+2+row*7;
                g.fill(px,py,px+5,py+5,0xff464950);
                g.fill(px+1,py+1,px+4,py+4,selected?0xff6eeee1:0xffdadada);
            }
        }
    }
}
