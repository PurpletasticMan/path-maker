package com.purpletasticman.pathmaker;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public final class Net {
    public static final int BUILD = 0, UNDO = 1, CLEAR = 2;

    /** Server to client: open the menu. */
    public record OpenMenu(int points) implements CustomPacketPayload {
        public static final Type<OpenMenu> TYPE = new Type<>(Identifier.fromNamespaceAndPath(PathMaker.ID, "open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenMenu> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeVarInt(p.points),
                buf -> new OpenMenu(buf.readVarInt()));

        @Override
        public Type<OpenMenu> type() { return TYPE; }
    }

    /** Client to server: a button press plus the chosen settings. */
    public record Action(int action, int style, int width, boolean edges, boolean lamps, int spacing, boolean clear) implements CustomPacketPayload {
        public static final Type<Action> TYPE = new Type<>(Identifier.fromNamespaceAndPath(PathMaker.ID, "action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.action);
                    buf.writeVarInt(p.style);
                    buf.writeVarInt(p.width);
                    buf.writeBoolean(p.edges);
                    buf.writeBoolean(p.lamps);
                    buf.writeVarInt(p.spacing);
                    buf.writeBoolean(p.clear);
                },
                buf -> new Action(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                        buf.readBoolean(), buf.readBoolean(), buf.readVarInt(), buf.readBoolean()));

        @Override
        public Type<Action> type() { return TYPE; }
    }
}
