package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.studio.StudioDisplay;
import dev.junran.gunworkshop.studio.DisplayGauge;
import dev.junran.gunworkshop.studio.DisplaySymbol;
import dev.junran.gunworkshop.studio.DisplayLayers;
import dev.junran.gunworkshop.CrematorPack;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import java.util.*;
import net.minecraft.client.renderer.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import org.joml.Vector3f;

/** Decal geometry is attached to the exact animated bone which owns the selected face. */
public final class StudioReadouts extends SimpleJsonResourceReloadListener {
  record Tile(StudioDisplay.Source input, int min, int max, ResourceLocation texture, float aspect)
      implements StudioDisplay.Condition {}
  static final ResourceLocation GAUGE_INK=new ResourceLocation("junran_gun_workshop","textures/gui/gauge_ink.png");
  record Symbol(DisplaySymbol.MapSpec map, DisplaySymbol.Ink ink, ResourceLocation texture,float aspect,DisplayLayers.Gate gate,boolean hidden,LetterArt text) {}
  record Panel(
      String bone,
      Vector3f tl,
      Vector3f right,
      Vector3f down,
      StudioDisplay.Source source,
      int normal,
      int warn,
      int low,
      boolean glow,
      ResourceLocation atlas,
      float aspect, List<Tile> tiles, DisplayGauge.Style gauge,DisplayGauge.Palette palette,ResourceLocation mask,float maskAspect,ResourceLocation plate,float plateAspect,DisplayLayers.Stack<Symbol> layers) {}

  static final Map<ResourceLocation, List<Panel>> definitions = new HashMap<>();

  public StudioReadouts() {
    super(new Gson(), "workshop_displays");
  }

  static Vector3f point(double[] c) {
    if (c == null || c.length != 3) throw new IllegalArgumentException();
    var v = new Vector3f((float) c[0], (float) c[1], (float) c[2]);
    if (!v.isFinite()) throw new IllegalArgumentException();
    return v;
  }

