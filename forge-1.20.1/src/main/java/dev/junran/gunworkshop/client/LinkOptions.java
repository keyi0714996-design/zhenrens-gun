package dev.junran.gunworkshop.client;

import java.util.*;
import dev.junran.gunworkshop.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.config.*;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.client.event.*;
import dev.junran.forge.PacketDistributor;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import org.lwjgl.glfw.GLFW;

/** The list is a view of each loaded config spec; the provider remains the only writer of its own settings. */
public final class LinkOptions extends Screen {
    private final Screen parent;private LinkProvider provider=LinkProvider.SBW;private int page;private EditBox query;
    private final List<Button> slots=new ArrayList<>();private Button prev,next,editor,impact;
    private final Map<LinkProvider,List<Row>> catalog=new EnumMap<>(LinkProvider.class);
    private record Row(String key,java.util.function.Supplier<String> text,String hint){}
    public LinkOptions(Screen parent){super(Component.translatable("junran.link.title"));this.parent=parent;}
    private static Component tr(String k){return Component.translatable("junran.link."+k);}
    private Button btn(int x,int y,int w,Component label,Runnable click){return addRenderableWidget(Button.builder(label,b->click.run()).bounds(x,y,w,20).build());}
    private void openOriginal(){
        if(!provider.available())return;
        ModList.get().getModContainerById(provider.id).ifPresent(c->{
            var factory=net.minecraftforge.client.ConfigScreenHandler.getScreenFactoryFor(c.getModInfo());
            factory.ifPresent(f->minecraft.setScreen(f.apply(minecraft,this)));
        });
    }
    @Override protected void init(){int x=width/2-Math.min(410,width-12)/2,w=Math.min(410,width-12);slots.clear();
        var providers=LinkProvider.values();int n=providers.length;
        for(int j=0;j<n;j++){
            var target=providers[j];
            var tab=btn(x+j*w/n,24,w/n-2,Component.literal(target.label),()->{
                if(!target.available())return;
                provider=target;page=0;query.setValue("");refresh();
            });
            tab.active=target.available();
            tab.setTooltip(Tooltip.create(tab.active?Component.literal(target.label+" "+target.version()):target.unavailableReason()));
        }
        query=new EditBox(font,x,49,w,18,tr("search"));query.setHint(tr("search"));addRenderableWidget(query);
        int rows=Math.max(1,(height-129)/21);for(int i=0;i<rows;i++){final int index=i;slots.add(btn(x,72+21*i,w,Component.empty(),()->{}));}
        prev=btn(x,height-52,25,Component.literal("‹"),()->{page--;refresh();});next=btn(x+28,height-52,25,Component.literal("›"),()->{page++;refresh();});
        editor=btn(x+56,height-52,w-56,tr("original"),this::openOriginal);
        impact=btn(x,height-26,w/2-1,tr("impact"),()->{if(LinkProvider.impactReady())minecraft.setScreen(new ImpactSettings(this));});
        btn(x+w/2,height-26,w-w/2,Component.translatable("gui.back"),this::onClose);query.setResponder(v->{page=0;refresh();});catalog.clear();refresh();}
    private void walk(List<Row> rows,ModConfig f,ForgeConfigSpec spec,UnmodifiableConfig section,List<String> prefix){for(var e:section.entrySet()){var path=new ArrayList<>(prefix);path.add(e.getKey());Object o=e.getValue();if(o instanceof UnmodifiableConfig sub){walk(rows,f,spec,sub,path);continue;}if(!(o instanceof ForgeConfigSpec.ConfigValue<?> v))continue;
        var meta=(ForgeConfigSpec.ValueSpec)spec.getSpec().get(path);String key=String.join(".",path),label=meta.getTranslationKey()==null?key:Component.translatableWithFallback(meta.getTranslationKey(),key).getString();String info=f.getFileName()+" · "+f.getType()+" · "+(meta.needsWorldRestart()?"restart":"live")+"\n"+key+(meta.getComment()==null?"":"\n"+meta.getComment());
        rows.add(new Row(key+" "+label,()->label+" : "+(spec.isLoaded()?String.valueOf(v.get()):tr("unloaded").getString()),info));}}
    private List<Row> rows(){if(!provider.available())return List.of();String q=query.getValue().strip().toLowerCase(Locale.ROOT);var list=catalog.computeIfAbsent(provider,unused->{List<Row> a=new ArrayList<>();for(var f:net.minecraftforge.fml.config.ConfigTracker.INSTANCE.fileMap().values())if(f.getModId().equals(provider.id)&&f.getSpec() instanceof ForgeConfigSpec spec)walk(a,f,spec,spec.getValues(),List.of());a.sort(Comparator.comparing(Row::key));return a;});return q.isEmpty()?list:list.stream().filter(v->v.key.toLowerCase(Locale.ROOT).contains(q)).toList();}
    private void refresh(){if(query==null||slots.isEmpty())return;
        boolean ready=LinkProvider.impactReady();
        if(impact.active!=ready){impact.active=ready;impact.setTooltip(ready?null:Tooltip.create(tr("holesUnavailable")));}
        query.active=editor.active=provider.available();
        var list=rows();int n=slots.size(),pages=Math.max(1,(list.size()+n-1)/n);page=net.minecraft.util.Mth.clamp(page,0,pages-1);prev.active=page>0;next.active=page+1<pages;for(int i=0;i<n;i++){var b=slots.get(i);int at=page*n+i;b.visible=at<list.size();if(!b.visible)continue;var v=list.get(at);b.setMessage(Component.literal(font.plainSubstrByWidth(v.text.get(),b.getWidth()-12)));b.active=false;b.setTooltip(Tooltip.create(Component.literal(v.text.get()+"\n"+v.hint)));}}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void tick(){refresh();}
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public void render(GuiGraphics g,int x,int y,float t){super.render(g,x,y,t);g.drawCenteredString(font,title.copy().append(" · "+provider.label),width/2,9,0xffffff);if(rows().isEmpty())g.drawCenteredString(font,tr(provider.available()?"empty":"absent"),width/2,78,0xb0b0b0);}
}
