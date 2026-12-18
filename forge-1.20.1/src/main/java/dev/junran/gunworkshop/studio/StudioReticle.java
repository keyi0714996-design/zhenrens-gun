package dev.junran.gunworkshop.studio;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

/** Per-weapon screenspace artwork. Pixel coordinates are relative to SBW's live reticle origin. */
public final class StudioReticle {
  public static final String DIR="workshop_reticles";
  public enum Mode { NATIVE("沿用卓越"), CUSTOM("自定义"), HIDDEN("隐藏"); public final String label;Mode(String s){label=s;} }
  public enum Shape { DOT("中心点"), CROSS("四向线"), RING("圆环"), COUNT("余弹数字"), IMAGE("PNG 图案"); public final String label;Shape(String s){label=s;} }
  public enum When { ALWAYS("始终"), EMPTY("空仓"), LOADED("有弹"), RELOAD("换弹中");public final String label;When(String s){label=s;}
    public boolean matches(int ammo,boolean reload){return switch(this){case ALWAYS->true;case EMPTY->ammo==0;case LOADED->ammo>0;case RELOAD->reload;};}}
  public static final class Layer {
    public Shape shape=Shape.DOT;public When when=When.ALWAYS;
    public String color="FFFFFF",image="";
    public int x,y,size=5,alpha=255;public boolean spread;
    public void validate()throws IOException{
      if(shape==null||when==null||x< -256||x>256||y< -256||y>256||size<1||size>128||alpha<0||alpha>255||
          color==null||!color.matches("[0-9a-fA-F]{6}")||image==null||!image.isEmpty()&&!image.matches("[0-9a-f]{64}"))
        throw new IOException("检查图层：坐标 ±256、尺寸 1–128、透明度 0–255、六位色值");
      if(shape==Shape.IMAGE&&image.isEmpty())throw new IOException("请为 PNG 图层选择图片");
    }
  }
  public static final class Page {
    public Mode mode=Mode.NATIVE;public List<Layer> layers=new ArrayList<>();
    void validate()throws IOException{
      if(mode==null||layers==null||layers.size()>12)throw new IOException("每个视图最多 12 个图层");
      for(var l:layers){if(l==null)throw new IOException("图层损坏");l.validate();}
    }
  }
  public static final class Layout {
    public Page hip=new Page(),aim=new Page();
    public boolean inherited(){return hip.mode==Mode.NATIVE&&aim.mode==Mode.NATIVE;}
    public void validate()throws IOException{if(hip==null||aim==null)throw new IOException("缺少腰持或机瞄视图");hip.validate();aim.validate();}
    public Set<String> images(){var keys=new TreeSet<String>();for(var p:List.of(hip,aim))for(var l:p.layers)if(l.shape==Shape.IMAGE)keys.add(l.image);return keys;}
  }
  public static final class Book {
    public Layout layout=new Layout();
    // The draft owns its image bytes; the published layout only refers to resource names.
    public Map<String,String> images=new TreeMap<>();
    public void validate()throws IOException{
      if(layout==null||images==null||images.size()>12)throw new IOException("每把枪最多 12 张不同的准心图片");
      layout.validate();for(String key:layout.images())bytes(key);
    }
    public byte[] bytes(String key)throws IOException{return imageBytes(images,key);}
    public String importImage(Path p)throws IOException{return addImage(images,p);}
    public void compact(){images.keySet().retainAll(layout.images());}
  }
  static byte[] imageBytes(Map<String,String> images,String key)throws IOException{
      String encoded=images.get(key);
      if(encoded==null||encoded.length()>262144)throw new IOException("准心图片缺失或过大");
      try{var data=Base64.getDecoder().decode(encoded);if(!StudioAreas.hash(data).equals(key))throw new IOException("准心图片与登记内容不符");dimensions(data);return data;}
      catch(IllegalArgumentException ex){throw new IOException("准心图片损坏",ex);}
    }
  static String addImage(Map<String,String> images,Path p)throws IOException{
      if(!Files.isRegularFile(p)||Files.size(p)>196608)throw new IOException("请选择 192 KiB 以内的 PNG");
      byte[] b;try(var in=Files.newInputStream(p)){b=in.readNBytes(196609);}
      dimensions(b);String key=StudioAreas.hash(b);
      if(!images.containsKey(key)&&images.size()>=12)throw new IOException("已达到 12 张图片上限，请先移除不用的图层");
      images.put(key,Base64.getEncoder().encodeToString(b));return key;
    }
  public static int[] dimensions(byte[] bytes)throws IOException{
    if(bytes.length<33||bytes.length>196608||java.nio.ByteBuffer.wrap(bytes).getLong()!=0x89504e470d0a1a0aL)throw new IOException("请选择有效的透明 PNG，最大 192 KiB");
    try(var in=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))){var readers=ImageIO.getImageReaders(in);if(!readers.hasNext())throw new IOException("PNG 无法读取");
      var r=readers.next();try{r.setInput(in);int w=r.getWidth(0),h=r.getHeight(0);if(w<1||h<1||w>512||h>512)throw new IOException("图片的每边须在 1–512 像素之间");
        r.read(0);return new int[]{w,h};}finally{r.dispose();}}
  }
  public static String texture(String hash){return "textures/workshop/reticles/"+hash+".png";}
  static void publish(Book book,String ns,String id,Map<String,byte[]> files)throws IOException{
    if(book==null)return;book.validate();if(book.layout.inherited())return;
    var layout=StudioModel.JSON.fromJson(StudioModel.JSON.toJsonTree(book.layout),Layout.class);
    for(Page p:List.of(layout.hip,layout.aim))if(p.mode!=Mode.CUSTOM)p.layers.clear();
    for(String hash:layout.images())files.put("assets/"+ns+"/"+texture(hash),book.bytes(hash));
    NativeStudio.put(files,"assets/"+ns+"/"+DIR+"/"+id+".json",layout);
  }
}
