package dev.junran.gunworkshop.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.studio.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.joml.*;
import java.util.*;
import java.util.function.ToIntFunction;
import java.lang.Math;

/** One font layout for the property editor, composition preview, and animated model face. */
public final class LetterArt {
    final DisplayLettering spec;
    final Style style;
    final int color;
    String cached;
    double aspect;
    List<FormattedCharSequence> lines=List.of();
    int perPage=1;
    float unit;
    public LetterArt(DisplayLettering spec){
        this.spec=spec;style=Style.EMPTY.withFont(new ResourceLocation(spec.font()));color=0xff000000|Integer.parseInt(spec.color(),16);
    }
    static long time(){var world=Minecraft.getInstance().level;return world==null?net.minecraft.Util.getMillis()/50:world.getGameTime();}
    public void layout(double ar,ToIntFunction<StudioDisplay.Source> read){
        String text=spec.resolve(read);
        if(text.equals(cached)&&Math.abs(ar-aspect)<1e-5)return;
        cached=text;aspect=ar;
        var font=Minecraft.getInstance().font;
        float boxWidth=(float)(ar*spec.width()/100),boxHeight=spec.height()/100f;
        // If a box is exceptionally narrow, fit one whole glyph instead of cutting it.
        int widest=text.codePoints().filter(c->c!='\n').map(c->font.width(Component.literal(Character.toString(c)).setStyle(style))).max().orElse(1);
        unit=Math.min(Math.min(spec.size()/100f,boxHeight)/font.lineHeight,boxWidth/Math.max(1,widest));
        int maxWidth=Math.max(1,(int)Math.floor(boxWidth/unit+1e-4));
        lines=font.split(Component.literal(text).setStyle(style),maxWidth);
        perPage=Math.max(1,(int)Math.floor(boxHeight/(font.lineHeight*unit)+1e-4));
    }
    public int pages(){return Math.max(1,(lines.size()+perPage-1)/perPage);}
    int page(long ticks){return (int)Math.floorMod(ticks/spec.pageTicks(),(long)pages());}
    interface Draw {void line(FormattedCharSequence text,float x,float y);}
    void visit(int page,Draw draw){
        var font=Minecraft.getInstance().font;
        int from=net.minecraft.util.Mth.clamp(page,0,pages()-1)*perPage;
        for(int i=from;i<Math.min(from+perPage,lines.size());i++){
            var line=lines.get(i);float room=(float)(aspect*spec.width()/100)/unit-font.width(line);
            float delta=switch(spec.align()){case LEFT->0;case CENTER->room*.5f;case RIGHT->room;};
            draw.line(line,(float)(aspect*spec.x()/100)/unit+Math.max(0,delta),spec.y()/100f/unit+(i-from)*font.lineHeight);
        }
    }
    public int ink(DisplayGauge.Palette palette,double ratio){
        return spec.paletteInk()&&palette!=null&&ratio>=0?palette.at(ratio):color;
    }
    public void gui(GuiGraphics g,int x,int y,int w,int h,ToIntFunction<StudioDisplay.Source> read,int chosen,int ink){
        if(w<1||h<1)return;layout(w/(double)h,read);
        if((ink>>>24)<4)return; // The native text API otherwise promotes tiny alpha values to opaque.
        var pose=g.pose();pose.pushPose();pose.translate(x,y,0);pose.scale(h*unit,h*unit,1);
        visit(chosen<0?page(time()):chosen,(line,px,py)->{
            pose.pushPose();pose.translate(px,py,0);g.drawString(Minecraft.getInstance().font,line,0,0,ink,false);pose.popPose();
        });pose.popPose();
    }
    void model(PoseStack.Pose frame,Vector3f origin,Vector3f right,Vector3f down,Vector3f normal,MultiBufferSource buffers,
               int light,ToIntFunction<StudioDisplay.Source> read,int ink){
        if((ink>>>24)<4)return;
        float h=down.length();layout(right.length()/(double)h,read);
        float scale=unit*h;
        var local=new Matrix4f().setColumn(0,new Vector4f(new Vector3f(right).normalize(scale),0))
                .setColumn(1,new Vector4f(new Vector3f(down).mul(unit),0))
                .setColumn(2,new Vector4f(new Vector3f(normal).mul(scale),0)).setColumn(3,new Vector4f(origin,1));
        var matrix=new Matrix4f(frame.pose()).mul(local);var font=Minecraft.getInstance().font;
        visit(page(time()),(line,x,y)->font.drawInBatch(line,x,y,ink,false,matrix,buffers,Font.DisplayMode.NORMAL,0,light));
    }
}
