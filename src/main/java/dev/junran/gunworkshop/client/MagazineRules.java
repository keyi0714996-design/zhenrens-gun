package dev.junran.gunworkshop.client;
import dev.junran.gunworkshop.BoxMagazine;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

final class MagazineRules extends Screen {
    private final Screen parent;
    private Button boxes,packing;
    private static final String KEY="junran_gun_workshop.panel.";
    MagazineRules(Screen parent){super(Component.translatable(KEY+"group.magazines"));this.parent=parent;}
    protected void init(){
        int x=width/2-112,y=height/2-39;
        boxes=addRenderableWidget(Button.builder(Component.empty(),b->PacketDistributor.sendToServer(new BoxMagazine.Setting(!BoxMagazine.enabled(minecraft.player)))).bounds(x,y,224,20).build());
        packing=addRenderableWidget(Button.builder(Component.empty(),b->PacketDistributor.sendToServer(new BoxMagazine.Packing(!BoxMagazine.fast(minecraft.player)))).bounds(x,y+25,224,20).build());
        boxes.setTooltip(Tooltip.create(Component.translatable(KEY+"desc.boxes")));packing.setTooltip(Tooltip.create(Component.translatable(KEY+"desc.fastpack")));
        addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose()).bounds(x,y+56,224,20).build());tick();
    }
    public void tick(){
        boolean on=BoxMagazine.enabled(minecraft.player);boxes.setMessage(Component.translatable(KEY+"option.boxes").append(": ").append(Component.translatable(on?"options.on":"options.off")));
        packing.active=on;packing.setMessage(Component.translatable(KEY+"option.fastpack").append(": ").append(Component.translatable(KEY+(BoxMagazine.fast(minecraft.player)?"pack.fast":"pack.manual"))));
    }
    public void render(net.minecraft.client.gui.GuiGraphics g,int x,int y,float partial){super.render(g,x,y,partial);g.drawCenteredString(font,title,width/2,height/2-59,0xffffff);}
    public boolean isPauseScreen(){return false;}public void onClose(){minecraft.setScreen(parent);}
}
