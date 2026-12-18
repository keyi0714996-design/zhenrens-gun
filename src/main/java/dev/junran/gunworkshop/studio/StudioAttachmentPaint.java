package dev.junran.gunworkshop.studio;

import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;

/** Named, non-destructive face selections that bake into an ordinary native attachment skin. */
public final class StudioAttachmentPaint {
  private StudioAttachmentPaint(){}

  public static final class Book {
    public String mesh="";
    public List<Zone> zones=new ArrayList<>();
    public Book copy(){return StudioModel.JSON.fromJson(StudioModel.JSON.toJsonTree(this),Book.class);}
  }
  public static final class Zone {
    public String color="#bf6f43";
    public int opacity=100;
    public boolean shade=true;
    public StudioAreas.Layer faces=new StudioAreas.Layer();
    public Zone(){faces.mode=StudioAreas.Mode.PAINT;faces.name="新选区";}
  }
  static boolean active(Book book){return book!=null&&book.zones!=null&&!book.zones.isEmpty();}
  static void validate(Book book,String mesh)throws IOException{
    if(book==null)return;
    if(book.zones==null||book.zones.size()>16)throw new IOException("每套外观最多 16 个涂装区");
    if(active(book)&&!mesh.equals(book.mesh))throw new IOException("涂装区属于旧模型，请删除旧选区后再替换模型");
    var names=new HashSet<String>();
    for(var zone:book.zones){
      if(zone==null||zone.faces==null||zone.faces.mode!=StudioAreas.Mode.PAINT
          ||zone.faces.name==null||zone.faces.name.isBlank()||zone.faces.name.length()>40||!names.add(zone.faces.name.strip())
          ||zone.faces.members==null||zone.faces.members.isEmpty()||zone.faces.members.size()>150000)
        throw new IOException("检查涂装区名称与选面：名称不可重复，每区至少选一个面");
      if(zone.color==null||!zone.color.matches("#[a-fA-F0-9]{6}")||zone.opacity<0||zone.opacity>100)
        throw new IOException("请输入 #RRGGBB 格式的颜色及 0–100 的强度："+zone.faces.name);
    }
  }
  public static byte[] bake(StudioLayout layout,String mesh,Book book)throws IOException{
    validate(book,mesh);
    if(!active(book))return layout.source.png();
    var known=new HashSet<String>();for(var face:layout.faces)known.add(face.key());
    var total=new BitSet();int w=layout.tex.getWidth(),h=layout.tex.getHeight();
    var image=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
    int[] pixels=layout.tex.getRGB(0,0,w,h,null,0,w);
    for(var zone:book.zones){
      if(!known.containsAll(zone.faces.members))throw new IOException("涂装区「"+zone.faces.name+"」含已不存在的面");
      var mask=StudioAreas.marked(layout,zone.faces);
      if(mask.isEmpty())throw new IOException("涂装区「"+zone.faces.name+"」没有有效的贴图像素");
      if(mask.intersects(total))throw new IOException("涂装区「"+zone.faces.name+"」与其他选区共用纹素，请合并");
      for(var face:layout.faces)if(!zone.faces.members.contains(face.key())&&StudioAreas.hits(mask,layout,face))
        throw new IOException("「"+zone.faces.name+"」与未选面共用纹素，请先加入共用面");
      total.or(mask);
      int color=Integer.parseInt(zone.color.substring(1),16);
      for(int i=mask.nextSetBit(0);i>=0;i=mask.nextSetBit(i+1))pixels[i]=tint(pixels[i],color,zone.opacity,zone.shade);
    }
    image.setRGB(0,0,w,h,pixels,0,w);
    var out=new ByteArrayOutputStream();ImageIO.write(image,"png",out);return out.toByteArray();
  }
  private static int tint(int original,int color,int opacity,boolean shade){
    if((original>>>24)==0||opacity==0)return original;
    int r=original>>16&255,g=original>>8&255,b=original&255;
    double light=shade?(.2126*r+.7152*g+.0722*b)/255:1;
    int result=original&0xff000000;
    for(int shift=0;shift<=16;shift+=8){
      double before=original>>shift&255,after=(color>>shift&255)*light;
      result|=(int)Math.round(before+(after-before)*opacity/100)<<shift;
    }
    return result;
  }
}
