package com.rae.crowns.content.thermodynamics;

import com.rae.crowns.CROWNS;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

public interface IHaveTemperature {

    @Deprecated
    default void conductTemperature(BlockPos pos, Level level) {
        conductTemperature(pos, level, 1);
    }

    @Deprecated
    default void conductTemperature(BlockPos pos, Level level, float dt) {
        for (Direction direction : Direction.stream().toList()) {
            BlockState  state = level.getBlockState(pos.relative(direction));
            BlockEntity be    = level.getBlockEntity(pos.relative(direction));

            if (be instanceof IHaveTemperature iHaveTemperature) {
                float transmittedPower;
                if (iHaveTemperature.getThermalConductivity() == 0 && this.getThermalConductivity() == 0) {
                    transmittedPower = 0.0f;
                } else {
                    transmittedPower = (iHaveTemperature.getTemperature() - this.getTemperature()) *
                            (getThermalConductivity() * iHaveTemperature.getThermalConductivity()) /
                            (getThermalConductivity() + iHaveTemperature.getThermalConductivity()) * dt;
                }
                this.addTemperature(
                        transmittedPower
                                / this.getThermalCapacity());
                //iHaveTemperature.addTemperature(-transmittedPower / iHaveTemperature.getThermalCapacity());
            } else {
                FluidState fluidState = level.getFluidState(pos.relative(direction));
                float      T;
                if (fluidState.isEmpty()) {
                    T = CROWNS.BLOCK_TEMPERATURES.getValue(state.getBlock(), 300f);
                } else {
                    T = CROWNS.FLUID_TEMPERATURES.getValue(fluidState.getType(), 300f);

                }
                addTemperature((T - getTemperature()) * this.getThermalConductivity() / this.getThermalCapacity());
            }
        }
    }

    default float getPower() {
        return 0;
    }

    /**
     * @return The thermal conductivity of this block entity.
     * Determines how efficiently it transfers heat
     * to or from neighboring blocks or entities.
     */
    float getThermalConductivity();
;
    /**
     * @return The current temperature of this block entity,
     * expressed in Kelvin or in the mod’s internal unit.
     */
    float getTemperature();

    default void setTemperature(float T){
        addTemperature( T - getTemperature());
    }

    /**
     * Applies a change in temperature to this block entity.
     *
     * @param dT The temperature delta to apply.
     *           Negative values decrease temperature (cooling),
     *           positive values increase it (heating).
     */
    void addTemperature(float dT);

    /**
     * @return The thermal capacity of this block entity.
     * Higher values indicate that more energy is required
     * to change its temperature.
     */
    float getThermalCapacity();
}