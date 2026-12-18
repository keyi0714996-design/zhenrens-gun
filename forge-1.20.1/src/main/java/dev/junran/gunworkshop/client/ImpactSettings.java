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

public final class ImpactSettings extends Screen {
    private record Row(String key,String name,boolean open){}
    private final Screen parent;private final List<Row> rows=new ArrayList<>();private final List<Button> controls=new ArrayList<>();
    private EditBox query;private Button back,next,master;private int page;private String gun="",search="";
    private static Component tr(String k){return Component.translatable("junran.link."+k);}
    public ImpactSettings(Screen parent){super(tr("impact"));this.parent=parent;}
    private boolean live(){return minecraft.player!=null&&minecraft.getConnection()!=null;}
    private Button button(int x,int y,int w,Component text,Runnable act){return addRenderableWidget(Button.builder(text,b->act.run()).bounds(x,y,w,20).build());}
    protected void init(){
        int w=Math.min(375,width-12),x=(width-w)/2;controls.clear();
        master=button(x,24,w,tr("master"),()->{
            if(LinkProvider.canEditImpact())PacketDistributor.sendToServer(new BlockHoles.Request((LinkProvider.holeFlags()&4)==0?1:0));
        });
        query=addRenderableWidget(new EditBox(font,x,49,w,18,tr("search")));query.setHint(tr("search"));query.setValue(search);
        int n=Math.max(1,(height-114)/22);for(int i=0;i<n;i++){final int slot=i;controls.add(button(x,72+i*22,w,Component.empty(),()->choose(slot)));}
        back=button(x,height-28,32,Component.literal("‹"),()->{page--;refresh();});
        next=button(x+w-32,height-28,32,Component.literal("›"),()->{page++;refresh();});
        button(width/2-48,height-28,96,Component.translatable("gui.back"),this::onClose);
        query.setResponder(v->{page=0;search=v;list();});
        if(LinkProvider.impactReady()){PacketDistributor.sendToServer(new BlockHoles.Request(-1));PacketDistributor.sendToServer(new HoleRules.Edit("",-1));}
        list();
    }
    private void list(){rows.clear();if(gun.isEmpty()){
        rows.add(new Row(HoleRules.KEEP,tr("keepMarks").getString(),false));rows.add(new Row(HoleRules.VEHICLE,tr("vehicles").getString(),false));rows.add(new Row(HoleRules.TURRET,tr("turrets").getString(),false));
        BuiltInRegistries.ITEM.entrySet().stream().filter(e->e.getValue() instanceof GunItem).sorted(Comparator.comparing(e->e.getKey().location().toString())).forEach(e->rows.add(new Row(e.getKey().location().toString(),e.getValue().getDescription().getString(),true)));
    }else{
        var item=BuiltInRegistries.ITEM.get(new ResourceLocation(gun));rows.add(new Row(gun,tr("gunDefault").getString()+" · "+item.getDescription().getString(),false));
        var ammo=GunData.from(item.getDefaultInstance()).get(GunProp.AMMO_CONSUMER);
        for(int i=0;i<ammo.size();i++){var c=ammo.get(i);String label=String.join(" / ",c.getAmmo().stream().map(a->{var id=ResourceLocation.tryParse(a);return id==null?a:BuiltInRegistries.ITEM.getOptional(id).map(it->it.getDescription().getString()).orElse(a);}).toList());
            var projectile=c.getProjectile();var model=GunData.from(item.getDefaultInstance()).get(GunProp.PROJECTILE);String trace=projectile!=null&&projectile.value!=null?projectile.value.getId():model==null?"":model.getId();
            if(trace!=null&&!trace.isEmpty()&&!c.getAmmo().contains(trace))label=label+" · "+trace;rows.add(new Row(HoleRules.key(gun,c,i),(i+1)+". "+label,false));}
    }
    String q=search.strip().toLowerCase(Locale.ROOT);rows.removeIf(r->!q.isEmpty()&&!(r.key+" "+r.name).toLowerCase(Locale.ROOT).contains(q));refresh();}
    private int value(String k){if(!live())return -1;var n=minecraft.player.getPersistentData().getCompound("JunranImpactRules");return n.contains(k)?n.getInt(k):k.startsWith("@")?0:-1;}
    private void choose(int slot){
        if(!LinkProvider.impactReady())return;
        var r=rows.get(page*controls.size()+slot);if(r.open){gun=r.key;page=0;query.setValue("");list();return;}
        if(!LinkProvider.canEditImpact())return;
        int v=value(r.key);PacketDistributor.sendToServer(new HoleRules.Edit(r.key,r.key.startsWith("@")?1-v:v==3?-1:v+1));}
    private void refresh(){if(controls.isEmpty())return;int f=LinkProvider.holeFlags();boolean ready=LinkProvider.impactReady(),edit=LinkProvider.canEditImpact();
        master.active=edit;master.setMessage(!ready?tr("holesUnavailable"):tr("master").copy().append(" : ").append(Component.translatable((f&4)!=0?"options.on":"options.off")));
        int n=controls.size(),last=Math.max(0,(rows.size()-1)/n);page=net.minecraft.util.Mth.clamp(page,0,last);query.active=ready;back.active=ready&&page>0;next.active=ready&&page<last;
        for(int i=0;i<n;i++){var b=controls.get(i);int k=page*n+i;b.visible=k<rows.size();if(!b.visible)continue;var r=rows.get(k);int v=value(r.key);
            String suffix=r.open?"  ›":r.key.startsWith("@")?" : "+Component.translatable(v==1?"options.on":"options.off").getString():" : "+tr(switch(v){case 0->"none";case 1->"light";case 2->"normal";case 3->"strong";default->"inherit";}).getString();
            b.setMessage(Component.literal(font.plainSubstrByWidth(r.name,b.getWidth()-font.width(suffix)-12)+suffix));b.active=r.open?ready:edit;b.setTooltip(Tooltip.create(Component.literal(r.name+"\n"+r.key)));}}
    public void tick(){refresh();}
    public boolean isPauseScreen(){return false;}
    public void onClose(){if(!gun.isEmpty()){gun="";page=0;query.setValue("");list();}else minecraft.setScreen(parent);}
    public void render(GuiGraphics g,int x,int y,float t){super.render(g,x,y,t);g.drawCenteredString(font,title,width/2,9,0xffffff);}
}
