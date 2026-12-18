package dev.junran.gunworkshop.studio;

import java.io.IOException;
import java.util.function.ToIntFunction;
import net.minecraft.resources.ResourceLocation;
import dev.junran.gunworkshop.studio.StudioDisplay.Source;

/** Editable lettering, in percentages of the selected display window. No baked glyph atlas. */
public record DisplayLettering(String name,String content,String font,String color,int size,
                              Align align,int x,int y,int width,int height,int pageTicks,boolean paletteInk) {
    public enum Align {
        LEFT("左对齐"), CENTER("居中"), RIGHT("右对齐");
        public final String label; Align(String label){this.label=label;}
    }
    public static DisplayLettering initial(){return new DisplayLettering("余量读数","剩余 {余弹} / {容量}","minecraft:default","D6F2E7",20,Align.LEFT,5,8,90,80,50,false);}
    public DisplayLettering named(String n){return new DisplayLettering(n,content,font,color,size,align,x,y,width,height,pageTicks,paletteInk);}
    public static String key(Source s){return switch(s){
        case AMMO->"余弹";case CAPACITY->"容量";case RESERVE->"备弹";case FUEL->"燃料";case RELOAD->"换弹";case AMMO_PERCENT->"余弹比例";case FUEL_PERCENT->"燃料比例";};}
    public void check() throws IOException {
        if(name==null||name.isBlank()||name.length()>48)throw new IOException("图层名需为 1–48 字");
        if(content==null||content.isBlank()||content.length()>240)throw new IOException("请输入文字，最多 240 字");
        if(content.codePoints().anyMatch(c->(Character.isISOControl(c)&&c!='\n')||c==0xa7))throw new IOException("文字含控制字符，请用排版设置修改颜色");
        if(font==null||font.length()>180||ResourceLocation.tryParse(font)==null)throw new IOException("字体请填 命名空间:名称");
        if(color==null||!color.matches("(?i)[0-9a-f]{6}"))throw new IOException("字色需为六位十六进制，例如 D6F2E7");
        if(align==null||size<4||size>100)throw new IOException("字号按窗高填写，范围 4–100%");
        if(x<0||y<0||width<1||height<1||x>100-width||y>100-height||width>100||height>100)throw new IOException("文字框须完全位于窗口内（0–100%）");
        if(pageTicks<5||pageTicks>1200)throw new IOException("每页停留时间为 5–1200 刻");
        expand(null);
    }
    private String expand(ToIntFunction<Source> read) throws IOException {
        StringBuilder out=new StringBuilder();
        for(int i=0;i<content.length();){
            char c=content.charAt(i++);if(c=='}')throw new IOException("多余的 }");if(c!='{'){out.append(c);continue;}
            int end=content.indexOf('}',i);if(end<0)throw new IOException("读数标记缺少 }");
            var k=content.substring(i,end);Source found=null;for(var s:Source.values())if(key(s).equals(k)){found=s;break;}
            if(found==null)throw new IOException("未知读数："+k);
            if(read!=null){int n=read.applyAsInt(found);
                if(n<0)out.append('—');else if(found==Source.RELOAD)out.append(n>0?"换弹中":"就绪");else {out.append(n);if(found==Source.AMMO_PERCENT||found==Source.FUEL_PERCENT)out.append('%');}}
            i=end+1;
        }
        return out.toString();
    }
    public String resolve(ToIntFunction<Source> read){try{return expand(read);}catch(IOException ex){throw new IllegalArgumentException(ex);}}
}
