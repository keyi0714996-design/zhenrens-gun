package dev.junran.projectiles.client;

import com.google.gson.*;
import dev.junran.gunworkshop.studio.ThirdMotion.*;
import java.util.*;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A player-space animation layer; the gun frame is shared by the held renderer and the arm solver. */
public final class ThirdPerformance extends SimpleJsonResourceReloadListener {
  private static final Gson JSON=new Gson();private static Map<ResourceLocation,Book> library=Map.of();
  public ThirdPerformance(){super(JSON,"workshop_player_motion");}
  protected void apply(Map<ResourceLocation,JsonElement> raw,ResourceManager rm,ProfilerFiller profile){var next=new HashMap<ResourceLocation,Book>();raw.forEach((id,v)->{try{var b=JSON.fromJson(v,Book.class);b.validate();if(b.authored())next.put(id,b);}catch(Exception ex){com.mojang.logging.LogUtils.getLogger().warn("Invalid third person animation {}: {}",id,ex.getMessage());}});library=Map.copyOf(next);NativePoseLayers.reload(rm);}
  static Book original(ResourceLocation id){var b=library.get(id);return b==null?new Book():b.copy();}
  public record Trial(ItemStack item,Book book,State state,float frame){}
  private static Trial trial;
  public static void preview(Trial v,Runnable render){var old=trial;try{trial=v;render.run();}finally{trial=old;}}
  static Trial trial(ItemStack s){return trial!=null&&trial.item==s?trial:null;}
  static Pose sample(ItemStack stack,LivingEntity actor,dev.junran.gunworkshop.GunHandling family,com.atsuishio.superbwarfare.data.gun.GunData data,float partial,float zoom,float draw,float phase,boolean loading,float fireAge,float idleAge){
    var tr=trial(stack);var id=BuiltInRegistries.ITEM.getKey(stack.getItem());var book=tr==null?NativePoseLayers.motion(id,library.get(id)):tr.book;
    if(book==null)return null;
    if(tr!=null&&tr.state!=null){var layer=new Pose();layer.add(book,tr.state,tr.frame,1);return layer;}
    if(!book.authored())return null;var p=new Pose();State slot=null;float frame=0;
    boolean bow=family==dev.junran.gunworkshop.GunHandling.BOW,cross=family==dev.junran.gunworkshop.GunHandling.CROSSBOW;
    float tension=bow?dev.junran.gunworkshop.client.StudioBowInput.progress(actor,stack,data,partial):-1;
    if((bow||cross)&&fireAge>=0&&fireAge*3<book.end(State.LOOSE)&&book.has(State.LOOSE)&&tension<0){slot=State.LOOSE;frame=fireAge*3;}
    else if(cross&&loading&&book.has(State.SPAN)){slot=State.SPAN;frame=phase*book.end(slot);}
    else if(tension>=1&&book.has(State.FULL_DRAW)){slot=State.FULL_DRAW;frame=idleAge%book.end(slot);}
    else if(tension>=0&&book.has(State.STRING_PULL)){slot=State.STRING_PULL;frame=tension*book.end(slot);}
    else if(loading&&book.has(State.RELOAD)){slot=State.RELOAD;frame=phase*book.end(slot);}else if(fireAge>=0&&fireAge*3<book.end(State.FIRE)&&book.has(State.FIRE)){slot=State.FIRE;frame=fireAge*3;}
    else if(draw>0&&book.has(State.DRAW)){slot=State.DRAW;frame=(1-draw)*book.end(slot);}else if(actor.isSprinting()&&book.has(State.SPRINT)){slot=State.SPRINT;frame=idleAge%book.end(slot);}
    var rest=cross&&!loading&&data.ammo.get()>0&&book.has(State.LATCHED)?State.LATCHED:State.REST;
    p.add(book,rest,idleAge%book.end(rest),1);
    p.overlay(book,State.AIM,idleAge%book.end(State.AIM),zoom);
    if(slot!=null){
      float normalized=frame/book.end(slot);
      float weight=switch(slot){
        case DRAW -> WorldHoldLayers.smooth((1-normalized)/.19f);
        case FIRE, LOOSE -> WorldHoldLayers.smooth((1-normalized)/.30f);
        case RELOAD, SPAN -> WorldHoldLayers.actionWeight(normalized,.10f,.16f);
        case SPRINT -> 1-Math.max(zoom,draw);
        default -> 1;
      };
      p.overlay(book,slot,frame,weight);
    }
    return p;
  }
  private static Quaternionf rotation(Vector3f v){return new Quaternionf().rotationZYX(v.z*.01745329252f,v.y*.01745329252f,v.x*.01745329252f);}
  private static void rotatePart(ModelPart part,Quaternionf q){var v=GripContact.eulerZYX(new Quaternionf(q).mul(new Quaternionf().rotationZYX(part.zRot,part.yRot,part.xRot)));part.setRotation(v.x,v.y,v.z);}
  private static Matrix4f around(Vector3f pivot,Quaternionf q,Vector3f shift){return new Matrix4f().translation(new Vector3f(pivot).add(shift)).rotate(q).translate(-pivot.x,-pivot.y,-pivot.z);}
  static void apply(Pose p,boolean mirror,boolean freeSupport,PlayerModel<?> model,Matrix4f gun,Vector3f contact,Vector3f root,Vector3f supportRoot,Vector3f palm,Vector3f other,Vector3f pole,Vector3f otherPole,Vector3f inward,Vector3f otherInward,Vector3f carried){
    var chest=rotation(p.value(Track.CHEST,mirror));var turn=rotation(p.value(Track.GUN_ROT,mirror));var shift=p.value(Track.GUN_POS,mirror);
    var torso=new Vector3f(model.body.x,model.body.y,model.body.z);var pivot=gun.transformPosition(new Vector3f(contact)).mul(16);
    var body=around(torso,chest,new Vector3f());var prop=around(pivot,turn,shift);
    gun.set(new Matrix4f().scaling(1/16f).mul(body).mul(prop).scale(16).mul(gun));
    body.transformPosition(root);body.transformPosition(supportRoot);prop.transformPosition(palm);palm.add(p.value(Track.MAIN,mirror));body.transformPosition(palm);if(!freeSupport){prop.transformPosition(other);otherInward.rotate(turn);}other.add(p.value(Track.SUPPORT,mirror));body.transformPosition(other);
    pole.rotate(rotation(p.value(Track.MAIN_ELBOW,mirror))).rotate(chest);otherPole.rotate(rotation(p.value(Track.SUPPORT_ELBOW,mirror))).rotate(chest);inward.rotate(turn).rotate(chest);otherInward.rotate(chest);
    if(carried!=null){if(!freeSupport)prop.transformPosition(carried);carried.add(p.value(Track.SUPPORT,mirror));body.transformPosition(carried);}
    var neck=body.transformPosition(new Vector3f(model.head.x,model.head.y,model.head.z));model.head.setPos(neck.x,neck.y,neck.z);rotatePart(model.head,new Quaternionf(chest).mul(rotation(p.value(Track.HEAD,mirror))));model.hat.copyFrom(model.head);rotatePart(model.body,chest);
  }
}