  protected void apply(
      Map<ResourceLocation, JsonElement> items,
      ResourceManager rm,
      net.minecraft.util.profiling.ProfilerFiller prof) {
    definitions.clear();
    var gson = new Gson();
    items.forEach(
        (id, json) -> {
          try {
            var a = json.getAsJsonArray();
            if (a.size() > 128) throw new IllegalArgumentException();
            var panels = new ArrayList<Panel>();
            for (var e : a) {
              var s = gson.fromJson(e, StudioDisplay.Surface.class);
              var c = s.corners();
              if (c.length != 4
                  || s.source() == null
                  || s.bone().isBlank()
                  || !Float.isFinite(s.aspect())
                  || s.aspect() <= 0) throw new IllegalArgumentException();
              var tex = new ResourceLocation(s.texture());
              if (rm.getResource(tex).isEmpty())
                throw new IllegalArgumentException("缺少数字图集 " + tex);
              var origin = point(c[0]);
              var r = point(c[1]).sub(origin);
              var d = point(c[3]).sub(origin);
              if (r.cross(d, new Vector3f()).lengthSquared() < 1e-16f)
                throw new IllegalArgumentException();
              var tiles = new ArrayList<Tile>();
              if (s.pictures() != null) {
                if (s.pictures().size() > StudioDisplay.MAX_PICTURES) throw new IllegalArgumentException("状态图过多");
                for (var t : s.pictures()) {
                  try {
                    StudioDisplay.bounds(t.name(),t.input(),t.min(),t.max());
                    var loc = new ResourceLocation(t.texture());
                    if (!(t.aspect() > 0) || !Float.isFinite(t.aspect()) || rm.getResource(loc).isEmpty())
                      throw new IllegalArgumentException("无效状态图");
                    tiles.add(new Tile(t.input(), t.min(), t.max(), loc, t.aspect()));
                  } catch (Exception ex) {
                    com.mojang.logging.LogUtils.getLogger().warn("跳过显示面 {} 的无效状态图", id, ex);
                  }
                }
              }
              DisplayGauge.Style gauge=s.gauge();DisplayGauge.Palette colors=null;ResourceLocation mask=null;
              if(gauge!=null)try{colors=new DisplayGauge.Palette(gauge);mask=new ResourceLocation(s.mask());
                if(!Float.isFinite(s.maskAspect())||s.maskAspect()<0||rm.getResource(mask).isEmpty())throw new IllegalArgumentException("缺少比例图案");
              }catch(Exception ex){gauge=null;com.mojang.logging.LogUtils.getLogger().warn("跳过显示面 {} 的比例映射",id,ex);}
              ResourceLocation plate=null;if(gauge!=null&&s.plate()!=null){var loc=ResourceLocation.tryParse(s.plate());if(loc!=null&&Float.isFinite(s.plateAspect())&&s.plateAspect()>0&&rm.getResource(loc).isPresent())plate=loc;else com.mojang.logging.LogUtils.getLogger().warn("跳过显示面 {} 的无效印刷底图",id);}
              var symbols=new ArrayList<Symbol>();int cut=0;
              if(gauge!=null){var stack=s.symbolStack();if(stack==null&&s.symbol()!=null)stack=new DisplayLayers.Stack<>(List.of(new DisplayLayers.Sprite(s.symbol(),s.symbolTexture(),s.symbolAspect(),null,false)),1);
                if(stack!=null){int index=0;for(var row:stack.layers()){try{
                  if(row.gate()!=null)row.gate().check();
                  if(row.text()!=null){if(row.texture()!=null||row.map()!=null)throw new IllegalArgumentException("图层同时包含文字和图标");row.text().check();symbols.add(new Symbol(null,null,null,0,row.gate(),row.hidden(),new LetterArt(row.text())));}
                  else {var loc=new ResourceLocation(row.texture());if(!Float.isFinite(row.aspect())||row.aspect()<=0||rm.getResource(loc).isEmpty())throw new IllegalArgumentException("缺少图稿");symbols.add(new Symbol(row.map(),new DisplaySymbol.Ink(row.map()),loc,row.aspect(),row.gate(),row.hidden(),null));}
                  if(index<stack.belowDigits())cut++;}catch(Exception ex){com.mojang.logging.LogUtils.getLogger().warn("跳过 {} 的第 {} 个图层",id,index+1,ex);}index++;}}}
              panels.add(
                  new Panel(
                      s.bone(),
                      origin,
                      r,
                      d,
                      s.source(),
                      0xff000000 | Integer.parseInt(s.color(), 16),
                      0xff000000 | Integer.parseInt(s.warning(), 16),
                      s.low(),
                      s.glow(),
                      tex,
                      s.aspect(), List.copyOf(tiles),gauge,colors,mask,s.maskAspect(),plate,s.plateAspect(),new DisplayLayers.Stack<>(symbols,cut)));
            }
            definitions.put(id, List.copyOf(panels));
          } catch (RuntimeException ex) {
            com.mojang.logging.LogUtils.getLogger().warn("Invalid workshop readout {}", id, ex);
          }
        });
  }

  static void face(com.mojang.blaze3d.vertex.VertexConsumer sink,PoseStack.Pose frame,Vector3f tl,Vector3f r,Vector3f d,Vector3f n,int light,int overlay,float a,float b,float c,float e,float j,float k,float h,float i,int color){
    for(int ix=0;ix<4;ix++){float u=ix==0?a:ix==1?c:ix==2?j:h,v=ix==0?b:ix==1?e:ix==2?k:i;sink.vertex(frame.pose(),tl.x+u*r.x+v*d.x,tl.y+u*r.y+v*d.y,tl.z+u*r.z+v*d.z).color(color).uv(u,v).overlayCoords(overlay).uv2(light).normal(frame.normal(),n.x,n.y,n.z).endVertex();}}
  static void symbols(boolean above,Panel p,double f,java.util.function.ToIntFunction<StudioDisplay.Source> read,MultiBufferSource buffers,PoseStack.Pose frame,Vector3f tl,Vector3f r,Vector3f d,Vector3f n,int light,int overlay){
    var all=p.layers.layers();int from=above?p.layers.belowDigits():0,limit=above?all.size():p.layers.belowDigits();for(int i=from;i<limit;i++){var s=all.get(i);if(!DisplayLayers.shown(s.hidden,s.gate,read))continue;if(s.text!=null){tl.fma(.00012f,n);s.text.model(frame,tl,r,d,n,buffers,light,read,s.text.ink(p.palette,f));continue;}var b=s.ink.layout(DisplaySymbol.ratio(s.map,f,read),r.length(),d.length(),s.aspect);if(b==null)continue;tl.fma(.00012f,n);
    var out=buffers.getBuffer(p.glow?RenderType.entityTranslucentEmissive(s.texture):RenderType.entityTranslucent(s.texture));var start=new Vector3f(tl).fma(b.left(),r).fma(b.top(),d);
    face(out,frame,start,new Vector3f(r).mul(b.width()),new Vector3f(d).mul(b.height()),n,light,overlay,0,0,0,1,1,1,1,0,b.color());}
  }
  static boolean shown(GeoGunModel model, String name) {
    int i = model.getIndex(name);
    if (i < 0) return false;
    for (; i >= 0; ) {
      var state = model.getBone(i);
      if (state == null || !state.visible) return false;
      i = state.parentIndex();
    }
    return true;
  }

