package com.rae.crowns.content.hazards.radiation.mobeffects;

import com.rae.crowns.init.misc.EffectsInit;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;

@EventBusSubscriber
public class BoneMarrowSuppression { // Diabolical class name

    //TODO move an put in events package
    @SubscribeEvent
    public static void onLivingHeal(LivingHealEvent event) {
        LivingEntity entity = event.getEntity();
        MobEffectInstance effect = entity.getEffect(EffectsInit.BONE_MARROW_SUPPRESSION);

        if (effect == null) return;

        if (entity.getHealth() <= 6 && effect.getAmplifier() == 0) return; // <3 guard statements
        event.setCanceled(true);
    }
}
