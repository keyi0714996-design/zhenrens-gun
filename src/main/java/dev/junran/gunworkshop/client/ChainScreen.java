package dev.junran.gunworkshop.client;

import dev.junran.gunworkshop.ChainMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

public final class ChainScreen extends AbstractContainerScreen<ChainMenu> {
    public ChainScreen(ChainMenu menu,Inventory inv,Component title){
        super(menu,inv,title);
        imageWidth=176;imageHeight=156;inventoryLabelY=61;
    }
    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my){
        int x=leftPos,y=topPos;
        g.fill(x,y,x+imageWidth,y+imageHeight,0xff302e2a);
        g.fill(x+1,y+1,x+imageWidth-1,y+imageHeight-1,0xffcac6b9);
        for(Slot s:menu.slots){
            int sx=x+s.x,sy=y+s.y;
            g.fill(sx-1,sy-1,sx+17,sy+17,0xffeeeada);
            g.fill(sx-1,sy-1,sx+16,sy+16,0xff504b42);
            g.fill(sx,sy,sx+16,sy+16,0xff8b8678);
        }
        for(int i=0;i<6;i++)g.drawCenteredString(font,Integer.toString(i+1),x+42+18*i,y+46,0xfff5efdf);
    }
    @Override public void render(GuiGraphics g,int x,int y,float partial){
        super.render(g,x,y,partial);renderTooltip(g,x,y);
    }
}
