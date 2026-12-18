package dev.junran.gunworkshop.studio;

import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

/** Screen anchors refer to the same normalized point on the widget and on the GUI. */
public final class StudioHud {
  public static final String DIR="workshop_hud";
  public enum Mode {NATIVE("沿用卓越"), CUSTOM("替换弹药栏"), EXTRA("叠加到原栏"), OFF("隐藏弹药栏");public final String label;Mode(String s){label=s;}}
  public enum Kind {AMMO("余弹"),RESERVE("备弹"),CAPACITY("容量"),NAME("武器名"),AMMO_NAME("弹种"),MODE("射击模式"),ICON("武器剪影"),METER("余量条"),TEXT("文字"),PANEL("色块"),IMAGE("PNG 图案");public final String label;Kind(String s){label=s;}}
  public enum When {ALWAYS("始终"),LOADED("有弹"),EMPTY("空仓"),LOW("低弹量"),RELOAD("装填中"),ADS("机瞄"),HIP("腰持");public final String label;When(String s){label=s;}
    public boolean test(int ammo,int max,boolean reload,boolean aim){return switch(this){case ALWAYS->true;case LOADED->ammo>0;case EMPTY->ammo==0;case LOW->max>0&&ammo>0&&ammo*4L<=max;case RELOAD->reload;case ADS->aim;case HIP->!aim;};}}
  public static final String[] ANCHORS={"左上","上中","右上","左中","居中","右中","左下","下中","右下"};
  public static final class Layer {
    public Kind kind=Kind.AMMO;public When when=When.ALWAYS;public String text="",color="FFFFFF",image="";
    public int anchor=8,x=-16,y=-24,w=36,h=12,alpha=255;
    public int px(int width,boolean mirror){int pos=(width-w)*(anchor%3)/2+x;return mirror?width-w-pos:pos;}
    public int py(int height){return (height-h)*(anchor/3)/2+y;}
    public void validate()throws IOException{if(kind==null||when==null||anchor<0||anchor>8||Math.abs((long)x)>2048||Math.abs((long)y)>2048||w<1||w>512||h<1||h>256||alpha<0||alpha>255||color==null||!color.matches("[0-9a-fA-F]{6}")||text==null||text.length()>96||image==null||!image.isEmpty()&&!image.matches("[0-9a-f]{64}")||kind==Kind.IMAGE&&image.isEmpty())throw new IOException("检查图层尺寸、位置、色值与 PNG");}
  }
  public static final class Layout {
    public Mode mode=Mode.NATIVE;public List<Layer> layers=new ArrayList<>();
    public boolean visible(){return mode==Mode.CUSTOM||mode==Mode.EXTRA;}
    public void validate()throws IOException{if(mode==null||layers==null||layers.size()>24)throw new IOException("每种武器最多 24 层");for(var l:layers){if(l==null)throw new IOException("缺少图层");l.validate();}}
    public Set<String> images(){var out=new TreeSet<String>();for(var l:layers)if(l.kind==Kind.IMAGE)out.add(l.image);return out;}
    public boolean icon(){return layers.stream().anyMatch(l->l.kind==Kind.ICON);}
    public void preset(){layers.clear();mode=Mode.CUSTOM;
      put(Kind.PANEL,-13,-16,110,42,"192129",200);put(Kind.ICON,-65,-30,52,19,"C7D8DE",255);
      put(Kind.AMMO,-19,-35,41,16,"F2F5F7",255);put(Kind.RESERVE,-19,-23,38,9,"A7B8C1",255);
      put(Kind.METER,-20,-19,95,2,"79CBB3",255);}
    public Layer put(Kind k,int x,int y,int w,int h,String color,int alpha){var l=new Layer();l.kind=k;l.x=x;l.y=y;l.w=w;l.h=h;l.color=color;l.alpha=alpha;layers.add(l);return l;}
  }
  public static final class Book{
    public Layout layout=new Layout();public Map<String,String> images=new TreeMap<>();
    public byte[] bytes(String key)throws IOException{return StudioReticle.imageBytes(images,key);}
    public String image(Path path)throws IOException{return StudioReticle.addImage(images,path);}
    public void compact(){images.keySet().retainAll(layout.images());}
    public void validate()throws IOException{if(layout==null||images==null||images.size()>12)throw new IOException("HUD 图片或布局无效");layout.validate();for(var k:layout.images())bytes(k);}
  }
  public static String art(String key){return "textures/workshop/hud/"+key+".png";}
  public static String icon(String gun){return "textures/workshop/hud_icons/"+gun+".png";}
  public static byte[] silhouette(StudioLayout geometry)throws IOException{
    var p=StudioPicking.image(geometry,0,192,80,null);int x0=p.width(),y0=p.height(),x1=-1,y1=-1;
    for(int y=0;y<p.height();y++)for(int x=0;x<p.width();x++)if(p.hit(x,y)>=0){x0=Math.min(x0,x);x1=Math.max(x1,x);y0=Math.min(y0,y);y1=Math.max(y1,y);}
    if(x1<x0)throw new IOException("模型侧视没有可见轮廓");
    var im=new BufferedImage(x1-x0+1,y1-y0+1,BufferedImage.TYPE_INT_ARGB);for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++)if(p.hit(x,y)>=0)im.setRGB(x-x0,y-y0,-1);
    var out=new ByteArrayOutputStream();ImageIO.write(im,"png",out);return out.toByteArray();
  }
  static void publish(Book b,String ns,String name,StudioModel.Asset model,Map<String,byte[]> files)throws IOException{
    if(b==null)return;b.validate();if(b.layout.mode==Mode.NATIVE)return;
    var l=b.layout;if(!l.visible()){l=new Layout();l.mode=b.layout.mode;}
    String base="assets/"+ns+"/";for(String key:l.images())files.put(base+art(key),b.bytes(key));
    if(l.icon())files.put(base+icon(name),silhouette(StudioLayout.attachment(model.geo(),model.png())));
    NativeStudio.put(files,base+DIR+"/"+name+".json",l);
  }
}
