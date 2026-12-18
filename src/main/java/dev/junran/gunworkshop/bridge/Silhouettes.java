package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;
import java.util.zip.ZipEntry;
import static dev.junran.gunworkshop.bridge.PackInput.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;

/** A transparent, fixed-aspect sprite for both native HUDs. Inventory art is kept separate. */
final class Silhouettes {
    static String bake(PackCompiler c,Entry e,JsonObject display,JsonObject meta,String template)throws IOException{
        var original=c.find(e.pack(),resource(str(display,"hud",""),"assets/%/textures/",".png"));BufferedImage card=null;String source="pack_hud";
        if(original!=null)try(var stream=original.source().open(original.file());var input=ImageIO.createImageInputStream(stream)){var readers=ImageIO.getImageReaders(input);if(readers.hasNext()){var r=readers.next();try{r.setInput(input,true,true);int w=r.getWidth(0),h=r.getHeight(0);if(w>=h&&w<32768&&h<32768){var pars=r.getDefaultReadParam();int step=Math.max(1,Math.max(w,h)/1024);pars.setSourceSubsampling(step,step,0,0);card=crop(r.read(0,pars));}}finally{r.dispose();}}}catch(IOException|RuntimeException ignore){}
        if(card==null){source="geometry_side";var geo=c.find(e.pack(),resource(str(display,"model",""),"assets/%/geo_models/",".json"));if(geo!=null)card=project(geo.source().obj(geo.file()));}
        if(card==null){meta.addProperty("hud_source","sbw_type");return str(nativeJson("data/superbwarfare/sbw/guns/"+template+".json"),"Icon","superbwarfare:textures/gun_icon/ak_47_icon.png");}
        var result=new BufferedImage(256,64,BufferedImage.TYPE_INT_ARGB);var g=result.createGraphics();try{double scale=Math.min(248.0/card.getWidth(),60.0/card.getHeight());int w=Math.max(1,(int)Math.round(card.getWidth()*scale)),h=Math.max(1,(int)Math.round(card.getHeight()*scale));g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);g.drawImage(card,(256-w)/2,(64-h)/2,w,h,null);}finally{g.dispose();}String file="textures/gun_icon/"+e.key()+".png";var bytes=new ByteArrayOutputStream();ImageIO.write(result,"png",bytes);c.out.putNextEntry(new ZipEntry("assets/"+NS+"/"+file));bytes.writeTo(c.out);c.out.closeEntry();meta.addProperty("hud_source",source);return NS+":"+file;
    }
    static BufferedImage crop(BufferedImage im){int x0=im.getWidth(),x1=-1,y0=im.getHeight(),y1=-1;int border=0;for(int y=0;y<im.getHeight();y++)for(int x=0;x<im.getWidth();x++){int pixel=im.getRGB(x,y);if((pixel>>>24)<12)continue;if((x==0||x==im.getWidth()-1)&&(y==0||y==im.getHeight()-1))border++;x0=Math.min(x,x0);x1=Math.max(x,x1);y0=Math.min(y,y0);y1=Math.max(y,y1);}if(border==4||x1<=x0||y1<=y0)return null;var out=new BufferedImage(x1-x0+1,y1-y0+1,BufferedImage.TYPE_INT_ARGB);for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++){int p=im.getRGB(x,y);int grey=182+(54*((p>>16&255)*3+(p>>8&255)*6+(p&255))/2550);out.setRGB(x-x0,y-y0,p&0xff000000|grey*0x010101);}return out;}
    // Orthographic side outline for packs with only a coloured inventory card. No item rendering in the HUD.
    static BufferedImage project(JsonObject model){
        var paths=new ArrayList<Path2D>();
        for(var gg:array(model,"minecraft:geometry"))for(var be:array(object(gg),"bones")){
            var b=object(be);String name=str(b,"name","").toLowerCase(Locale.ROOT);
            if(name.matches(".*(hand|_pos|view|camera|ejected_shell|casing|bullet|muzzle_flash|extended|dummy).*"))continue;
            for(var cc:array(b,"cubes")){
                var cube=object(cc);var o=array(cube,"origin");var s=array(cube,"size");if(o.size()!=3||s.size()!=3)continue;
                double x=-o.get(2).getAsDouble(),y=-o.get(1).getAsDouble(),w=s.get(2).getAsDouble(),h=s.get(1).getAsDouble();
                if(!Double.isFinite(x+y+w+h)||w<=0||h<=0||Math.abs(x)+Math.abs(y)+w+h>2000)continue;
                var sh=new Path2D.Double(new Rectangle2D.Double(x-w,y-h,w,h));var rot=array(cube,"rotation");var piv=array(cube,"pivot");
                if(rot.size()==3&&piv.size()==3)sh.transform(AffineTransform.getRotateInstance(Math.toRadians(-rot.get(0).getAsDouble()),-piv.get(2).getAsDouble(),-piv.get(1).getAsDouble()));
                paths.add(sh);
            }
            // Bedrock mesh faces index [position, normal, UV]. Project along X, as for cubes.
            if(!b.has("poly_mesh"))continue;
            var mesh=object(b.get("poly_mesh"));var positions=array(mesh,"positions");
            faces: for(var face:array(mesh,"polys")){
                if(!face.isJsonArray()||face.getAsJsonArray().size()<3)continue;
                var polygon=new Path2D.Double();
                for(var vertex:face.getAsJsonArray()){
                    if(!vertex.isJsonArray()||vertex.getAsJsonArray().isEmpty())continue faces;
                    int index=vertex.getAsJsonArray().get(0).getAsInt();
                    if(index<0||index>=positions.size()||!positions.get(index).isJsonArray())continue faces;
                    var xyz=positions.get(index).getAsJsonArray();if(xyz.size()!=3)continue faces;
                    double u=-xyz.get(2).getAsDouble(),v=-xyz.get(1).getAsDouble();
                    if(!Double.isFinite(u+v)||Math.abs(u)+Math.abs(v)>2000)continue faces;
                    if(polygon.getCurrentPoint()==null)polygon.moveTo(u,v);else polygon.lineTo(u,v);
                }
                polygon.closePath();paths.add(polygon);
            }
        }
        if(paths.isEmpty())return null;
        var boxes=paths.getFirst().getBounds2D();for(var path:paths)boxes.add(path.getBounds2D());
        if(boxes.getWidth()<=0||boxes.getHeight()<=0)return null;
        double scale=Math.min(496/boxes.getWidth(),120/boxes.getHeight());
        var im=new BufferedImage(Math.max(1,(int)Math.ceil(boxes.getWidth()*scale)),Math.max(1,(int)Math.ceil(boxes.getHeight()*scale)),BufferedImage.TYPE_INT_ARGB);
        var g=im.createGraphics();try{
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);g.setColor(Color.WHITE);
            g.scale(scale,scale);g.translate(-boxes.getX(),-boxes.getY());for(var path:paths)g.fill(path);
        }finally{g.dispose();}return im;
    }
}
