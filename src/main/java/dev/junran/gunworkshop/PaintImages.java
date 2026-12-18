package dev.junran.gunworkshop;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.nio.ByteBuffer;
import java.util.UUID;

public final class PaintImages {
    public static final int SIDE=2048, MAX_PNG=18*1024*1024;
    public static BufferedImage read(InputStream stream,int maxSide,boolean atlas) throws IOException {
        var reader=ImageIO.getImageReadersByFormatName("png").next();
        try(var input=new MemoryCacheImageInputStream(stream)){
            reader.setInput(input,true,true);
            int w=reader.getWidth(0),h=reader.getHeight(0);
            if(w<1 || h<1 || w>maxSide || h>maxSide || (atlas && (w!=SIDE || h!=SIDE)))
                throw new IOException("Invalid artwork dimensions: "+w+" × "+h);
            return reader.read(0);
        } finally { reader.dispose(); }
    }
    public static byte[] png(BufferedImage image) throws IOException {
        var out=new ByteArrayOutputStream();
        if(!ImageIO.write(image,"PNG",out))throw new IOException("PNG encoder unavailable");
        return out.toByteArray();
    }
    public static UUID id(byte[] png){
        try {
            var bytes=ByteBuffer.wrap(MessageDigest.getInstance("SHA-256").digest(png));
            return new UUID(bytes.getLong(),bytes.getLong());
        } catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    public static void store(Path destination,byte[] bytes) throws IOException {
        var directory=destination.toAbsolutePath().getParent();
        Files.createDirectories(directory);
        var tmp=Files.createTempFile(directory,"gun-paint-",".tmp");
        try{
            Files.write(tmp,bytes);
            try{Files.move(tmp,destination,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException ex){Files.move(tmp,destination,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
    private PaintImages(){}
}
