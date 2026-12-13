package cz.honzasik.hontun.bot;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.CorruptedFrameException;
import net.minecraft.network.Varint21FrameDecoder;

import java.util.List;

final class BotFrameDecoder extends Varint21FrameDecoder {
    private final LeanFilter lean;

    BotFrameDecoder(LeanFilter lean) {
        super(null);
        this.lean = lean;
    }

    @Override
    protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
        int start = in.readerIndex(), end = in.writerIndex();
        int length = 0, size = 0;
        while (true) {
            if (size == 3) throw new CorruptedFrameException("length wider than 21-bit");
            if (start + size >= end) return;
            byte b = in.getByte(start + size);
            length |= (b & 0x7F) << (7 * size);
            size++;
            if (b >= 0) break;
        }
        if (length == 0) throw new CorruptedFrameException("Frame length cannot be zero");
        int at = start + size;
        if (end - at < length) return;
        if (lean.consumed(in, at, length)) {
            in.readerIndex(at + length);
            return;
        }
        in.readerIndex(at);
        out.add(in.readBytes(length));
    }
}
