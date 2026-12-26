package com.whiteglass;

import com.whiteglass.mixin.RangedAttributeAccessor;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

@Mod(GlassMod.ID)
public class GlassMod {
    public static final String ID = "whiteglass";

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    public static final DeferredItem<Item> GLASS_BLADE = ITEMS.register("glass_blade",
            () -> new GlassBladeItem(new Item.Properties().stacksTo(1).fireResistant()));

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ID);
    public static final Supplier<AttachmentType<WhiteState>> STATE = ATTACHMENTS.register("state",
            () -> AttachmentType.serializable(() -> new WhiteState()).copyOnDeath().build());

    public GlassMod(IEventBus bus) {
        ITEMS.register(bus);
        ATTACHMENTS.register(bus);
        bus.addListener(Network::register);
        bus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(() ->
                ((RangedAttributeAccessor) Attributes.MAX_HEALTH.value()).whiteglass$setMax(1_000_000.0D)));
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.COMBAT) e.accept(GLASS_BLADE.get());
        });
        ServerEvents.register(NeoForge.EVENT_BUS);
    }
}