  public static void draw(
      GeoGunModel model,
      ItemStack stack,
      LivingEntity actor,
      PoseStack pose,
      MultiBufferSource buffers,
      int light,
      int overlay) {
    var panels = definitions.get(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    if (panels == null || panels.isEmpty()) return;
    var gun = GunData.from(stack);
    var read = new java.util.function.ToIntFunction<StudioDisplay.Source>() {
      Integer reserve,capacity,fuel;
      public int applyAsInt(StudioDisplay.Source source) {
        return switch(source) {
          case AMMO -> gun.ammo.get();
          case RELOAD -> gun.reloading() ? 1 : 0;
          case RESERVE -> actor == null ? -1 : (reserve == null ? (reserve = gun.countBackupAmmo(actor)) : reserve);
          case CAPACITY -> capacity==null?(capacity=gun.get(GunProp.MAGAZINE)):capacity;
          case FUEL -> {if(fuel==null){var tank=actor==null?ItemStack.EMPTY:CrematorPack.tank(actor);fuel=tank.isEmpty()?-1:CrematorPack.remaining(tank);}yield fuel;}
          case AMMO_PERCENT -> DisplayGauge.percentage(gun.ammo.get(),applyAsInt(StudioDisplay.Source.CAPACITY));
          case FUEL_PERCENT -> DisplayGauge.percentage(applyAsInt(StudioDisplay.Source.FUEL),CrematorPack.CAPACITY);
        };
      }
    };
    for (var p : panels) {
      if (!shown(model, p.bone)) continue;
      var bone = model.getGlobalTransform(p.bone);
      if (bone == null) continue;
      var tile = StudioDisplay.match(p.tiles, read);
      var gauge=tile==null?p.gauge:null;
      int value = tile == null ? read.applyAsInt(gauge==null?p.source:gauge.input()) : 0;
      if (value < 0 && (gauge==null||p.layers.layers().isEmpty())) continue;
      var tl = bone.transformPosition(new Vector3f(p.tl));
      var r = bone.transformDirection(new Vector3f(p.right));
      var d = bone.transformDirection(new Vector3f(p.down));
      var n = d.cross(r, new Vector3f());
      if (n.lengthSquared() < 1e-15f) continue;
      n.normalize();
      tl.fma(.00065f, n);
      var frame = pose.last();
      int illum = p.glow ? LightTexture.FULL_BRIGHT : light;
      double f=-1;if(gauge!=null){
        f=DisplayGauge.ratio(gauge,value,DisplayGauge.upper(gauge,read));if(f<0){symbols(false,p,f,read,buffers,frame,tl,r,d,n,illum,overlay);symbols(true,p,f,read,buffers,frame,tl,r,d,n,illum,overlay);continue;}
        if(p.plate!=null){float ar=r.length()/d.length(),ww=Math.min(1,p.plateAspect/ar),hh=Math.min(1,ar/p.plateAspect);var start=new Vector3f(tl).fma((1-ww)/2,r).fma((1-hh)/2,d);
          var plateOut=buffers.getBuffer(p.glow?RenderType.entityTranslucentEmissive(p.plate):RenderType.entityTranslucent(p.plate));
          face(plateOut,frame,start,new Vector3f(r).mul(ww),new Vector3f(d).mul(hh),n,illum,overlay,0,0,0,1,1,1,1,0,-1);tl.fma(.00008f,n);
        }
        var sink=buffers.getBuffer(p.glow?RenderType.entityTranslucentEmissive(p.mask):RenderType.entityTranslucent(p.mask));
        float rw=r.length(),dh=d.length(),aspect=gauge.direction().radial()?1:p.maskAspect,ww=aspect>0?Math.min(rw,dh*aspect)/rw:1,hh=aspect>0?Math.min(dh,rw/aspect)/dh:1;
        var tl2=new Vector3f(tl).fma((1-ww)/2,r).fma((1-hh)/2,d);var gx=new Vector3f(r).mul(ww);var gy=new Vector3f(d).mul(hh);
        if(gauge.scale()!=null)gauge.scale().paint(gauge,p.palette,f,(u,v,color)->
          sink.vertex(frame.pose(),tl2.x+u*gx.x+v*gy.x,tl2.y+u*gx.y+v*gy.y,tl2.z+u*gx.z+v*gy.z)
              .color(color).uv(u,v).overlayCoords(overlay).uv2(illum).normal(frame.normal(),n.x,n.y,n.z).endVertex());
        else DisplayGauge.mesh(gauge,p.palette,f,(a,b,c,e,j,k,h,i,color)->face(sink,frame,tl2,gx,gy,n,illum,overlay,a,b,c,e,j,k,h,i,color));
        var marks=gauge.markings();if(marks!=null&&(marks.cursor()||marks.divisions()>0)){tl2.fma(.00008f,n);var ink=buffers.getBuffer(p.glow?RenderType.entityTranslucentEmissive(GAUGE_INK):RenderType.entityTranslucent(GAUGE_INK));
          DisplayGauge.indicators(gauge,p.palette,f,(a,b,c,e,j,k,h,i,color)->face(ink,frame,tl2,gx,gy,n,illum,overlay,a,b,c,e,j,k,h,i,color));tl.fma(.00008f,n);}
        symbols(false,p,f,read,buffers,frame,tl,r,d,n,illum,overlay);
        if(!gauge.number()){symbols(true,p,f,read,buffers,frame,tl,r,d,n,illum,overlay);continue;}value=(int)Math.floor(f*100+1e-9);tl.fma(.00012f,n);
      }
      var text = tile == null ? StudioDisplay.digits(value) : "0";
      int tint = tile != null||gauge!=null ? -1 : value <= p.low && p.source != StudioDisplay.Source.RELOAD ? p.warn : p.normal;
      float aspect = tile != null ? tile.aspect : p.aspect;
      var tex = tile != null ? tile.texture : p.atlas;
      float height = Math.min(d.length() * (tile != null ? 1 : .82f), r.length() * (tile != null ? 1 : .91f) / (aspect * text.length()));
      if(gauge!=null)height=DisplayGauge.digitHeight(gauge,r.length(),d.length(),aspect,text.length());
      float step = height * aspect / r.length(), sy = height / d.length();
      var out =
          buffers.getBuffer(
              p.glow
                  ? RenderType.entityTranslucentEmissive(tex)
                  : RenderType.entityTranslucent(tex));
      for (int i = 0; i < text.length(); i++) {
        int digit = text.charAt(i) - '0';
        for (int idx : new int[] {0, 3, 2, 1}) {
          int u = idx == 1 || idx == 2 ? 1 : 0, v = idx >= 2 ? 1 : 0;
          var pos =
              new Vector3f(tl)
                  .fma(.5f + (i + u - text.length() * .5f) * step, r)
                  .fma(.5f + (v - .5f) * sy, d);
          out.vertex(frame.pose(), pos.x, pos.y, pos.z)
              .color(tint)
              .uv(tile != null ? u : (digit + u) / 10f, v)
              .overlayCoords(overlay)
              .uv2(illum)
              .normal(frame.normal(), n.x, n.y, n.z).endVertex();
        }
      }
      if(gauge!=null)symbols(true,p,f,read,buffers,frame,tl,r,d,n,illum,overlay);
    }
  }
}
