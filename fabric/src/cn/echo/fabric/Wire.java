package cn.echo.fabric;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

record Wire(byte[] bytes) implements CustomPayload {
    static final Id<Wire> TYPE=new Id<>(Identifier.of("echo","music"));
    static final PacketCodec<RegistryByteBuf,Wire> CODEC=PacketCodec.of((w,b)->b.writeBytes(w.bytes),b->{
        int n=b.readableBytes();
        if(n>24001){b.skipBytes(n);return new Wire(new byte[0]);}
        byte[] data=new byte[n];b.readBytes(data);return new Wire(data);
    });
    public Id<Wire> getId(){return TYPE;}
}
