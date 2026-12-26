package com.whiteglass;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class ServerEvents {
    private static final ResourceLocation HEALTH_ID = ResourceLocation.fromNamespaceAndPath(GlassMod.ID, "white_health");

    public static void register(IEventBus bus) {
        bus.addListener(ServerEvents::tick);
        bus.addListener(EventPriority.LOWEST, ServerEvents::death);
        bus.addListener(ServerEvents::damage);
        bus.addListener(ServerEvents::effect);
        bus.addListener(ServerEvents::toss);
        bus.addListener(ServerEvents::pickup);
        bus.addListener((PlayerEvent.PlayerRespawnEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) state(p).pending = false;
        });
        bus.addListener((ServerTickEvent.Post e) -> Combat.serverTick());
        bus.addListener((ServerStoppingEvent e) -> Combat.clear());
    }

    public static WhiteState state(net.minecraft.world.entity.player.Player p) {
        return p.getData(GlassMod.STATE.get());
    }

    static void input(ServerPlayer p, int flags) {
        WhiteState s = state(p);
        if (s.white && p.isAlive()) s.flags = flags;
    }

    static void action(ServerPlayer p, int id, int arg) {
        WhiteState s = state(p);
        if (id == Network.CHOOSE_NO && s.pending && !p.isAlive()) revive(p);
        else if (id == Network.DIMENSION && s.white && p.isAlive()) travel(p, arg);
    }

    private static void revive(ServerPlayer old) {
        state(old).pending = false;
        ServerPlayer p = old.server.getPlayerList().respawn(old, false, Entity.RemovalReason.KILLED);
        p.connection.player = p;

        WhiteState s = state(p);
        ServerLevel level = p.server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.deathDim)));
        if (level == null) level = p.server.overworld();
        double y = s.deathY;
        if (y < level.getMinBuildHeight() + 1) {
            level.getChunk(BlockPos.containing(s.deathX, 0, s.deathZ));
            y = Math.max(level.getSeaLevel(), level.getHeight(Heightmap.Types.MOTION_BLOCKING,
                    (int) Math.floor(s.deathX), (int) Math.floor(s.deathZ)));
        }
        p.teleportTo(level, s.deathX, y, s.deathZ, s.deathYaw, s.deathPitch);

        s.white = true;
        s.ticksLeft = WhiteState.DURATION;
        s.guard = WhiteState.MAX_GUARD;
        s.flags = 0;
        // keepInventory: put the old items away and give them back afterwards
        s.stash = p.getInventory().save(new ListTag());
        p.getInventory().clearContent();

        AttributeInstance hp = p.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null && !hp.hasModifier(HEALTH_ID)) {
            hp.addPermanentModifier(new AttributeModifier(HEALTH_ID, 10000 - hp.getValue(), AttributeModifier.Operation.ADD_VALUE));
        }
        p.removeAllEffects();
        p.setHealth(p.getMaxHealth());
        p.getInventory().setItem(0, new ItemStack(GlassMod.GLASS_BLADE.get()));
        p.getInventory().selected = 0;
        p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(0));
        sync(p, s);
    }

    private static void removeBlades(ServerPlayer p) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(GlassMod.GLASS_BLADE.get())) inv.setItem(i, ItemStack.EMPTY);
        }
        if (p.containerMenu.getCarried().is(GlassMod.GLASS_BLADE.get())) p.containerMenu.setCarried(ItemStack.EMPTY);
    }

    private static void endWhite(ServerPlayer p) {
        WhiteState s = state(p);
        s.white = false;
        s.flags = 0;
        s.dashing = false;
        s.impaling = false;
        s.impaled.clear();
        removeBlades(p);
        if (!s.stash.isEmpty()) {
            p.getInventory().load(s.stash);
            s.stash = new ListTag();
        }
        AttributeInstance hp = p.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.removeModifier(HEALTH_ID);
        p.removeEffect(MobEffects.NIGHT_VISION);
        if (!p.isCreative() && !p.isSpectator()) {
            p.getAbilities().mayfly = false;
            p.getAbilities().flying = false;
            p.onUpdateAbilities();
        }
        Network.fx(p, Network.FX_DISSOLVE, p.position(), Vec3.ZERO, 0);
        sync(p, s);
    }

    private static void sync(ServerPlayer p, WhiteState s) {
        int pose = 0;
        if ((s.flags & Network.GUARD) != 0 && s.guard > 0) pose |= Network.P_GUARD;
        if (s.rearUntil > p.level().getGameTime()) pose |= Network.P_REAR;
        if (s.guard < 1000) pose |= Network.P_LOW;
        if (s.dashing) pose |= Network.P_DASH;
        if (s.impaling) pose |= Network.P_IMPALE;
        if (s.attackTicks >= 5) pose |= Network.P_SLASH;
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,
                new Network.Sync(p.getId(), s.white, s.ticksLeft, s.guard, pose));
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !p.isAlive()) return;
        WhiteState s = state(p);
        if (!s.white) return;

        if (--s.ticksLeft <= 0) {
            PacketDistributor.sendToPlayer(p, new Network.WhiteDeath());
            endWhite(p);
            p.kill();
            return;
        }
        p.setAirSupply(p.getMaxAirSupply());
        p.clearFire();
        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(5);
        MobEffectInstance vision = p.getEffect(MobEffects.NIGHT_VISION);
        if (vision == null || !vision.isInfiniteDuration()) {
            p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, -1, 0, true, false, false));
        }
        if (!p.getAbilities().mayfly) {
            p.getAbilities().mayfly = true;
            p.onUpdateAbilities();
        }
        if (++s.regenTicks >= 200) {
            s.regenTicks = 0;
            s.guard = Math.min(WhiteState.MAX_GUARD, s.guard + 100);
        }
        enforceSingleBlade(p);
        Combat.playerTick(p, s);
        if (p.tickCount % 2 == 0) sync(p, s);
    }

    private static void enforceSingleBlade(ServerPlayer p) {
        if (p.containerMenu != p.inventoryMenu) p.closeContainer();
        Inventory inv = p.getInventory();
        boolean found = p.containerMenu.getCarried().is(GlassMod.GLASS_BLADE.get());
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) continue;
            if (stack.is(GlassMod.GLASS_BLADE.get()) && !found) {
                found = true;
            } else {
                ItemStack extra = inv.removeItemNoUpdate(i);
                if (!extra.is(GlassMod.GLASS_BLADE.get())) p.drop(extra, false, false);
            }
        }
        if (!found) inv.add(new ItemStack(GlassMod.GLASS_BLADE.get()));
    }

    private static void death(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p)) return;
        WhiteState s = state(p);
        if (s.white) {
            PacketDistributor.sendToPlayer(p, new Network.WhiteDeath());
            endWhite(p);
            s.pending = false;
        } else if (p.gameMode.isSurvival()) {
            s.pending = true;
            s.deathDim = p.level().dimension().location().toString();
            s.deathX = p.getX();
            s.deathY = p.getY();
            s.deathZ = p.getZ();
            s.deathYaw = p.getYRot();
            s.deathPitch = p.getXRot();
        }
    }

    private static void damage(LivingIncomingDamageEvent event) {
        // impaled mobs cannot attack
        if (event.getSource().getEntity() instanceof net.minecraft.world.entity.Mob attacker && Combat.isImpaled(attacker.getUUID())) {
            event.setCanceled(true);
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        WhiteState s = state(p);
        if (!s.white || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (event.getSource().is(DamageTypeTags.IS_FIRE)) {
            event.setCanceled(true);
            return;
        }
        float amount = event.getAmount() * 0.10F;
        if ((s.flags & Network.GUARD) != 0 && s.guard > 0) {
            float absorbed = Math.min(amount, s.guard);
            s.guard = Math.max(0, s.guard - (int) Math.ceil(absorbed));
            amount -= absorbed;
            Vec3 from = event.getSource().getSourcePosition();
            boolean rear = from != null && from.subtract(p.position()).multiply(1, 0, 1).normalize()
                    .dot(Vec3.directionFromRotation(0, p.getYRot())) < 0;
            if (rear) s.rearUntil = p.level().getGameTime() + 10;
            if (p.level().getGameTime() - s.lastHitFx >= 4) {
                s.lastHitFx = p.level().getGameTime();
                p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
                p.level().playSound(null, p.blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.0F, 1.2F);
                Network.fx(p, Network.FX_SHARDS, p.position().add(0, 1.2, 0), p.getLookAngle(), 2 + p.getRandom().nextInt(3));
            }
            sync(p, s);
        }
        if (amount <= 0) event.setCanceled(true);
        else event.setAmount(amount);
    }

    private static void effect(MobEffectEvent.Applicable event) {
        if (event.getEntity() instanceof ServerPlayer p && state(p).white
                && !event.getEffectInstance().is(MobEffects.NIGHT_VISION)) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    private static void toss(ItemTossEvent event) {
        ItemEntity item = event.getEntity();
        if (item.getItem().is(GlassMod.GLASS_BLADE.get()) && event.getPlayer() instanceof ServerPlayer p) {
            // cancel the drop; enforceSingleBlade returns the blade on the next tick
            event.setCanceled(true);
            if (state(p).white) p.inventoryMenu.sendAllDataToRemote();
        }
    }

    private static void pickup(ItemEntityPickupEvent.Pre event) {
        if (event.getPlayer() instanceof ServerPlayer p && state(p).white) {
            event.setCanPickup(TriState.FALSE);
        }
    }

    private static void travel(ServerPlayer p, int choice) {
        ResourceKey<Level> key = choice == 1 ? Level.NETHER : choice == 2 ? Level.END : Level.OVERWORLD;
        ServerLevel target = p.server.getLevel(key);
        if (target == null || target == p.serverLevel()) return;
        double scale = p.level().dimensionType().coordinateScale() / target.dimensionType().coordinateScale();
        int x = key == Level.END ? 100 : (int) Math.floor(p.getX() * scale);
        int z = key == Level.END ? 0 : (int) Math.floor(p.getZ() * scale);
        x = Math.max(-29_000_000, Math.min(29_000_000, x));
        z = Math.max(-29_000_000, Math.min(29_000_000, z));
        target.getChunk(x >> 4, z >> 4);

        int y = -1;
        if (key == Level.OVERWORLD) {
            y = target.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        } else if (key == Level.NETHER) {
            for (int i = 34; i < 115 && y < 0; i++) {
                BlockPos pos = new BlockPos(x, i, z);
                if (target.getBlockState(pos).isAir() && target.getBlockState(pos.above()).isAir()
                        && target.getBlockState(pos.below()).isSolid()) y = i;
            }
        }
        if (y <= target.getMinBuildHeight()) {
            y = key == Level.END ? 50 : 70;
            for (BlockPos pos : BlockPos.betweenClosed(x - 2, y - 1, z - 2, x + 2, y + 2, z + 2)) {
                target.setBlockAndUpdate(pos, pos.getY() == y - 1
                        ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.AIR.defaultBlockState());
            }
        }
        p.teleportTo(target, x + 0.5, y, z + 0.5, p.getYRot(), p.getXRot());
        p.onUpdateAbilities();
    }
}
