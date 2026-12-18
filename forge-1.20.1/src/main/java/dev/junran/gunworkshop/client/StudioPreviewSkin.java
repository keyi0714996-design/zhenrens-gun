package dev.junran.gunworkshop.client;

import java.util.function.Supplier;
import net.minecraft.client.model.geom.ModelPart;

/** Local to the editor draw. A free hand bobs in vanilla; a hand driven by an SBW gun does not. */
public final class StudioPreviewSkin {
  private static boolean preview;
  public static boolean active(){return preview;}
  public static void draw(Runnable draw){boolean previous=preview;try{preview=true;draw.run();}finally{preview=previous;}}
  public static <T> T neutral(ModelPart part,Supplier<T> render){
    var original=part.storePose();float sx=part.xScale,sy=part.yScale,sz=part.zScale;
    try{part.loadPose(part.getInitialPose());part.xScale=part.yScale=part.zScale=1;return render.get();}
    finally{part.loadPose(original);part.xScale=sx;part.yScale=sy;part.zScale=sz;}
  }
}
