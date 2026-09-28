package com.rae.crowns;

import com.rae.crowns.content.nuclear.fuel_assembly.AssemblyBlock;
import com.rae.crowns.content.ponder.CROWNSPonderPlugin;
import com.rae.crowns.init.client.PartialModelInit;
import com.rae.crowns.init.client.ParticleTypeInit;
import com.rae.crowns.init.misc.BlockInit;
import net.createmod.ponder.foundation.PonderIndex;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

@Mod(value = CROWNS.MODID, dist = Dist.CLIENT)
public class CROWNSClient {
    public CROWNSClient(IEventBus eventBus) {
        PonderIndex.addPlugin(new CROWNSPonderPlugin());
        PartialModelInit.init();
        eventBus.addListener(ParticleTypeInit::registerFactories);
        eventBus.addListener(CROWNSClient::registerBlockColorHandlers);
    }


    //TODO https://godotshaders.com/shader/extensible-color-palette-mk-2/


    public static void registerBlockColorHandlers(RegisterColorHandlersEvent.Block event) {
        // Parameters are the block's state, the level the block is in,
        // the block's position, and the tint index.
        // The level and position may be null.
        event.register((state, level, pos, tintIndex) -> {
            int tint = 0xFFFFFFFF;

            if (state.hasProperty(AssemblyBlock.TEMPERATURE)) {
                int temperature = switch (state.getValue(AssemblyBlock.TEMPERATURE)) {
                    case COLD -> 0xFF72E019;
                    case WARM -> 0xFFE09919;
                    case HOT  -> 0xFFE05519;
                };

                tint = blendColors(tint, temperature);
            }

            if (state.hasProperty(AssemblyBlock.ACTIVITY)) {
                int activity = switch (state.getValue(AssemblyBlock.ACTIVITY)) {
                    case NONE -> 0x00;
                    case LOW  -> 0x55047EBF;
                    case HIGH -> 0xFF047EBF;
                };

                tint = blendColors(tint, activity);
            }

            return tint;
        }, BlockInit.FUEL_ASSEMBLY.get());
    }

    private static int blendColors(int color1, int color2) {
        int a1 = (color1 >> 24) & 0xFF;
        int r1 = (color1 >> 16) & 0xFF;
        int g1 = (color1 >> 8)  & 0xFF;
        int b1 =  color1        & 0xFF;

        int a2 = (color2 >> 24) & 0xFF;
        int r2 = (color2 >> 16) & 0xFF;
        int g2 = (color2 >> 8)  & 0xFF;
        int b2 =  color2        & 0xFF;

        // color2's alpha determines how much of it is applied
        float alpha = a2 / 255.0f;

        int r = (int) (r1 * (1 - alpha) + r2 * alpha);
        int g = (int) (g1 * (1 - alpha) + g2 * alpha);
        int b = (int) (b1 * (1 - alpha) + b2 * alpha);

        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
