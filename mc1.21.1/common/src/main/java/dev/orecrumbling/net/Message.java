package dev.orecrumbling.net;

import dev.orecrumbling.OreCrumbling;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Arrays;

/**
 * Server-to-client messages. There are no client-to-server messages: the server decides everything.
 * Decoding refuses arrays longer than MAX and trims them to a common length, so a bad packet can't index out of
 * range or make the client allocate huge arrays.
 */
public sealed interface Message extends CustomPacketPayload permits Message.Cracks, Message.Crumble, Message.Config {

    /** Crack counts for some ores (0 = no longer cracked). stage: texture stage, or one of the STAGE_ values. */
    record Cracks(boolean replaceAll, long[] pos, int[] cracks, byte[] stage) implements Message {
        public static final int MAX = 16384;
        /** No crack texture. */
        public static final byte STAGE_NONE = -1;
        /** Not sent; the client works it out from the vein. */
        public static final byte STAGE_UNKNOWN = -2;
        public static final Type<Cracks> TYPE = new Type<>(OreCrumbling.id("cracks"));
        public static final StreamCodec<FriendlyByteBuf, Cracks> CODEC = StreamCodec.ofMember(Cracks::write, Cracks::read);

        public Cracks {
            int n = Math.min(Math.min(pos.length, cracks.length), Math.min(stage.length, MAX));
            if (n != pos.length || n != cracks.length || n != stage.length) {
                pos = Arrays.copyOf(pos, n);
                cracks = Arrays.copyOf(cracks, n);
                stage = Arrays.copyOf(stage, n);
            }
        }

        public static Cracks read(FriendlyByteBuf buf) {
            return new Cracks(buf.readBoolean(), buf.readLongArray(null, MAX), buf.readVarIntArray(MAX), buf.readByteArray(MAX));
        }

        public void write(FriendlyByteBuf buf) {
            buf.writeBoolean(replaceAll);
            buf.writeLongArray(pos);
            buf.writeVarIntArray(cracks);
            buf.writeByteArray(stage);
        }

        @Override public Type<Cracks> type() { return TYPE; }
    }

    /** These ores just crumbled: positions, block state ids, distance from the broken ore (for the ripple). */
    record Crumble(long[] pos, int[] stateIds, byte[] depth) implements Message {
        public static final int MAX = 4096;
        public static final Type<Crumble> TYPE = new Type<>(OreCrumbling.id("crumble"));
        public static final StreamCodec<FriendlyByteBuf, Crumble> CODEC = StreamCodec.ofMember(Crumble::write, Crumble::read);

        public Crumble {
            int n = Math.min(Math.min(pos.length, stateIds.length), Math.min(depth.length, MAX));
            if (n != pos.length || n != stateIds.length || n != depth.length) {
                pos = Arrays.copyOf(pos, n);
                stateIds = Arrays.copyOf(stateIds, n);
                depth = Arrays.copyOf(depth, n);
            }
        }

        public static Crumble read(FriendlyByteBuf buf) {
            return new Crumble(buf.readLongArray(null, MAX), buf.readVarIntArray(MAX), buf.readByteArray(MAX));
        }

        public void write(FriendlyByteBuf buf) {
            buf.writeLongArray(pos);
            buf.writeVarIntArray(stateIds);
            buf.writeByteArray(depth);
        }

        @Override public Type<Crumble> type() { return TYPE; }
    }

    /** The server's config, so the client predicts and displays with the same rules. */
    record Config(String toml) implements Message {
        /** Room for thousands of list entries (vanilla's default string cap is 32767 characters). */
        public static final int MAX_LENGTH = 262144;

        public static final Type<Config> TYPE = new Type<>(OreCrumbling.id("config"));
        public static final StreamCodec<FriendlyByteBuf, Config> CODEC = StreamCodec.ofMember(Config::write, Config::read);

        public static Config read(FriendlyByteBuf buf) {
            return new Config(buf.readUtf(MAX_LENGTH));
        }

        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(toml, MAX_LENGTH);
        }

        @Override public Type<Config> type() { return TYPE; }
    }
}
