package dev.junran.gunworkshop.client;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.Component;
public final class CatalogButton extends Button {
    private final boolean selected;
    public CatalogButton(int x,int y,int w,Component name,boolean selected,OnPress press){
        super(x,y,w,17,name,press,DEFAULT_NARRATION);this.selected=selected;setTooltip(Tooltip.create(name));
    }
    @Override public void renderWidget(GuiGraphics g,int mx,int my,float partial){
        int x=getX(),y=getY(),w=getWidth();var font=Minecraft.getInstance().font;
        g.fill(x,y,x+w,y+17,0xff373737);g.fill(x+1,y+1,x+w-1,y+15,selected?0xffd6d6d6:isHoveredOrFocused()?0xffc0c0c0:0xffa3a3a3);
        g.fill(x+1,y+1,x+w-1,y+2,0xffeeeeee);if(selected||isFocused())g.fill(x+1,y+2,x+3,y+15,0xff43c4cf);
        g.drawString(font,font.plainSubstrByWidth(getMessage().getString(),w-8),x+5,y+4,0xff25282a,false);
    }
}
