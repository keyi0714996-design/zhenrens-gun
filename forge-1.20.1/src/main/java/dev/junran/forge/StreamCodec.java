package dev.junran.forge;
import net.minecraft.network.FriendlyByteBuf;
import java.util.function.*;
public record StreamCodec<T>(BiConsumer<FriendlyByteBuf,T> writer, Function<FriendlyByteBuf,T> reader) {
    public void encode(FriendlyByteBuf b,T v){writer.accept(b,v);}
    public T decode(FriendlyByteBuf b){return reader.apply(b);}
    public static <T> StreamCodec<T> of(BiConsumer<FriendlyByteBuf,T> w,Function<FriendlyByteBuf,T> r){return new StreamCodec<>(w,r);}
    public static <T> StreamCodec<T> unit(T v){return of((b,t)->{},b->v);}
    public <U> StreamCodec<U> map(Function<T,U> read,Function<U,T> write){return of((b,v)->encode(b,write.apply(v)),b->read.apply(decode(b)));}
    public interface Make1<A,T> { T make(A v0); }
    public static <A,T> StreamCodec<T> composite(
            StreamCodec<A> c0,Function<T,A> f0,
            Make1<A,T> ctor){
        return of((buf,v)->{
            c0.encode(buf,f0.apply(v));
        },buf->ctor.make(c0.decode(buf)));
    }
    public interface Make2<A,B,T> { T make(A v0,B v1); }
    public static <A,B,T> StreamCodec<T> composite(
            StreamCodec<A> c0,Function<T,A> f0,
            StreamCodec<B> c1,Function<T,B> f1,
            Make2<A,B,T> ctor){
        return of((buf,v)->{
            c0.encode(buf,f0.apply(v));
            c1.encode(buf,f1.apply(v));
        },buf->ctor.make(c0.decode(buf),c1.decode(buf)));
    }
    public interface Make3<A,B,C,T> { T make(A v0,B v1,C v2); }
    public static <A,B,C,T> StreamCodec<T> composite(
            StreamCodec<A> c0,Function<T,A> f0,
            StreamCodec<B> c1,Function<T,B> f1,
            StreamCodec<C> c2,Function<T,C> f2,
            Make3<A,B,C,T> ctor){
        return of((buf,v)->{
            c0.encode(buf,f0.apply(v));
            c1.encode(buf,f1.apply(v));
            c2.encode(buf,f2.apply(v));
        },buf->ctor.make(c0.decode(buf),c1.decode(buf),c2.decode(buf)));
    }
    public interface Make4<A,B,C,D,T> { T make(A v0,B v1,C v2,D v3); }
    public static <A,B,C,D,T> StreamCodec<T> composite(
            StreamCodec<A> c0,Function<T,A> f0,
            StreamCodec<B> c1,Function<T,B> f1,
            StreamCodec<C> c2,Function<T,C> f2,
            StreamCodec<D> c3,Function<T,D> f3,
            Make4<A,B,C,D,T> ctor){
        return of((buf,v)->{
            c0.encode(buf,f0.apply(v));
            c1.encode(buf,f1.apply(v));
            c2.encode(buf,f2.apply(v));
            c3.encode(buf,f3.apply(v));
        },buf->ctor.make(c0.decode(buf),c1.decode(buf),c2.decode(buf),c3.decode(buf)));
    }
    public interface Make5<A,B,C,D,E,T> { T make(A v0,B v1,C v2,D v3,E v4); }
    public static <A,B,C,D,E,T> StreamCodec<T> composite(
            StreamCodec<A> c0,Function<T,A> f0,
            StreamCodec<B> c1,Function<T,B> f1,
            StreamCodec<C> c2,Function<T,C> f2,
            StreamCodec<D> c3,Function<T,D> f3,
            StreamCodec<E> c4,Function<T,E> f4,
            Make5<A,B,C,D,E,T> ctor){
        return of((buf,v)->{
            c0.encode(buf,f0.apply(v));
            c1.encode(buf,f1.apply(v));
            c2.encode(buf,f2.apply(v));
            c3.encode(buf,f3.apply(v));
            c4.encode(buf,f4.apply(v));
        },buf->ctor.make(c0.decode(buf),c1.decode(buf),c2.decode(buf),c3.decode(buf),c4.decode(buf)));
    }
    public interface Make6<A,B,C,D,E,F,T> { T make(A v0,B v1,C v2,D v3,E v4,F v5); }
    public static <A,B,C,D,E,F,T> StreamCodec<T> composite(
            StreamCodec<A> c0,Function<T,A> f0,
            StreamCodec<B> c1,Function<T,B> f1,
            StreamCodec<C> c2,Function<T,C> f2,
            StreamCodec<D> c3,Function<T,D> f3,
            StreamCodec<E> c4,Function<T,E> f4,
            StreamCodec<F> c5,Function<T,F> f5,
            Make6<A,B,C,D,E,F,T> ctor){
        return of((buf,v)->{
            c0.encode(buf,f0.apply(v));
            c1.encode(buf,f1.apply(v));
            c2.encode(buf,f2.apply(v));
            c3.encode(buf,f3.apply(v));
            c4.encode(buf,f4.apply(v));
            c5.encode(buf,f5.apply(v));
        },buf->ctor.make(c0.decode(buf),c1.decode(buf),c2.decode(buf),c3.decode(buf),c4.decode(buf),c5.decode(buf)));
    }
}
