package dev.junran.gunworkshop.client;
import dev.junran.gunworkshop.WorkshopOptions;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.Component;
final class MagazineVisualOptions extends Screen {
    private final Screen parent;MagazineVisualOptions(Screen p){super(Component.translatable("junran_gun_workshop.panel.group.magvisual"));parent=p;}
    private Component label(){return Component.translatable("junran_gun_workshop.panel.option.visualmag").append(": ").append(Component.translatable(WorkshopOptions.VISUAL_MAG.get()?"options.on":"options.off"));}
    protected void init(){int x=width/2-100,y=height/2-36;var seconds=new AbstractSliderButton(x,y+25,200,20,Component.empty(),(WorkshopOptions.VISUAL_MAG_SECONDS.get()-1)/119.0){protected void updateMessage(){setMessage(Component.translatable("junran_gun_workshop.panel.option.magseconds").append(": ").append(Component.translatable("junran.mag.seconds",1+Math.round(value*119))));}protected void applyValue(){WorkshopOptions.VISUAL_MAG_SECONDS.set(1+(int)Math.round(value*119));WorkshopOptions.VISUAL_MAG_SECONDS.save();}};seconds.updateMessage();seconds.active=WorkshopOptions.VISUAL_MAG.get();addRenderableWidget(seconds);addRenderableWidget(Button.builder(label(),b->{WorkshopOptions.VISUAL_MAG.set(!WorkshopOptions.VISUAL_MAG.get());WorkshopOptions.VISUAL_MAG.save();seconds.active=WorkshopOptions.VISUAL_MAG.get();b.setMessage(label());}).bounds(x,y,200,20).build());addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose()).bounds(x,y+57,200,20).build());}
    public void onClose(){minecraft.setScreen(parent);}public void render(net.minecraft.client.gui.GuiGraphics g,int x,int y,float t){super.render(g,x,y,t);g.drawCenteredString(font,title,width/2,height/2-55,0xffffff);}public boolean isPauseScreen(){return false;}
}
