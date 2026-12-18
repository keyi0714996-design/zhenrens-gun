package dev.junran.gunworkshop.client;

import dev.junran.gunworkshop.PaintImages;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.util.ArrayList;

final class PaintCanvas {
    static final int SIZE=PaintImages.SIDE;
    enum Tool { BRUSH,RECT,ELLIPSE,PEN }
    static final class Node {
        final double x,y; double dx,dy;
        Node(double x,double y){this.x=x;this.y=y;}
    }
    final ArrayList<Node> nodes=new ArrayList<>();
    BufferedImage image=blank();
    private BufferedImage previous;
    Shape selection;
    private Point2D.Double corner;
    Tool tool=Tool.BRUSH;
    int brush=8;

    private static BufferedImage blank(){return new BufferedImage(SIZE,SIZE,BufferedImage.TYPE_INT_ARGB);}
    static int[] pixels(BufferedImage im){return ((DataBufferInt)im.getRaster().getDataBuffer()).getData();}
    void checkpoint(){
        previous=blank();
        System.arraycopy(pixels(image),0,pixels(previous),0,SIZE*SIZE);
    }
    boolean canUndo(){return previous!=null;}
    boolean undo(){
        if(previous==null)return false;
        var swap=image;image=previous;previous=swap;clearSelection();return true;
    }
    void load(BufferedImage input,boolean legacy){
        var next=blank();
        double scale=(double)SIZE/Math.max(input.getWidth(),input.getHeight());
        int w=Math.max(1,(int)Math.round(input.getWidth()*scale)),h=Math.max(1,(int)Math.round(input.getHeight()*scale));
        var g=next.createGraphics();
        try{
            g.setComposite(AlphaComposite.Src);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,legacy || scale>=1?RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR:RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(input,(SIZE-w)/2,(SIZE-h)/2,w,h,null);
        }finally{g.dispose();}
        image=next;clearSelection();
    }
    void clearSelection(){selection=null;nodes.clear();corner=null;}
    void startBox(double x,double y){clearSelection();corner=new Point2D.Double(x,y);}
    void box(double x,double y){
        if(corner==null)return;
        double left=Math.min(corner.x,x),top=Math.min(corner.y,y),w=Math.abs(corner.x-x),h=Math.abs(corner.y-y);
        selection=w<1||h<1?null:tool==Tool.ELLIPSE?new Ellipse2D.Double(left,top,w,h):new Rectangle2D.Double(left,top,w,h);
    }
    Path2D.Double path(boolean closed){
        var p=new Path2D.Double(Path2D.WIND_EVEN_ODD);
        if(nodes.isEmpty())return p;
        var first=nodes.getFirst();p.moveTo(first.x,first.y);
        for(int i=1;i<nodes.size()+(closed?1:0);i++){
            var a=nodes.get(i-1);var b=nodes.get(i%nodes.size());
            p.curveTo(a.x+a.dx,a.y+a.dy,b.x-b.dx,b.y-b.dy,b.x,b.y);
        }
        if(closed)p.closePath();return p;
    }
    boolean closePen(){
        if(nodes.size()<3)return false;
        var shape=path(true);
        if(new Area(shape).isEmpty())return false;
        selection=shape;nodes.clear();return true;
    }
    void stroke(int x0,int y0,int x1,int y1,int ink,boolean[] mask){
        var out=pixels(image);
        int r=brush/2;
        int steps=Math.max(1,Math.max(Math.abs(x1-x0),Math.abs(y1-y0)));
        for(int i=0;i<=steps;i++){
            int x=x0+(x1-x0)*i/steps,y=y0+(y1-y0)*i/steps;
            for(int dy=-r;dy<=r;dy++)for(int dx=-r;dx<=r;dx++){
                int xx=x+dx,yy=y+dy;
                if(xx<0||yy<0||xx>=SIZE||yy>=SIZE||dx*dx+dy*dy>r*r)continue;
                if(mask[yy*SIZE+xx] && (selection==null || selection.contains(xx+.5,yy+.5)))out[yy*SIZE+xx]=ink;
            }
        }
    }
    BufferedImage selectedImage(boolean tight){
        if(selection==null)throw new IllegalStateException("No selection");
        Rectangle bounds=tight?new Area(selection).getBounds().intersection(new Rectangle(0,0,SIZE,SIZE)):new Rectangle(0,0,SIZE,SIZE);
        var result=new BufferedImage(bounds.width,bounds.height,BufferedImage.TYPE_INT_ARGB);
        var g=result.createGraphics();
        try{
            g.translate(-bounds.x,-bounds.y);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Color.WHITE);g.fill(selection);
            g.setComposite(AlphaComposite.SrcIn);
            g.drawImage(image,0,0,null);
        }finally{g.dispose();}
        return result;
    }
    boolean crop(){
        if(selection==null)return false;
        var result=selectedImage(false);
        previous=image;image=result;clearSelection();return true;
    }
}
