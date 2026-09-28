package com.rae.crowns.content.hazards;

import com.rae.formicapi.FormicApiLang;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;

@EventBusSubscriber
public class HazardSystem {

    public static final HashMap<Item, HazardData> itemMap = new HashMap<>();

    public static void register(Object o, HazardData data) {
        if (o instanceof Item)
            itemMap.put((Item) o, data);
        if (o instanceof Block)
            itemMap.put(((Block) o).asItem(), data);//TODO ItemLike or Item no ? why do this !!!!
    }

    public static Optional<HazardEntry> getOptionalEntryFromBlock(Block block) {
        return getOptionalEntryFromItem(block.asItem());
    }

    public static Optional<HazardEntry> getOptionalEntryFromItem(Item item) {
        return Optional.ofNullable(itemMap.get(item)).map(data -> data.entry);
    }

    @OnlyIn(Dist.CLIENT)
    public static void addFullTooltip(ItemStack stack, List<Component> list) {

        List<HazardEntry> entries = getEntriesFromStack(stack);

        for (HazardEntry entry : entries) {
            list.add(Component.literal("§a[Radioactive]"));
            list.add(Component.literal(" §e" + FormicApiLang.numberWithSymbol(entry.container.specific_activity).component().getString() + "Bq")
                    .withStyle(ChatFormatting.GRAY));

            if (entry.container.sf != 0) {
                list.add(Component.literal("  §4-:: Spontaneous fission: " + entry.container.sf * 100 + "%").withStyle(ChatFormatting.GRAY));
            }

            if (entry.container.beta_plus != 0) {
                list.add(Component.literal("  §b-:: Beta⁺ decay channel: " + entry.container.beta_plus * 100 + "%").withStyle(ChatFormatting.GRAY));
            }

            if (entry.container.beta_minus != 0) {
                list.add(Component.literal("  §b-:: Beta⁻ decay channel: " + entry.container.beta_minus * 100 + "%").withStyle(ChatFormatting.GRAY));
            }

            if (entry.container.alpha != 0) {
                list.add(Component.literal("  §c-:: Alpha decay channel: " + entry.container.alpha * 100 + "%").withStyle(ChatFormatting.GRAY));
            }

            if (entry.container.branching_ratio != 0) {
                list.add(Component.literal(""));
                list.add(Component.literal(" §dPrompt gammas: " + FormicApiLang.numberWithSymbol(entry.container.getRoentgen(0.1D)).component().getString() + "R/s").withStyle(ChatFormatting.GRAY));
            }

            if (stack.getCount() > 1) {
                list.add(Component.literal(""));
                list.add(Component.literal(" §eStack: " + FormicApiLang.numberWithSymbol(entry.container.specific_activity * stack.getCount()).component().getString() + "Bq").withStyle(ChatFormatting.GRAY));
                list.add(Component.literal(" §dStack prompt gammas: " + FormicApiLang.numberWithSymbol(entry.container.multiply(stack.getCount()).getRoentgen(0.01D)).component().getString() + "R/s").withStyle(ChatFormatting.GRAY));
            }
        }
    }

    public static List<HazardEntry> getEntriesFromStack(ItemStack stack) {
        List<HazardData> chronological = new ArrayList<>();

        if (itemMap.containsKey(stack.getItem()))
            chronological.add(itemMap.get(stack.getItem()));

        List<HazardEntry> entries = new ArrayList<>();
        int mutex = 0;

        for (HazardData data : chronological) {
            if (data.doesOverride)
                entries.clear();

            if ((data.getMutex() & mutex) == 0) {
                entries.add(data.entry);
                mutex |= data.getMutex();
            }
        }

        return entries;
    }

    @SubscribeEvent
    public static void onPlayerTick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof Player player)
            updatePlayerInventory(player);
    }


    public static void updatePlayerInventory(Player player) {

        for (int i = 0; i < player.getInventory().items.size(); i++) {

            ItemStack stack = player.getInventory().getItem(i);
            // Implementation of radiation will go here
            applyHazards(stack, player);

            if (stack.isEmpty()) {
                player.getInventory().items.set(i, ItemStack.EMPTY);
            }
        }

        // Radiation won't apply to offhand yet but i'll soon fix that
    }

    public static void applyHazards(ItemStack stack, LivingEntity entity) {
        List<HazardEntry> entries = getEntriesFromStack(stack);

        for (HazardEntry entry : entries) {
            entry.applyHazard(stack, entity);
        }
    }
}

// Github desktop is retarded
