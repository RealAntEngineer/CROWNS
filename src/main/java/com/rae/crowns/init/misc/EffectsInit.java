package com.rae.crowns.init.misc;

import com.rae.crowns.content.hazards.radiation.mobeffects.EffectBoneMarrowSuppression;
import com.rae.crowns.content.hazards.radiation.mobeffects.EffectDamagedSkin;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class EffectsInit {
    public static final DeferredRegister<MobEffect> effects = DeferredRegister.create(Registries.MOB_EFFECT, "crowns");

    public static final DeferredHolder<MobEffect, EffectBoneMarrowSuppression> BONE_MARROW_SUPPRESSION =
            effects.register("bone_marrow_suppression", EffectBoneMarrowSuppression::new);
    public static final DeferredHolder<MobEffect, EffectDamagedSkin> RADIODERMATITIS         =
            effects.register("radiodermatitis", EffectDamagedSkin::new);

    public static void register(IEventBus modEventBus) {
        effects.register(modEventBus);
    }
}
