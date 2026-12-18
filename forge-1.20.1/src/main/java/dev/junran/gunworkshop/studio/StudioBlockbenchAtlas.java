package dev.junran.gunworkshop.studio;

import static dev.junran.gunworkshop.studio.StudioModel.*;

import com.google.gson.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.*;
import javax.imageio.ImageIO;

/** Packs color maps at their original pixel density; UVs, rather than images, are resized. */
final class StudioBlockbenchAtlas {
  private static final int EDGE=1,MAX_EDGE=8192,MAX_PIXELS=16_777_216;
  private static final class Tile {
    final BufferedImage image;
    final int u,v;
    final String name;
    int x,y;
    Tile(BufferedImage image,int u,int v,String name){this.image=image;this.u=u;this.v=v;this.name=name;}
    int w(){return image.getWidth()+2*EDGE;}
    int h(){return image.getHeight()+2*EDGE;}
  }
  final int width,height;
  private final List<Tile> tiles;

  StudioBlockbenchAtlas(JsonObject project,Path path,StudioSource.Reader reader)throws IOException{
    var textures=arr(project,"textures");
    if(textures.size()>32)throw new IOException("每个 Blockbench 模型最多合并 32 张贴图");
    var resolution=project.getAsJsonObject("resolution");
    var input=new ArrayList<Tile>();
    long area=0;
    for(var e:textures){
      var t=e.getAsJsonObject();
      String name=text(t,"name","贴图 "+(input.size()+1));
      var channel=text(t,"pbr_channel","color");
      var mode=text(t,"render_mode","default");
      if((!channel.isEmpty()&&!channel.equals("color"))||(!mode.isEmpty()&&!mode.equals("default")))
        throw new IOException("多贴图导入只合并普通颜色图；请分开处理材质「"+name+"」的发光或 PBR 层");
      byte[] data=StudioModel.bbTexture(t,path,reader);
      ByteBuffer dims=ByteBuffer.wrap(data);
      int w=dims.getInt(16),h=dims.getInt(20);
      area+=(long)(w+2*EDGE)*(h+2*EDGE);
      if(area>MAX_PIXELS||w+2*EDGE>MAX_EDGE||h+2*EDGE>MAX_EDGE)throw tooLarge();
      int u=uvSize(t,resolution,"uv_width","width"),v=uvSize(t,resolution,"uv_height","height");
      input.add(new Tile(ImageIO.read(new ByteArrayInputStream(data)),u,v,name));
    }
    tiles=List.copyOf(input);
    var sorted=new ArrayList<>(tiles);
    sorted.sort(Comparator.comparingInt(Tile::h).reversed());
    int widest=tiles.stream().mapToInt(Tile::w).max().orElseThrow();
    int bestW=0,bestH=0;
    // Try several shelf widths, keeping the smallest result and preferring a square on ties.
    var widths=new TreeSet<Integer>();
    widths.add(widest);widths.add(Math.max(widest,(int)Math.ceil(Math.sqrt(area))));
    for(int w=1;w<=MAX_EDGE;w*=2)if(w>=widest)widths.add(w);
    for(int w:widths){
      int[] bounds=pack(sorted,w);
      long pixels=(long)bounds[0]*bounds[1],best=(long)bestW*bestH;
      if(bounds[1]<=MAX_EDGE&&pixels<=MAX_PIXELS&&
         (best==0||pixels<best||(pixels==best&&Math.max(bounds[0],bounds[1])<Math.max(bestW,bestH)))){
        bestW=bounds[0];bestH=bounds[1];
      }
    }
    if(bestW==0)throw tooLarge();
    pack(sorted,bestW);
    width=bestW;height=bestH;
  }

