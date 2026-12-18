package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun_skin.GunSkin;
import com.atsuishio.superbwarfare.network.message.send.GunSkinMessage;
import com.atsuishio.superbwarfare.tools.MinecraftUtil;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.math.Axis;
import dev.junran.gunworkshop.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import dev.junran.forge.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import java.awt.Shape;
import java.awt.geom.PathIterator;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

public final class GunPaintScreen extends Screen {
    private static final int SIZE=PaintCanvas.SIZE;
    private final PaintCanvas canvas=new PaintCanvas();
    private final int[] guide=new int[SIZE*SIZE];
    private final boolean[] editable=new boolean[SIZE*SIZE];
    private final ItemStack source;
    private final int slot;
    private final String uuid,item;
    private final List<String> presets=new ArrayList<>(List.of(""));
    private final List<Component> names=new ArrayList<>(List.of(label("factory")));
    private final EnumMap<PaintCanvas.Tool,Button> tools=new EnumMap<>(PaintCanvas.Tool.class);
    private int selected,originX,originY,view,previousX,previousY,drag=-1;
    private double zoom=1,left,top;
    private boolean dirty=true,waiting,maskReady,missing;
    private UUID saving;
    private String color="B68B50";
    private Component status=Component.empty();
    private EditBox field;
    private Button preset,crop,undo,saveSelection,apply;
    private DynamicTexture preview;
    private ResourceLocation previewId;
    private static Component label(String key,Object... args){return Component.translatable("workshop.paint."+key,args);}

