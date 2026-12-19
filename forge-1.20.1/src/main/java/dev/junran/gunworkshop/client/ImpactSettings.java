package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.data.gun.*;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import dev.junran.gunworkshop.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import dev.junran.forge.PacketDistributor;
import java.util.*;
import net.minecraft.world.item.ItemStack;

public final class ImpactSettings extends Screen {
    private record Row(String key,String name,boolean open){}
    private final Screen parent;private final List<Row> rows=new ArrayList<>();private final List<Button> controls=new ArrayList<>();
    private EditBox query;private Button back,next,master,recorder;private int page;private String gun="",search="";
    private static Component tr(String k){return Component.translatable("junran.link."+k);}
    public ImpactSettings(Screen parent){super(tr("impact"));this.parent=parent;}
    private boolean live(){return minecraft.player!=null&&minecraft.getConnection()!=null;}
    private Button button(int x,int y,int w,Component text,Runnable act){return addRenderableWidget(Button.builder(text,b->act.run()).bounds(x,y,w,20).build());}
    protected void init(){
        int w=Math.min(375,width-12),x=(width-w)/2;controls.clear();
        int split=w*3/5;
        recorder=button(x+split+2,24,w-split-2,tr("recorder"),()->minecraft.setScreen(new FlightViewer(this)));
        master=button(x,24,split-2,tr("master"),()->{
            if(LinkProvider.canEditImpact())PacketDistributor.sendToServer(new BlockHoles.Request((LinkProvider.holeFlags()&4)==0?1:0));
        });
        query=addRenderableWidget(new EditBox(font,x,49,w,18,tr("search")));query.setHint(tr("search"));query.setValue(search);
        int n=Math.max(1,(height-114)/22);for(int i=0;i<n;i++){final int slot=i;controls.add(button(x,72+i*22,w,Component.empty(),()->choose(slot)));}
        back=button(x,height-28,32,Component.literal("‹"),()->{page--;refresh();});
        next=button(x+w-32,height-28,32,Component.literal("›"),()->{page++;refresh();});
        button(width/2-48,height-28,96,Component.translatable("gui.back"),this::onClose);
        query.setResponder(v->{page=0;search=v;list();});
        if(live()){PacketDistributor.sendToServer(new BlockHoles.Request(-1));PacketDistributor.sendToServer(new HoleRules.Edit("",-1));}
        list();
    }
    private void list(){rows.clear();if(gun.isEmpty()){
        rows.add(new Row(HoleRules.BOUNCE,tr("ricochet").getString(),false));
        rows.add(new Row(HoleRules.PASS,tr("breakthrough").getString(),false));
        rows.add(new Row(HoleRules.BODIES,tr("bodies").getString(),false));
        rows.add(new Row(HoleRules.DECALS,tr("decals").getString(),false));
        rows.add(new Row(HoleRules.KEEP,tr("keepMarks").getString(),false));rows.add(new Row(HoleRules.VEHICLE,tr("vehicles").getString(),false));rows.add(new Row(HoleRules.TURRET,tr("turrets").getString(),false));
        BuiltInRegistries.ITEM.entrySet().stream().filter(e->e.getValue() instanceof GunItem&&dev.junran.gunworkshop.bridge.PackBridge.laser(e.getValue().getDefaultInstance())==null).sorted(Comparator.comparing(e->e.getKey().location().toString())).forEach(e->rows.add(new Row(e.getKey().location().toString(),e.getValue().getDescription().getString(),true)));
    }else{
        var item=BuiltInRegistries.ITEM.get(new ResourceLocation(gun));rows.add(new Row(gun,tr("gunDefault").getString()+" · "+item.getDescription().getString(),false));
        var ammo=GunData.from(item.getDefaultInstance()).get(GunProp.AMMO_CONSUMER);
        for(int i=0;i<ammo.size();i++){var c=ammo.get(i);String label=String.join(" / ",c.getAmmo().stream().map(a->{var id=ResourceLocation.tryParse(a);return id==null?a:BuiltInRegistries.ITEM.getOptional(id).map(it->it.getDescription().getString()).orElse(a);}).toList());
            var projectile=c.getProjectile();var model=GunData.from(item.getDefaultInstance()).get(GunProp.PROJECTILE);String trace=projectile!=null&&projectile.value!=null?projectile.value.getId():model==null?"":model.getId();
            if(trace!=null&&!trace.isEmpty()&&!c.getAmmo().contains(trace))label=label+" · "+trace;rows.add(new Row(HoleRules.key(gun,c,i),(i+1)+". "+label,false));}
    }
    String q=search.strip().toLowerCase(Locale.ROOT);rows.removeIf(r->!q.isEmpty()&&!(r.key+" "+r.name).toLowerCase(Locale.ROOT).contains(q));refresh();}
    private int value(String k){if(!live())return -1;var n=minecraft.player.getPersistentData().getCompound("JunranImpactRules");return k.startsWith("@")?(HoleRules.enabled(n,k)?1:0):n.contains(k)?n.getInt(k):-1;}
    private static final class Editor extends Screen {
        private final ImpactSettings parent;
        private final String gun,ammo,key;
        private final boolean automatic;
        private final ImpactProfile base;
        private int x,y,w;
        private Button tier;
        private record Line(ImpactProfile.Field field,EditBox input,Button set,Button reset){}
        private final List<Line> lines=new ArrayList<>();
        Editor(ImpactSettings parent,Row row,ItemStack stack){
            super(Component.literal(row.name));
            this.parent=parent;gun=parent.gun;key=row.key;ammo=key.equals(gun)?"":key;
            var preset=ImpactProfile.preset(gun,ammo);automatic=preset==null;
            if(automatic){
                var data=GunData.from(stack);
                preset=ImpactProfile.automatic(data.get(GunProp.DAMAGE),data.get(GunProp.VELOCITY));
            }
            base=preset;
        }
        private Button action(int left,int top,int size,Component text,Runnable task){
            return addRenderableWidget(Button.builder(text,b->task.run()).bounds(left,top,size,20).build());
        }
        private void send(String id,int value){
            if(LinkProvider.canEditImpact())PacketDistributor.sendToServer(new HoleRules.Edit(id,value));
        }
        private static int parse(EditBox input){return input.getValue().isEmpty()?-1:Integer.parseInt(input.getValue());}
        protected void init(){
            lines.clear();w=Math.min(375,width-16);x=(width-w)/2;y=Math.max(2,(height-212)/2);
            tier=action(x,y+17,w,Component.empty(),()->{int n=parent.value(key);send(key,n==3?-1:n+1);});
            tier.setTooltip(Tooltip.create(tr("tierHint")));
            for(var field:ImpactProfile.Field.values()){
                int top=y+48+field.ordinal()*41;
                var input=addRenderableWidget(new EditBox(font,x+w-147,top+2,46,16,tr(field.id)));
                input.setMaxLength(4);input.setFilter(s->s.matches("[0-9]{0,4}"));
                input.setTooltip(Tooltip.create(tr(field.id+"Hint")));
                var set=action(x+w-96,top,42,tr("applyValue"),()->{
                    int n=parse(input);if(field.valid(n)){send(field.prefix+key,n);input.setValue("");}
                });
                var reset=action(x+w-51,top,51,tr("inherit"),()->{send(field.prefix+key,-1);input.setValue("");});
                lines.add(new Line(field,input,set,reset));
            }
            action(width/2-48,y+190,96,Component.translatable("gui.back"),this::onClose);
            tick();
        }
        public void tick(){
            if(minecraft.player==null){onClose();return;}
            var values=minecraft.player.getPersistentData().getCompound("JunranImpactRules");
            boolean edit=LinkProvider.canEditImpact();tier.active=edit;
            tier.setMessage(tr("tier").copy().append(" : ").append(tierLabel(parent.value(key))));
            for(var line:lines){
                var field=line.field;line.input.setEditable(edit);
                line.set.active=edit&&field.valid(parse(line.input));
                line.reset.active=edit&&HoleRules.setting(values,field,key)>0;
            }
        }
        public void render(GuiGraphics g,int mx,int my,float pt){
            super.render(g,mx,my,pt);
            if(minecraft.player==null)return;
            var values=minecraft.player.getPersistentData().getCompound("JunranImpactRules");
            double scale=HoleRules.scale(values,"",gun,ammo,true);
            g.drawCenteredString(font,font.plainSubstrByWidth(title.getString(),w),width/2,y+3,0xffffff);
            for(var line:lines){
                var field=line.field;int top=y+48+field.ordinal()*41;
                int resolved=HoleRules.resolve(values,field,gun,ammo,base,scale>0?scale:1);
                boolean own=HoleRules.setting(values,field,key)>0;
                String origin=own?"manualValue":HoleRules.setting(values,field,gun)>0?"gunDefault":automatic?"autoValue":"presetValue";
                String label=tr(field.id).getString()+"  "+resolved+(field==ImpactProfile.Field.DESTRUCTION?"%":"");
                g.drawString(font,label,x,top+6,own?0x78dafa:0xffffff);
                g.drawString(font,tr(origin).getString()+"  ·  "+field.min+"–"+field.max,x,top+23,0xb1bfd1);
            }
            g.drawCenteredString(font,tr(scale<=0?"tierOff":automatic?"autoNote":"fieldNote"),width/2,y+174,scale<=0?0xffb870:0xb1bfd1);
        }
        public void onClose(){minecraft.setScreen(parent);}
        public boolean isPauseScreen(){return false;}
    }
    private static Component tierLabel(int v){return tr(switch(v){case 0->"none";case 1->"light";case 2->"normal";case 3->"strong";default->"inherit";});}
    private void choose(int slot){
        if(!LinkProvider.impactReady())return;
        var r=rows.get(page*controls.size()+slot);if(r.open){gun=r.key;page=0;query.setValue("");list();return;}
        if(!r.key.startsWith("@")){
            var id=ResourceLocation.tryParse(gun);
            if(id!=null)minecraft.setScreen(new Editor(this,r,BuiltInRegistries.ITEM.get(id).getDefaultInstance()));
            return;
        }
        if(LinkProvider.canEditImpact())PacketDistributor.sendToServer(new HoleRules.Edit(r.key,1-value(r.key)));}
    private void refresh(){if(controls.isEmpty())return;int f=LinkProvider.holeFlags();boolean ready=LinkProvider.impactReady(),edit=LinkProvider.canEditImpact();
        recorder.active=edit;master.active=edit;master.setMessage(!ready?tr("holesUnavailable"):tr("master").copy().append(" : ").append(Component.translatable((f&4)!=0?"options.on":"options.off")));
        int n=controls.size(),last=Math.max(0,(rows.size()-1)/n);page=net.minecraft.util.Mth.clamp(page,0,last);query.active=ready;back.active=ready&&page>0;next.active=ready&&page<last;
        for(int i=0;i<n;i++){var b=controls.get(i);int k=page*n+i;b.visible=k<rows.size();if(!b.visible)continue;var r=rows.get(k);int v=value(r.key);
            String suffix=r.open?"  ›":r.key.startsWith("@")?" : "+Component.translatable(v==1?"options.on":"options.off").getString():" : "+tierLabel(v).getString()+"  ›";
            b.setMessage(Component.literal(font.plainSubstrByWidth(r.name,b.getWidth()-font.width(suffix)-12)+suffix));b.active=r.key.startsWith("@")?edit:ready;b.setTooltip(Tooltip.create(Component.literal(r.name+"\n"+r.key)));}}
    public void tick(){refresh();}
    public boolean isPauseScreen(){return false;}
    public void onClose(){if(!gun.isEmpty()){gun="";page=0;query.setValue("");list();}else minecraft.setScreen(parent);}
    public void render(GuiGraphics g,int x,int y,float t){super.render(g,x,y,t);g.drawCenteredString(font,title,width/2,9,0xffffff);}
}
