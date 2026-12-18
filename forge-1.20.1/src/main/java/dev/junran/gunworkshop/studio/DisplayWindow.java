package dev.junran.gunworkshop.studio;

import java.awt.image.BufferedImage;
import java.io.IOException;
import org.joml.Vector3d;

/** Coordinates on the unturned face (0..1000), independent of atlas size and screen resolution. */
public final class DisplayWindow {
  public static final int UNIT = 1000;
  public static final Rect WHOLE = new Rect(0, 0, UNIT, UNIT);
  public record Rect(int left, int top, int right, int bottom) {
    public boolean valid() {return left >= 0 && top >= 0 && right <= UNIT && bottom <= UNIT && right > left && bottom > top;}
    public Rect move(int dx,int dy) {
      dx=net.minecraft.util.Mth.clamp(dx,-left,UNIT-right);dy=net.minecraft.util.Mth.clamp(dy,-top,UNIT-bottom);
      return new Rect(left+dx,top+dy,right+dx,bottom+dy);
    }
  }
  public record Face(BufferedImage image, double aspect) {}
  // Native quads have an outward winding; StudioLayout enumerates cube corners by source bits.
  private static final int[][] NATIVE_VERTEX={{2,1,0,3},{3,2,1,0},{2,1,0,3},{3,2,1,0},{2,1,0,3},{1,0,3,2}};
  static double[][] visualUv(StudioLayout l,StudioLayout.Face face)throws IOException{
    if(!face.key().contains("/cube/"))return face.uv();
    String key=face.key();int slash=key.lastIndexOf('/');
    int side=StudioModel.FACES.indexOf(key.substring(slash+1));
    var cube=StudioSizing.item(l.bones,"c:"+key.substring(0,slash));
    if(side<0||cube==null)throw new IOException("找不到方块面的贴图");
    // Engine reflects X for geometry: the physical source +X face gets the native WEST UVs.
    int material=side==2?3:side==3?2:side;
    var uv=cube.get("uv");
    com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.FaceItem nativeFace;
    if(uv!=null&&uv.isJsonObject()){
      var json=uv.getAsJsonObject().getAsJsonObject(StudioModel.FACES.get(material));
      if(json==null)throw new IOException("此面在游戏里没有贴图，请选另一面");
      nativeFace=StudioModel.JSON.fromJson(json,com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.FaceItem.class);
      if(nativeFace.getUv()==null||nativeFace.getUv().length!=2||nativeFace.getUvSize()==null||nativeFace.getUvSize().length!=2)
        throw new IOException("方块面贴图坐标不完整");
      if(nativeFace.getUvSize()[0]==0||nativeFace.getUvSize()[1]==0)throw new IOException("此面在游戏里不可见，请选另一面");
    }else{
      var rect=StudioSizing.boxRect(cube,l.bones.get(face.part()),StudioModel.vec(cube,"size"),material);
      nativeFace=new com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.FaceItem(
          new float[]{(float)rect[0],(float)rect[1]},new float[]{(float)rect[2],(float)rect[3]});
    }
    var flat=nativeFace.getRotatedUVs(l.tw,l.th);
    double[][] result=new double[4][2];
    for(int i=0;i<4;i++){int j=2*NATIVE_VERTEX[side][i];result[i][0]=flat[j];result[i][1]=flat[j+1];}
    return result;
  }

  // Preserve the basis previously used by full-face readouts, including Bedrock's reflected X.
  static int[] order(Vector3d[] vertices) {
    var world=new Vector3d[4];
    for(int j=0;j<4;j++){world[j]=new Vector3d(vertices[j]);world[j].x *= -1;}
    var n=new Vector3d(world[3]).sub(world[0]).cross(new Vector3d(world[1]).sub(world[0])).normalize();
    var up=Math.abs(n.y)>.95?new Vector3d(0,0,-1):new Vector3d(0,1,0);
    var right=up.cross(n,new Vector3d()).normalize();up=n.cross(right,new Vector3d());
    int best=0,step=1;double score=-100;
    for(int j=0;j<4;j++)for(int dir:new int[]{1,-1}){
      var h=new Vector3d(world[(j+dir+4)%4]).sub(world[j]).normalize();
      var v=new Vector3d(world[(j-dir+4)%4]).sub(world[j]).normalize();
      double test=h.dot(right)-v.dot(up);
      if(test>score){best=j;step=dir;score=test;}
    }
    return new int[]{best,Math.floorMod(best+step,4),Math.floorMod(best+2*step,4),Math.floorMod(best+3*step,4)};
  }

