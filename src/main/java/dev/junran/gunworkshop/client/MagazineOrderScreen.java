package dev.junran.gunworkshop.client;

import dev.junran.gunworkshop.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class MagazineOrderScreen extends Screen {
    private final InteractionHand hand;private final ItemStack type;private int selected=-1,page=0;
    private static final int PAGE=27;
    private MagazineOrderScreen(InteractionHand h,ItemStack s){super(s.getHoverName());hand=h;type=s.copyWithCount(1);}
    public static void open(InteractionHand h){var mc=Minecraft.getInstance();if(mc.player!=null&&BoxMagazine.enabled(mc.player)&&BoxMagazine.fast(mc.player))mc.setScreen(new MagazineOrderScreen(h,mc.player.getItemInHand(h)));}
    public static void register(net.neoforged.bus.api.IEventBus bus){MagazineHands.register();bus.addListener((net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent e)->{e.register(GunWorkshop.BOX.get(),MagazineOrderScreen::decoration);BoxMagazine.TYPES.values().forEach(i->e.register(i.get(),MagazineOrderScreen::decoration));});}
    private static boolean decoration(GuiGraphics g,net.minecraft.client.gui.Font font,ItemStack mag,int x,int y){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.screen!=null||!MagazineHands.charging(mag))return false;
        float age=MagazineHands.phase()+mc.getTimer().getGameTimeDeltaPartialTick(false);
        if(age< -1 || age>MagazinePacking.STEP+2)return false;float phase=net.minecraft.util.Mth.clamp(age/MagazinePacking.STEP,0,1);
        int cover=(int)Math.ceil(16*(1-Math.clamp((BoxMagazine.count(mag)+phase)/Math.max(1,BoxMagazine.cap(mag)),0f,1f)));
        g.pose().pushPose();g.pose().translate(0,0,205);if(cover>0)g.fill(x,y,x+16,y+cover,0x88949aa3);
        int length=Math.min(64,Math.max(1,(int)(phase*64)));int gold=0xffffcc40;
        g.fill(x,y,x+Math.min(16,length),y+1,gold);if(length>16)g.fill(x+15,y,x+16,y+Math.min(16,length-16),gold);
        if(length>32)g.fill(x+16-Math.min(16,length-32),y+15,x+16,y+16,gold);if(length>48)g.fill(x,y+16-Math.min(16,length-48),x+1,y+16,gold);
        g.pose().popPose();return true;
    }
    private ItemStack mag(){return minecraft.player.getItemInHand(hand);}
    private void edit(int a,int b){PacketDistributor.sendToServer(new MagazinePacking.Edit(hand==InteractionHand.OFF_HAND,a,b));}
    private int x(){return width/2-90;}private int y(){return height/2-26;}
    @Override protected void init(){
        addRenderableWidget(Button.builder(Component.literal("‹"),b->{page=Math.max(0,page-1);selected=-1;}).bounds(x(),y()+66,24,18).build());
        addRenderableWidget(Button.builder(Component.literal("›"),b->{page=Math.min((BoxMagazine.cap(mag())-1)/PAGE,page+1);selected=-1;}).bounds(x()+30,y()+66,24,18).build());
    }
    @Override public void tick(){if(minecraft.player==null||!BoxMagazine.enabled(minecraft.player)||!BoxMagazine.fast(minecraft.player)||!ItemStack.isSameItem(type,mag())||!BoxMagazine.weapon(type).equals(BoxMagazine.weapon(mag())))onClose();}
    @Override public boolean isPauseScreen(){return false;}
    @Override public boolean mouseClicked(double mx,double my,int btn){
        int x=(int)Math.floor(mx-x()),y=(int)Math.floor(my-y());if(btn==0&&x>=0&&x<180&&y>=0&&y<60){int i=page*PAGE+y/20*9+x/20;if(i<BoxMagazine.count(mag())){if(selected<0)selected=i;else{edit(selected,i);selected=-1;}}return true;}return super.mouseClicked(mx,my,btn);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float pt){
        super.render(g,mx,my,pt);var m=mag();var list=BoxMagazine.rounds(m);
        g.drawCenteredString(font,title,width/2,y()-37,0xffffff);g.drawCenteredString(font,Component.translatable("junran.mag.sort",list.size(),BoxMagazine.cap(m)),width/2,y()-19,0xbac7cf);
        for(int i=0;i<PAGE&&page*PAGE+i<BoxMagazine.cap(m);i++){int j=page*PAGE+i,xx=x()+(i%9)*20,yy=y()+(i/9)*20;g.fill(xx,yy,xx+18,yy+18,j==selected?0xffae954e:0xff49515b);g.fill(xx+1,yy+1,xx+17,yy+17,0xff252831);if(j<list.size())g.renderItem(list.get(j),xx+1,yy+1);}
    }
}
