package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import static dev.junran.gunworkshop.studio.StudioModel.*;

/** Typed author data compiled into SBW's native accessory behavior definitions. */
public final class StudioAttachmentBehavior {
  private StudioAttachmentBehavior() {}
  public static final String SUBWEAPON_MARKERS="META-INF/junran-gun-workshop/subweapons/";

  public static final class OpticMode {
    public boolean tube,thermal;
    public int group;
    public double min=1.25,max=1.25,initial=1.25,step=.15,window=1,edge=1,tintStrength=0;
    public String tint="";
    public OpticMode() {}
    public OpticMode(boolean tube,double zoom){this.tube=tube;min=max=initial=zoom;}
    public String eye(){return StudioOpticAnchors.eye(group);}
    public String division(){return group==0?"division":"division_"+group;}
    void validate()throws IOException{
      if(group<0||group>99)throw new IOException("眼位分组编号须为 0–99");
      range(min,1,32,"最小倍率");range(max,min,32,"最大倍率");range(initial,min,max,"起始倍率");range(step,.001,1,"调焦步长");
      range(window,.05,4,"镜窗比例");range(edge,0,4,"镜框边缘");range(tintStrength,0,1,"镜片染色强度");
      if(tint==null||!tint.isEmpty()&&!tint.matches("#[0-9A-Fa-f]{6}"))throw new IOException("镜片染色须为 #RRGGBB 或留空");
      if(tintStrength>0&&tint.isEmpty())throw new IOException("使用染色强度前请指定镜片颜色");
    }
    JsonObject encode(){
      var out=obj("Index",group,"Type",tube?"Scope":"Sight","Thermal",thermal,
          "ViewRadiusModifier",window,"LensEdgeWidth",edge,"LensTintStrength",tintStrength,
          "Zoom",obj("Min",min,"Max",max,"Default",initial,"Step",step));
      if(!tint.isEmpty())out.addProperty("LensTint",tint);return out;
    }
  }

  public static final class Swing {
    public double frequency=1.5,damping=4,movement=.15,turn=.02,aim=.08,idle=.4,
        toward=35,free=90,lateral=0,bodyCap=0,smoothing=.06;
    void validate()throws IOException{
      range(frequency,.05,12,"摆动频率");range(damping,0,32,"摆动阻尼");range(movement,0,1,"移动惯性");range(turn,0,1,"转身惯性");
      range(aim,0,1,"瞄准惯性倍率");range(idle,0,30,"闲置余摆");range(toward,1,179,"向内摆角");range(free,toward,179,"其余方向摆角");
      range(lateral,-179,179,"侧向限位");range(bodyCap,0,179,"枪身摆角限制");range(smoothing,0,1,"平滑时长");
    }
    JsonObject encode(){return obj("Frequency",frequency,"Damping",damping,"Response",movement,"TurnResponse",turn,
        "AimResponseScale",aim,"IdleSway",idle,"MaxAngle",toward,"MaxAngleFree",free,"LateralAngle",lateral,"BodyMaxAngle",bodyCap,"Smoothing",smoothing);}
  }

  public static final String LASER_MARKERS="META-INF/junran-gun-workshop/lasers/";
  public static final class Laser {
    public String bone="laser",locator="laser_muzzle",point="",color="#FF0000";
    public double length=64,width=.008,thirdLength=2,thirdWidth=.008,min=2;
    public boolean toggleable,defaultOn=true;
    void validate()throws IOException{
      if(bone==null||locator==null||!bone.matches("[a-zA-Z0-9_.-]{1,64}")||!locator.matches("[a-zA-Z0-9_.-]{1,64}"))throw new IOException("出光骨或定位器编号无效");
      if(color==null||!color.matches("#[0-9A-Fa-f]{6}"))throw new IOException("激光颜色须为 #RRGGBB");
      if(!point.isBlank())NativeStudio.position(point);
      range(length,.01,256,"第一人称光束");range(width,.0001,.5,"第一人称线宽");range(thirdLength,.01,16,"第三人称光束");range(thirdWidth,.0001,.5,"第三人称线宽");range(min,0,length,"贴近截断下限");
    }
    JsonObject encode(){return obj("Bone",bone,"Locator",locator,"Color",color,"Length",length,"Width",width,"ThirdPersonLength",thirdLength,"ThirdPersonWidth",thirdWidth,"MinLength",min);}
  }
  public static boolean canLaser(StudioAttachments.Type type){return switch(type){case UPPER_RAIL,LOWER_RAIL,LEFT_RAIL,RIGHT_RAIL->true;default->false;};}
  static void prepareLaser(StudioAttachments.Draft d,StudioModel.Asset asset)throws IOException{
    var laser=d.laser;if(laser==null)return;laser.validate();
    var bones=StudioSizing.bones(asset);
    if(laser.point.isBlank())return;
    double[] xyz=NativeStudio.position(laser.point);
    var emitter=bones.get(laser.bone);
    // Position is authored in the model's original coordinates, before applying its fit and scale.
    if(emitter==null){
      var first=asset.geo().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
      emitter=obj("name",laser.bone,"pivot",xyz);
      first.getAsJsonArray("bones").add(emitter);
    }
    var locators=emitter.getAsJsonObject("locators");if(locators==null){locators=new JsonObject();emitter.add("locators",locators);}
    locators.add(laser.locator,JSON.toJsonTree(xyz));
  }
  static void validateModel(StudioAttachments.Draft d,StudioAttachments.Model part)throws IOException{
    if(part==null)return;
    var bones=StudioSizing.bones(new StudioModel.Asset(part.geometry(),part.texture()));
    StudioStock.model(d,bones);
    if(d.type==StudioAttachments.Type.SCOPE){
      if(d.scopeRaiser&&!bones.containsKey("scope_pos"))throw new IOException("可叠装的底座需要上层安装骨 scope_pos");
      var modes=d.optics.isEmpty()?List.of(new OpticMode(d.scopeTube,d.zoom)):d.optics;
      for(var mode:modes)if(!bones.containsKey(mode.eye()))throw new IOException("瞄具缺少眼位骨骼："+mode.eye());
    }
    if(d.type==StudioAttachments.Type.CHARM&&d.swing!=null){
      for(var bone:List.of("string","charm"))if(!hasGeometry(bones,bone))throw new IOException("动态挂饰需要有实体几何的 "+bone+" 分组");
      if(descends(bones,"fixed","string")||descends(bones,"fixed","charm"))throw new IOException("固定件不能挂在摆动分组下面");
    }
    if(d.laser!=null){
      var emitter=bones.get(d.laser.bone);
      if(emitter==null||!(emitter.get("locators") instanceof JsonObject marks)||!marks.has(d.laser.locator))throw new IOException("缺少激光定位器："+d.laser.bone+" / "+d.laser.locator+"。已有定位器可留空；没有时可填坐标生成。");
    }
  }

