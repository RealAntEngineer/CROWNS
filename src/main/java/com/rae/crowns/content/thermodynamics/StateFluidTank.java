package com.rae.crowns.content.thermodynamics;


import com.rae.crowns.init.data.DataComponentsInit;
import com.rae.formicapi.content.thermal_utilities.FullTableBased;
import com.rae.formicapi.content.thermal_utilities.SpecificRealGasState;
import com.simibubi.create.foundation.fluid.SmartFluidTank;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

import static com.rae.formicapi.content.thermal_utilities.SpecificRealGasState.DEFAULT_STATE;


public class StateFluidTank extends SmartFluidTank {
    public StateFluidTank(int capacity, Consumer<FluidStack> updateCallback) {
        super(capacity, updateCallback);

        getState().temperature();//initialize it ? it seems like the codec doesn't like null values.
        getState().specificEntropy();
        getState().vaporQuality();
    }

    public void heat(float amount) {
        if (fluid.getAmount() > 0) {

            SpecificRealGasState oldState = fluid.get(DataComponentsInit.REAL_GAS_STATE);
            if (oldState == null) {
                oldState = DEFAULT_STATE;
            }
            SpecificRealGasState state = FullTableBased.isobaricTransfer(oldState, amount / getFluidAmount());
            fluid.set(DataComponentsInit.REAL_GAS_STATE, state);
        }
    }

    public SpecificRealGasState getState() {
        SpecificRealGasState oldState = fluid.get(DataComponentsInit.REAL_GAS_STATE);
        if (oldState == null) {
            oldState = DEFAULT_STATE;
            fluid.set(DataComponentsInit.REAL_GAS_STATE, DEFAULT_STATE);
        }
        return oldState;
    }

    @Override
    public @NotNull FluidStack drain(@NotNull FluidStack resource, @NotNull FluidAction action) {
        return super.drain(resource, action);
    }

    @Override
    public @NotNull FluidStack drain(int maxDrain, @NotNull FluidAction action) {
        FluidStack stack = super.drain(maxDrain, action);
        return stack;
    }


}
