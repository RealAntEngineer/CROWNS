package com.rae.crowns.content.event;

import com.rae.crowns.content.fields.util.PhysicThread;
import com.rae.crowns.content.hazards.HazardEntry;
import com.rae.crowns.content.hazards.HazardSystem;
import com.rae.crowns.content.nuclear.IAmFissileMaterial;
import com.rae.crowns.content.sound.CrownsSoundScapes;
import com.rae.crowns.content.thermodynamics.turbine.SteamFlowManager;
import com.rae.crowns.init.misc.BlockInit;
import com.rae.crowns.init.misc.TagsInit;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import org.lwjgl.system.NonnullDefault;

import java.util.List;

@NonnullDefault
@EventBusSubscriber(Dist.CLIENT)
public class ClientEvents {

    @SubscribeEvent
    public static void onClientLevelTick(ClientTickEvent.Post event) {

        Level world = Minecraft.getInstance().level;

        if (world == null) return;

        CrownsSoundScapes.tick();
        SteamFlowManager.tick(world);

        PhysicThread thread = PhysicThread.getInstance();

        if (thread == null) return;

        boolean isPaused = Minecraft.getInstance().isPaused();
        if (isPaused != thread.isPaused()) {
            if (isPaused) thread.pause();
            else thread.unpause();
        }
    }

    @SubscribeEvent
    public static void addToItemTooltip(ItemTooltipEvent event) {
        if (event.getEntity() == null)
            return;

        ItemStack       itemStack  = event.getItemStack();
        List<Component> components = event.getToolTip();
        CustomData      data       = itemStack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            CompoundTag tag         = data.copyTag();
            CompoundTag composition = tag.getCompound("composition");
            components.add(Component.literal("composition").setStyle(Style.EMPTY.withColor(ChatFormatting.GOLD)));
            for (ResourceLocation resourceLocation : IAmFissileMaterial.fissileCrossSection.keySet()) {
                if (composition.contains(resourceLocation.toString())) {
                    float concentration = composition.getFloat(resourceLocation.toString());
                    components.add(
                            Component.translatable(resourceLocation.toLanguageKey("nucleus")).withStyle(ChatFormatting.YELLOW)
                                    .append(Component.literal(String.format(" : %.2f %%", concentration * 100)).withStyle(ChatFormatting.GRAY)));
                }
            }
        }

        HazardSystem.addFullTooltip(itemStack, components);

        if (TagsInit.CustomBlockTags.SHIELDING.matches(itemStack)) {
            components.add(Component.literal("[Radiation Shielding]").withStyle(ChatFormatting.DARK_GREEN));
        }

    }
}