package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.CustomData;
import com.google.gson.*;
import io.netty.buffer.ByteBuf;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import dev.junran.forge.*;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.OnDatapackSyncEvent;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;

/** SBW replaces the declared Type with the resource key while loading standalone launchables.
 * Read Type from the winning server resource; retain SBW's parsed Data. Never guess a namespace. */
public final class LaunchableCatalog {
    public record Row(String source,String entityId,String data) implements CustomPacketPayload {
        static final Type<Row> ID=new Type<>(Row.class,new ResourceLocation("junran_gun_workshop:launchable_row"));
        static final StreamCodec<Row> CODEC=StreamCodec.composite(
            ByteBufCodecs.stringUtf8(256),Row::source, ByteBufCodecs.stringUtf8(200),Row::entityId,
            ByteBufCodecs.stringUtf8(8192),Row::data,Row::new);
        public Type<Row> type(){return ID;}
    }
    private static final Map<String,Row> client=new LinkedHashMap<>();
    public static List<Row> rows(){return List.copyOf(client.values());}
    public static void clear(){client.clear();}
    private static List<Row> read(ResourceManager resources){
        var result=new ArrayList<Row>();
        for(var e:CustomData.LAUNCHABLE_ENTITY.entrySet()){
            var id=ResourceLocation.tryParse(e.getKey());
            if(id==null||e.getKey().length()>256)continue;
            var file=id.withPath("sbw/launchable/"+id.getPath()+".json");
            try(var input=resources.openAsReader(file)){
                var doc=JsonParser.parseReader(input).getAsJsonObject();
                var type=doc.has("Type")?ResourceLocation.tryParse(doc.get("Type").getAsString()):id;
                if(type==null||type.toString().length()>200||!BuiltInRegistries.ENTITY_TYPE.containsKey(type))continue;
                var data=e.getValue().data;
                String payload=data==null?"":data.toString();
                if(payload.length()<=8192)result.add(new Row(e.getKey(),type.toString(),payload));
            }catch(Exception ex){com.mojang.logging.LogUtils.getLogger().warn("Cannot read launchable preset {}",file,ex);}
        }
        return result;
    }
    public static void register(IEventBus bus){
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->e.registrar("1").playToClient(Row.ID,Row.CODEC,(r,c)->{
            if(r.source.isEmpty())clear();else client.put(r.source,r);
        }));
        MinecraftForge.EVENT_BUS.addListener((OnDatapackSyncEvent e)->{
            var players=e.getPlayer()!=null?java.util.List.of(e.getPlayer()):e.getPlayerList().getPlayers();if(players.isEmpty())return;
            var values=read(e.getPlayerList().getServer().getResourceManager());
            for(var player:players){
                PacketDistributor.sendToPlayer(player,new Row("","",""));
                for(var row:values)PacketDistributor.sendToPlayer(player,row);
            }
        });
    }
}