  static double[][] corners(Vector3d[] points,int[] order,Rect rect,int turn) {
    var a=points[order[0]];var x=new Vector3d(points[order[1]]).sub(a);var y=new Vector3d(points[order[3]]).sub(a);
    double[][] out=new double[4][3];
    for(int i=0;i<4;i++){
      int j=(i+turn)%4;
      Vector3d v=rect==null || rect.equals(WHOLE) ? points[order[j]]
          : new Vector3d(a).fma((j==0||j==3?rect.left:rect.right)/(double)UNIT,x)
            .fma((j<2?rect.top:rect.bottom)/(double)UNIT,y);
      out[i]=new double[]{v.x,v.y,v.z};
    }
    return out;
  }

  /** Sample the original UVs, retaining transparent texels and the original mesh triangle diagonal. */
  public static Face face(StudioLayout l,String key)throws IOException {
    int idx=StudioDisplay.faceIndex(l,key);
    if(idx<0)throw new IOException("找不到选中的面");
    var f=l.faces.get(idx);var vs=f.v();
    if(vs.length!=4 || new Vector3d(vs[0]).sub(vs[1]).add(vs[2]).sub(vs[3]).length()>1e-5)
      throw new IOException("请选择方块面或平行四边形面");
    var order=order(vs);var uv=visualUv(l,f);double aspect=vs[order[0]].distance(vs[order[1]])/vs[order[0]].distance(vs[order[3]]);
    if(!(aspect>0)||!Double.isFinite(aspect))throw new IOException("该面的尺寸无效");
    int w=resolution(uv[order[0]],uv[order[1]],uv[order[3]],uv[order[2]],l.tex),
        h=resolution(uv[order[0]],uv[order[3]],uv[order[1]],uv[order[2]],l.tex);
    var img=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
    // Work in the original face vertex order for the 0–2 diagonal, including reversed UVs.
    int[] xx={0,1,1,0},yy={0,0,1,1};
    for(int j=0;j<h;j++)for(int i=0;i<w;i++){
      double s=(i+.5)/w,t=(j+.5)/h;
      int a=order[0],b=order[1],d=order[3];
      double u=xx[a]+s*(xx[b]-xx[a])+t*(xx[d]-xx[a]),v=yy[a]+s*(yy[b]-yy[a])+t*(yy[d]-yy[a]);
      int k=u>=v?1:3;double w0=1-Math.max(u,v),w2=Math.min(u,v),wk=Math.abs(u-v);
      int tx=net.minecraft.util.Mth.clamp((int)((w0*uv[0][0]+w2*uv[2][0]+wk*uv[k][0])*l.tex.getWidth()),0,l.tex.getWidth()-1);
      int ty=net.minecraft.util.Mth.clamp((int)((w0*uv[0][1]+w2*uv[2][1]+wk*uv[k][1])*l.tex.getHeight()),0,l.tex.getHeight()-1);
      img.setRGB(i,j,l.tex.getRGB(tx,ty));
    }
    return new Face(img,aspect);
  }
  static int resolution(double[] a,double[] b,double[] c,double[] d,BufferedImage tex) {
    double n=Math.max(Math.hypot((a[0]-b[0])*tex.getWidth(),(a[1]-b[1])*tex.getHeight()),
        Math.hypot((c[0]-d[0])*tex.getWidth(),(c[1]-d[1])*tex.getHeight()));
    return net.minecraft.util.Mth.clamp((int)Math.ceil(n),1,512);
  }
}