    public GunPaintScreen(ItemStack stack){this(stack,false);}
    public GunPaintScreen(ItemStack stack,boolean openCustom){
        super(label("title"));
        source=stack.copy();
        var gun=GunData.from(stack);
        item=gun.id;uuid=String.valueOf(gun.getUuid());slot=Minecraft.getInstance().player.getInventory().selected;
        for(var skin:GunSkin.getSkins(gun).getSkins()){
            presets.add(skin.getId());names.add(Component.translatable(skin.getName().replace("Component#","")));
        }
        selected=Math.max(0,presets.indexOf(openCustom?GunPaint.SKIN:gun.skinId.get()));
        var base=GunSkin.from(gun).getSkin(GunPaint.SKIN).getTexture();
        try(var im=PaintedSkin.read(base);var mask=PaintedSkin.read(PaintedSkin.mask(base))){
            for(int y=0;y<SIZE;y++)for(int x=0;x<SIZE;x++){
                int i=y*SIZE+x;
                editable[i]=(mask.getPixelRGBA(x*mask.getWidth()/SIZE,y*mask.getHeight()/SIZE)&0xffffff)!=0;
                guide[i]=editable[i]?swap(im.getPixelRGBA(x*im.getWidth()/SIZE,y*im.getHeight()/SIZE))|0xff000000:0xff22252a;
            }
            maskReady=true;
        }catch(IOException e){status=label("mask_error");}
        loadStored();
    }
    private void loadStored(){
        try{
            var art=PaintLibrary.readArt(source);
            waiting=art==null && PaintLibrary.waiting(source);
            if(art!=null){missing=false;canvas.load(art,art.getWidth()==GunPaint.SIZE);dirty=true;}
            if(waiting)status=label("loading");
        }catch(IOException e){waiting=true;status=label("load_error");}
    }
    private boolean ready(){return maskReady && !waiting && saving==null;}
    private static int swap(int v){return (v&0xff00ff00)|(v&255)<<16|(v>>>16&255);}
    private Button button(int x,int y,int w,Component name,Button.OnPress action){
        return addRenderableWidget(Button.builder(name,action).bounds(x,y,w,17).build());
    }
    @Override protected void init(){
        int panel=Math.min(162,Math.max(126,width/3)),x=width-panel-8,y=24;
        view=Math.max(32,Math.min(x-15,height-58));originX=(x-view)/2;originY=24+(height-58-view)/2;
        int half=(panel-3)/2;tools.clear();
        preset=button(x,y,panel,names.get(selected),b->{if(ready()){selected=(selected+1)%presets.size();b.setMessage(names.get(selected));}});
        for(var t:PaintCanvas.Tool.values()){
            int ix=t.ordinal();
            tools.put(t,button(x+(ix%2)*(half+3),y+21+(ix/2)*19,half,label(t.name().toLowerCase(Locale.ROOT)),b->{
                if(!ready())return;
                if(!canvas.nodes.isEmpty())canvas.clearSelection();
                canvas.tool=t;status=Component.empty();
            }));
        }
        field=new EditBox(font,x,y+65,half-1,16,label("color"));field.setMaxLength(6);
        field.setValue(color);field.setResponder(v->color=v);addRenderableWidget(field);
        int bx=x+half+3;
        button(bx,y+64,19,Component.literal("−"),b->canvas.brush=Math.max(1,canvas.brush/2));
        button(x+panel-19,y+64,19,Component.literal("+"),b->canvas.brush=Math.min(128,canvas.brush*2));
        crop=button(x,y+86,half,label("crop"),b->{if(ready() && canvas.crop()){custom();dirty=true;status=label("cropped");}});
        undo=button(bx,y+86,half,label("undo"),b->undo());
        button(x,y+106,panel,label("import"),b->{if(ready() || missing)dialog(false,false);});
        button(x,y+126,half,label("save_png"),b->{if(ready())dialog(true,false);});
        saveSelection=button(bx,y+126,half,label("save_selection"),b->{if(ready())dialog(true,true);});
        apply=button(x,y+148,half,label("apply"),b->apply());
        button(bx,y+148,half,Component.translatable("gui.cancel"),b->onClose());
        releasePreview();
        int resolution=Math.min(1024,Math.max(view,(int)Math.ceil(view*minecraft.getWindow().getGuiScale())));
        preview=new DynamicTexture(resolution,resolution,false);
        previewId=minecraft.getTextureManager().register("gun_paint_editor",preview);dirty=true;
    }
    private void custom(){selected=presets.indexOf(GunPaint.SKIN);preset.setMessage(names.get(selected));}
    private void undo(){if(ready() && canvas.undo()){custom();dirty=true;status=label("undone");}}
    private void apply(){
        if(!ready())return;
        if(!presets.get(selected).equals(GunPaint.SKIN)){
            MinecraftUtil.sendPacketToServer(new GunSkinMessage(item,"null".equals(uuid)?null:uuid,slot,presets.get(selected)));
            onClose();return;
        }
        try{
            byte[] png=PaintImages.png(canvas.image);
            saving=PaintLibrary.saveCache(png);
            status=label("uploading");
            PaintTransfer.send(PaintTransfer.UPLOAD,saving,slot,item,uuid,png,p->PacketDistributor.sendToServer(p));
        }catch(IOException | IllegalArgumentException e){saving=null;status=label("save_error");}
    }
    void transferFinished(UUID id,int op,boolean ok){
        if(id.equals(saving) && (op==PaintTransfer.SAVED || op==PaintTransfer.FAILED)){
            saving=null;if(ok)onClose();else status=label("apply_error");
        }else if(waiting && dev.junran.forge.CustomData.get(source).getUnsafe().getUUID(GunPaint.REV).equals(id)){
            if(ok){loadStored();if(!waiting)status=Component.empty();}else{missing=true;status=label("load_error");}
        }
    }
    @Override public void tick(){super.tick();if(waiting && !missing && minecraft.player!=null && minecraft.player.tickCount%100==0)loadStored();}
    private void dialog(boolean save,boolean selection){
        try{
            Path directory=PaintLibrary.library();Files.createDirectories(directory);
            String filename=item.substring(item.indexOf(':')+1).replaceAll("[^a-zA-Z0-9._-]","_")+(selection?"-selection":"-paint")+".png";
            String path=save?TinyFileDialogs.tinyfd_saveFileDialog(label("save_png").getString(),directory.resolve(filename).toString(),null,"PNG")
                    :TinyFileDialogs.tinyfd_openFileDialog("PNG",directory.toAbsolutePath()+java.io.File.separator,null,"PNG",false);
            if(path==null)return;
            if(save){
                Path chosen=Path.of(path);
                if(!path.toLowerCase(Locale.ROOT).endsWith(".png")){
                    chosen=Path.of(path+".png");
                    if(Files.exists(chosen)){status=label("choose_png");return;}
                }
                savePng(chosen,selection);
            }else importImage(Path.of(path));
        }catch(IOException | RuntimeException e){status=label("save_error");}
    }
    private void savePng(Path path,boolean selection) throws IOException{
        var image=selection?canvas.selectedImage(true):canvas.image;
        PaintImages.store(path,PaintImages.png(image));
        status=label("saved",path.getFileName().toString(),image.getWidth(),image.getHeight());
    }
    private void importImage(Path path){
        try{
            if(Files.size(path)>64L*1024*1024)throw new IOException("File size");
            try(var stream=Files.newInputStream(path)){
                var imported=PaintImages.read(stream,4096,false);
                canvas.checkpoint();canvas.load(imported,false);missing=false;waiting=false;
                custom();dirty=true;status=label("hd_imported",imported.getWidth(),imported.getHeight(),SIZE,SIZE);
            }
        }catch(IOException | RuntimeException e){status=label("hd_invalid");}
    }
    @Override public void onFilesDrop(List<Path> paths){if((ready() || missing) && paths.size()==1)importImage(paths.get(0));}

