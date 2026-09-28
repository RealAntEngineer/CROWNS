package com.rae.crowns.content.hazards.radiation.contamination;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;

public class ContaminationUtil {

    public static void addContamination(LivingEntity entity, double gray) {
        setContamination(entity, getContamination(entity) + gray);
    }

    public static void setContamination(LivingEntity entity, double gray) {
        CompoundTag data = entity.getPersistentData();

        data.putDouble("crowns:contamination", gray);
    }

    public static double getContamination(LivingEntity entity) {
        CompoundTag data = entity.getPersistentData();

        return data.getDouble("crowns:contamination");//is already fail-safe

    }
}