  private static int uvSize(JsonObject t,JsonObject resolution,String key,String fallback)throws IOException{
    var raw=t.get(key);
    if(raw==null||raw.isJsonNull())raw=resolution==null?null:resolution.get(fallback);
    double n=raw==null?0:raw.getAsDouble();
    if(!Double.isFinite(n)||n<1||n>MAX_EDGE||n!=Math.rint(n))throw new IOException("Blockbench 贴图的 UV 尺寸无效");
    return (int)n;
  }

  private static IOException tooLarge(){return new IOException("合成图集超过 8192 边长或 1600 万像素限制，请缩小贴图");}

  private static int[] pack(List<Tile> sorted,int limit){
    int x=0,y=0,row=0,max=0;
    for(var tile:sorted){
      if(x+tile.w()>limit){y+=row;row=0;x=0;}
      tile.x=x+EDGE;tile.y=y+EDGE;
      x+=tile.w();row=Math.max(row,tile.h());max=Math.max(max,x);
    }
    return new int[]{max,y+row};
  }

  void map(JsonObject destination,JsonObject source,String element,String side)throws IOException{
    var ref=source==null?null:source.get("texture");
    int index=0;
    if(ref!=null){
      if(!ref.isJsonPrimitive())throw new IOException("无效贴图编号："+element+" / "+side);
      var value=ref.getAsJsonPrimitive();
      if(!value.isBoolean()){
        try{index=Integer.parseInt(value.getAsString());}
        catch(NumberFormatException e){throw new IOException("无效贴图编号："+element+" / "+side);}
      }
    }
    if(index<0||index>=tiles.size())throw new IOException("贴图编号 "+index+" 不存在："+element+" / "+side);
    var tile=tiles.get(index);
    var p=arr(destination,"uv");var d=arr(destination,"uv_size");
    double x=p.get(0).getAsDouble(),y=p.get(1).getAsDouble(),
        dx=d.get(0).getAsDouble(),dy=d.get(1).getAsDouble();
    if(!inside(x,tile.u)||!inside(x+dx,tile.u)||!inside(y,tile.v)||!inside(y+dy,tile.v))
      throw new IOException("UV 超出贴图「"+tile.name+"」："+element+" / "+side+"；请先烘焙或移回贴图范围");
    double sx=(double)tile.image.getWidth()/tile.u,sy=(double)tile.image.getHeight()/tile.v;
    destination.add("uv",JSON.toJsonTree(new double[]{tile.x+x*sx,tile.y+y*sy}));
    destination.add("uv_size",JSON.toJsonTree(new double[]{dx*sx,dy*sy}));
  }

  private static boolean inside(double n,int max){return Double.isFinite(n)&&n>=-1e-5&&n<=max+1e-5;}

  byte[] texture(String override,StudioSource.Reader reader)throws IOException{
    if(!override.isBlank()){
      byte[] data=StudioModel.png(reader.read(Path.of(override)));
      ByteBuffer header=ByteBuffer.wrap(data);
      if(header.getInt(16)!=width||header.getInt(20)!=height)
        throw new IOException("替换 PNG 必须与合成图集同为 "+width+" × "+height+" 像素；留空即可自动合并原贴图");
      return data;
    }
    var image=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
    for(var tile:tiles){
      int w=tile.image.getWidth(),h=tile.image.getHeight();
      var row=new int[w+2*EDGE];
      for(int y=-EDGE;y<h+EDGE;y++){
        tile.image.getRGB(0,net.minecraft.util.Mth.clamp(y,0,h-1),w,1,row,EDGE,row.length);
        Arrays.fill(row,0,EDGE,row[EDGE]);Arrays.fill(row,EDGE+w,row.length,row[EDGE+w-1]);
        image.setRGB(tile.x-EDGE,tile.y+y,row.length,1,row,0,row.length);
      }
    }
    var out=new ByteArrayOutputStream();
    ImageIO.write(image,"png",out);
    if(out.size()>32*1024*1024)throw new IOException("合成 PNG 超过 32 MiB，请缩小贴图");
    return out.toByteArray();
  }
}
