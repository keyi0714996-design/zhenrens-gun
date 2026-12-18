package dev.junran.gunworkshop.bridge;
import com.google.gson.*;import java.nio.file.*;import java.nio.charset.StandardCharsets;import java.io.*;
/** Optional corrections outside the source ZIP. Pivots use the source Bedrock model's pixel coordinates. */
final class BridgeMounts {
 static JsonObject root=new JsonObject();static void load(Path game)throws IOException{Path f=game.resolve("config/sbw-tacz-mounts.json");root=new JsonObject();if(Files.notExists(f))return;try{root=JsonParser.parseString(Files.readString(f)).getAsJsonObject();}catch(RuntimeException err){com.mojang.logging.LogUtils.getLogger().warn("Ignoring invalid sbw-tacz-mounts.json: {}",err.getMessage());}}
 static JsonObject gun(String id){return PackInput.object(root.get(id));}static byte[] signature(){return root.toString().getBytes(StandardCharsets.UTF_8);}
}