  static void validate(StudioAttachments.Draft d)throws IOException{
    if(d.stock!=null){if(d.type!=StudioAttachments.Type.STOCK)throw new IOException("伸缩能力只用于枪托");d.stock.travel(d.size);}
    if(d.laser!=null){if(!canLaser(d.type))throw new IOException("激光模块的主类型须为导轨配件");d.laser.validate();}
    if(d.type==StudioAttachments.Type.SCOPE){
      if(d.optics==null||d.optics.size()>8)throw new IOException("最多制作 8 档瞄具模式");
      for(var optic:d.optics){if(optic==null)throw new IOException("瞄具模式损坏");optic.validate();}
      StudioOpticAnchors.validate(d);
    }
    if(d.type==StudioAttachments.Type.CHARM&&d.swing!=null)d.swing.validate();
    if(d.type==StudioAttachments.Type.SUBWEAPON){
      if(d.subWeapon==null||d.subFire==null)throw new IOException("下挂武器配置损坏");
      if(!d.subWeapon.isBlank())NativeStudio.id(d.subWeapon);
      if(!animations(d.subFire).stream().allMatch(s->s.matches("[a-zA-Z0-9_.:/-]{1,120}")))throw new IOException("开火片段名称不合法");
    }
  }
  private static List<String> animations(String s){return Arrays.stream(s.strip().split("[,，\\s]+")).filter(x->!x.isBlank()).toList();}
  private static void range(double v,double min,double max,String what)throws IOException{StudioAttachments.range(v,min,max,what);}

  static void emit(Path game,StudioAttachments.Draft d,String ns,StudioAttachments.Model part,JsonObject def,Map<String,byte[]> files)throws IOException{
    validateModel(d,part);
    StudioStock.emit(d,files);
    if(d.laser!=null){def.add("Laser",d.laser.encode());if(d.laser.toggleable)files.put(LASER_MARKERS+d.id,(d.laser.defaultOn?"on":"off").getBytes(StandardCharsets.UTF_8));}
    switch(d.type){
      case SCOPE->{
        if(d.scopeRaiser)def.addProperty("AcceptsScope",true);
        if(!d.scopeOnRaiser)def.addProperty("CanMountOnRaiser",false);
        var modes=d.optics.isEmpty()?List.of(new OpticMode(d.scopeTube,d.zoom)):d.optics;
        var fallback=modes.getFirst().encode();fallback.remove("Index");
        if(!d.optics.isEmpty())fallback.add("Modes",JSON.toJsonTree(modes.stream().map(OpticMode::encode).toList()));
        def.add("ScopeInfo",fallback);
      }
      case STOCK->{if(!d.stockAdapter)def.addProperty("RequiresAdapter",false);}
      case CHARM->{
        if(d.swing!=null)def.add("Charm",d.swing.encode());
      }
      case SUBWEAPON->{
        var source=NativeStudio.list(game).stream().filter(g->g.pack.equals(d.pack)&&g.id.equals(d.subWeapon)).findFirst().orElseThrow(()->new IOException("选择一把同包武器作为下挂自己的数据来源"));
        if(source.awaitingModel)throw new IOException("下挂数据来源「"+source.name+"」仍等待导入模型");
        if(source.feed==StudioProjects.Feed.NONE)throw new IOException("这个数据来源没有弹药，不能作为下挂武器");
        var sub=obj("Data",ns+":"+source.id,"AmmoSlot","SubWeapon");
        if(!d.subFire.isBlank())sub.add("Animation",JSON.toJsonTree(animations(d.subFire)));
        def.add("SubWeapon",sub);
        files.put(SUBWEAPON_MARKERS+d.id,d.rarity.getBytes(StandardCharsets.UTF_8));
      }
      default->{}
    }
  }
  private static boolean descends(Map<String,JsonObject> bones,String name,String parent){
    var seen=new HashSet<String>();
    while(bones.containsKey(name)&&seen.add(name)){if(name.equals(parent))return true;name=text(bones.get(name),"parent","");}
    return false;
  }
  private static boolean hasGeometry(Map<String,JsonObject> bones,String parent){
    return bones.entrySet().stream().anyMatch(entry->descends(bones,entry.getKey(),parent)&&
        (!arr(entry.getValue(),"cubes").isEmpty()||entry.getValue().has("poly_mesh")));
  }
}
