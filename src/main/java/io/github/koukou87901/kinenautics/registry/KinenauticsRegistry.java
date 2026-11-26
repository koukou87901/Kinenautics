package io.github.koukou87901.kinenautics.registry;

import dev.simulated_team.simulated.index.SimItems;
import io.github.koukou87901.kinenautics.Kinenautics;
import io.github.koukou87901.kinenautics.rope.RopeNodeBlock;
import io.github.koukou87901.kinenautics.rope.RopeNodeKind;
import io.github.koukou87901.kinenautics.rope.RoutePoint;
import java.util.List;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class KinenauticsRegistry {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Kinenautics.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Kinenautics.MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Kinenautics.MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Kinenautics.MOD_ID);

    private static BlockBehaviour.Properties nodeProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5F, 6.0F).sound(SoundType.METAL)
                .noOcclusion().requiresCorrectToolForDrops();
    }

    /** Fixed end: a short post on a base plate; the rope is tied at the top of the post. */
    public static final DeferredBlock<RopeNodeBlock> ROPE_ANCHOR = BLOCKS.register("rope_anchor", () -> new RopeNodeBlock(
            nodeProperties(), RopeNodeKind.ANCHOR,
            Block.box(5, 0, 5, 11, 10, 11), new Vec3(0.5, 0.5, 0.5)));

    /** Waypoint: the rope runs through the eye in the middle and slides. */
    public static final DeferredBlock<RopeNodeBlock> ROPE_GUIDE = BLOCKS.register("rope_guide", () -> new RopeNodeBlock(
            nodeProperties(), RopeNodeKind.GUIDE,
            Block.box(4, 4, 4, 12, 12, 12), new Vec3(0.5, 0.5, 0.5)));

    public static final DeferredItem<BlockItem> ROPE_ANCHOR_ITEM = ITEMS.registerSimpleBlockItem(ROPE_ANCHOR);
    public static final DeferredItem<BlockItem> ROPE_GUIDE_ITEM = ITEMS.registerSimpleBlockItem(ROPE_GUIDE);

    /** Waypoints picked so far while placing a rope with Simulated's rope item. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<List<RoutePoint>>> ROPE_ROUTE =
            COMPONENTS.registerComponentType("rope_route", builder -> builder
                    .persistent(RoutePoint.CODEC.listOf())
                    .networkSynchronized(RoutePoint.STREAM_CODEC.apply(ByteBufCodecs.list())));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.kinenautics"))
            .icon(() -> new ItemStack(ROPE_GUIDE_ITEM.get()))
            .displayItems((params, output) -> {
                output.accept(ROPE_ANCHOR_ITEM.get());
                output.accept(ROPE_GUIDE_ITEM.get());
                output.accept(SimItems.ROPE_COUPLING.get());
            })
            .build());

    private KinenauticsRegistry() {
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
        TABS.register(modBus);
    }
}