    private double span(){return SIZE/zoom;}
    private double px(double x){return net.minecraft.util.Mth.clamp(left+(x-originX)*span()/view,0,SIZE-1);}
    private double py(double y){return net.minecraft.util.Mth.clamp(top+(y-originY)*span()/view,0,SIZE-1);}
    private double sx(double x){return originX+(x-left)*view/span();}
    private double sy(double y){return originY+(y-top)*view/span();}
    private boolean inside(double x,double y){return x>=originX && y>=originY && x<originX+view && y<originY+view;}
    private void clampView(){left=net.minecraft.util.Mth.clamp(left,0,SIZE-span());top=net.minecraft.util.Mth.clamp(top,0,SIZE-span());dirty=true;}
    @Override public boolean mouseScrolled(double x,double y,double vertical){
        if(!inside(x,y) || vertical==0)return super.mouseScrolled(x,y,vertical);
        double ax=px(x),ay=py(y);
        zoom=net.minecraft.util.Mth.clamp(zoom*Math.pow(1.5,vertical),1,64);
        left=ax-(x-originX)*span()/view;top=ay-(y-originY)*span()/view;clampView();return true;
    }
    @Override public boolean mouseClicked(double mx,double my,int b){
        if(!inside(mx,my))return super.mouseClicked(mx,my,b);
        setFocused(null);if(!ready())return true;
        int x=(int)px(mx),y=(int)py(my);
        if(b==2){drag=2;return true;}
        if(b!=0 && b!=1)return false;
        status=Component.empty();
        if(canvas.tool==PaintCanvas.Tool.BRUSH){
            if(!editable[y*SIZE+x]){status=label("locked");return true;}
            if(b==0 && !color.matches("[0-9a-fA-F]{6}")){status=label("invalid_color");return true;}
            canvas.checkpoint();previousX=x;previousY=y;drag=b;stroke(x,y,b);
        }else if(b==1){canvas.clearSelection();drag=-1;}
        else if(canvas.tool==PaintCanvas.Tool.PEN){
            if(canvas.nodes.size()>=3){
                var first=canvas.nodes.get(0);
                if(Math.hypot(mx-sx(first.x),my-sy(first.y))<=5 && canvas.closePen()){drag=-1;return true;}
            }
            if(canvas.nodes.isEmpty())canvas.clearSelection();
            canvas.nodes.add(new PaintCanvas.Node(x,y));drag=b;
        }else{canvas.startBox(x,y);drag=b;}
        return true;
    }
    private void stroke(int x,int y,int b){
        int ink=b==1?0:0xff000000|Integer.parseInt(color,16);
        canvas.stroke(previousX,previousY,x,y,ink,editable);
        previousX=x;previousY=y;custom();dirty=true;
    }
    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy){
        if(drag<0 || drag!=button || !ready())return super.mouseDragged(mx,my,button,dx,dy);
        if(drag==2){left-=dx*span()/view;top-=dy*span()/view;clampView();return true;}
        int x=(int)px(mx),y=(int)py(my);
        if(canvas.tool==PaintCanvas.Tool.PEN && !canvas.nodes.isEmpty()){
            var n=canvas.nodes.get(canvas.nodes.size()-1);n.dx=x-n.x;n.dy=y-n.y;
        }else if(canvas.tool==PaintCanvas.Tool.BRUSH)stroke(x,y,button);
        else canvas.box(x,y);
        return true;
    }
    @Override public boolean mouseReleased(double x,double y,int b){
        if(drag==b){drag=-1;return true;}return super.mouseReleased(x,y,b);
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(field.isFocused() && key!=GLFW.GLFW_KEY_ESCAPE)return super.keyPressed(key,scan,mods);
        if(key==GLFW.GLFW_KEY_ENTER && canvas.tool==PaintCanvas.Tool.PEN){canvas.closePen();return true;}
        if(key==GLFW.GLFW_KEY_BACKSPACE && !canvas.nodes.isEmpty()){canvas.nodes.remove(canvas.nodes.size()-1);return true;}
        if(key==GLFW.GLFW_KEY_ESCAPE && (!canvas.nodes.isEmpty() || canvas.selection!=null)){canvas.clearSelection();return true;}
        if(hasControlDown() && key==GLFW.GLFW_KEY_Z){undo();return true;}
        if(hasControlDown() && key==GLFW.GLFW_KEY_S && ready()){dialog(true,false);return true;}
        if(key==GLFW.GLFW_KEY_HOME){zoom=1;left=top=0;dirty=true;return true;}
        return super.keyPressed(key,scan,mods);
    }
    private void updatePreview(){
        if(!dirty || preview==null)return;
        var pixels=preview.getPixels();int res=pixels.getWidth();var art=PaintCanvas.pixels(canvas.image);
        for(int y=0;y<res;y++){
            int row=Math.min(SIZE-1,(int)(top+(y+.5)*span()/res))*SIZE;
            for(int x=0;x<res;x++){
                int i=row+Math.min(SIZE-1,(int)(left+(x+.5)*span()/res)),ink=art[i],bg=guide[i];
                int a=ink>>>24;if(!editable[i])a=a/3;
                int color=0xff000000;
                for(int k=0;k<=16;k+=8)color|=(((ink>>k&255)*a+(bg>>k&255)*(255-a))/255)<<k;
                pixels.setPixelRGBA(x,y,swap(color));
            }
        }
        preview.upload();dirty=false;
    }
    private void line(GuiGraphics g,double ax,double ay,double bx,double by,int color){
        var pose=g.pose();pose.pushPose();pose.translate(sx(ax),sy(ay),0);
        double dx=sx(bx)-sx(ax),dy=sy(by)-sy(ay);
        pose.mulPose(Axis.ZP.rotation((float)Math.atan2(dy,dx)));g.fill(0,0,(int)Math.ceil(Math.hypot(dx,dy)),1,color);pose.popPose();
    }
    private void outline(GuiGraphics g,Shape shape){
        var it=shape.getPathIterator(null,Math.max(.3,span()/view*.5));double[] c=new double[6];double x=0,y=0,startX=0,startY=0;
        while(!it.isDone()){
            int type=it.currentSegment(c);
            if(type==PathIterator.SEG_MOVETO){startX=x=c[0];startY=y=c[1];}
            else{double nx=type==PathIterator.SEG_CLOSE?startX:c[0],ny=type==PathIterator.SEG_CLOSE?startY:c[1];line(g,x,y,nx,ny,0xffffdb70);x=nx;y=ny;}
            it.next();
        }
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        g.fill(0,0,width,height,0xf317191b);
        g.drawString(font,title,originX,8,-1);
        String scale=SIZE+" × "+SIZE+"   "+Math.round(zoom*100)+"%";
        g.drawString(font,scale,originX+view-font.width(scale),9,0xffb5bdc2);
        updatePreview();
        if(preview!=null){int res=preview.getPixels().getWidth();g.blit(previewId,originX,originY,view,view,0f,0f,res,res,res,res);}
        g.enableScissor(originX,originY,originX+view,originY+view);
        if(canvas.selection!=null)outline(g,canvas.selection);
        if(!canvas.nodes.isEmpty()){
            outline(g,canvas.path(false));
            for(var n:canvas.nodes){
                if(n.dx!=0 || n.dy!=0){
                    line(g,n.x-n.dx,n.y-n.dy,n.x+n.dx,n.y+n.dy,0xff75b5bd);
                    int hx=(int)sx(n.x+n.dx),hy=(int)sy(n.y+n.dy);g.fill(hx-1,hy-1,hx+2,hy+2,0xff75b5bd);
                }
                int x=(int)sx(n.x),y=(int)sy(n.y);g.fill(x-1,y-1,x+2,y+2,-1);
            }
        }
        g.disableScissor();
        for(var entry:tools.entrySet())entry.getValue().active=ready() && canvas.tool!=entry.getKey();
        saveSelection.active=crop.active=ready() && canvas.selection!=null;undo.active=ready() && canvas.canUndo();apply.active=ready();
        super.render(g,mx,my,dt);
        int mid=(field.getX()+field.getWidth()+width-8)/2;
        g.drawCenteredString(font,Integer.toString(canvas.brush),mid,92,0xffdddddd);
        Component help=status.getString().isBlank()?label(canvas.tool==PaintCanvas.Tool.PEN?"pen_hint":"hd_hint"):status;
        g.drawWordWrap(font,help,originX,height-27,width-2*originX,0xffdddddd);
    }
    private void releasePreview(){if(previewId!=null){minecraft.getTextureManager().release(previewId);previewId=null;preview=null;}}
    @Override public void removed(){releasePreview();super.removed();}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g){}
}
