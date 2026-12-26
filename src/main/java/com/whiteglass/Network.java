package com.whiteglass;

import com.whiteglass.client.ClientHooks;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class Network {
    // input flags
    public static final int ATTACK = 1, GUARD = 2, DASH = 4, IMPALE = 8;
    // actions
    public static final int CHOOSE_NO = 1, DIMENSION = 2;
    // visual effects
    public static final int FX_SLASH = 0, FX_BIG_SLASH = 1, FX_THRUST = 2, FX_SHARDS = 3, FX_BLAST = 4,
            FX_PULSE = 5, FX_BEAM = 6, FX_DISSOLVE = 7;
    // pose bits
    public static final int P_GUARD = 1, P_REAR = 2, P_LOW = 4, P_DASH = 8, P_IMPALE = 16, P_SLASH = 32;

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(GlassMod.ID, name));
    }

    public record Input(int flags) implements CustomPacketPayload {
        public static final Type<Input> TYPE = Network.type("input");
        public static final StreamCodec<RegistryFriendlyByteBuf, Input> CODEC =
                StreamCodec.of((b, p) -> b.writeVarInt(p.flags), b -> new Input(b.readVarInt()));
        @Override public Type<Input> type() { return TYPE; }
    }

    public record Action(int id, int arg) implements CustomPacketPayload {
        public static final Type<Action> TYPE = Network.type("action");
        public static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC = StreamCodec.of(
                (b, p) -> { b.writeVarInt(p.id); b.writeVarInt(p.arg); },
                b -> new Action(b.readVarInt(), b.readVarInt()));
        @Override public Type<Action> type() { return TYPE; }
    }

    public record Sync(int entity, boolean white, int ticks, int guard, int pose) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = Network.type("sync");
        public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = StreamCodec.of(
                (b, p) -> { b.writeVarInt(p.entity); b.writeBoolean(p.white); b.writeVarInt(p.ticks);
                    b.writeVarInt(p.guard); b.writeVarInt(p.pose); },
                b -> new Sync(b.readVarInt(), b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readVarInt()));
        @Override public Type<Sync> type() { return TYPE; }
    }

    public record Fx(int kind, Vec3 pos, Vec3 dir, float value) implements CustomPacketPayload {
        public static final Type<Fx> TYPE = Network.type("fx");
        public static final StreamCodec<RegistryFriendlyByteBuf, Fx> CODEC = StreamCodec.of(
                (b, p) -> { b.writeVarInt(p.kind); b.writeVec3(p.pos); b.writeVec3(p.dir); b.writeFloat(p.value); },
                b -> new Fx(b.readVarInt(), b.readVec3(), b.readVec3(), b.readFloat()));
        @Override public Type<Fx> type() { return TYPE; }
    }

    public record WhiteDeath() implements CustomPacketPayload {
        public static final Type<WhiteDeath> TYPE = Network.type("white_death");
        public static final StreamCodec<RegistryFriendlyByteBuf, WhiteDeath> CODEC =
                StreamCodec.of((b, p) -> {}, b -> new WhiteDeath());
        @Override public Type<WhiteDeath> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToServer(Input.TYPE, Input.CODEC, (p, c) -> ServerEvents.input((ServerPlayer) c.player(), p.flags()));
        r.playToServer(Action.TYPE, Action.CODEC, (p, c) -> ServerEvents.action((ServerPlayer) c.player(), p.id(), p.arg()));
        r.playToClient(Sync.TYPE, Sync.CODEC, (p, c) -> ClientHooks.sync(p));
        r.playToClient(Fx.TYPE, Fx.CODEC, (p, c) -> ClientHooks.fx(p));
        r.playToClient(WhiteDeath.TYPE, WhiteDeath.CODEC, (p, c) -> ClientHooks.whiteDeath());
    }

    public static void fx(Entity source, int kind, Vec3 pos, Vec3 dir, float value) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(source, new Fx(kind, pos, dir, value));
    }
}
