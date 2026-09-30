package com.rae.crowns.content.nuclear.fuel_assembly;

import com.rae.crowns.CROWNS;
import com.rae.crowns.CROWNSLang;
import com.rae.crowns.Constants;
import com.rae.crowns.config.CROWNSConfigs;
import com.rae.crowns.content.fields.util.PhysicsSaveManager;
import com.rae.crowns.content.fields.util.PhysicsWorldData;
import com.rae.crowns.content.hazards.radiation.pointsource.PointSourceUtil;
import com.rae.crowns.content.nuclear.IAmRadioactiveSource;
import com.rae.crowns.content.nuclear.IHaveNeutronImpact;
import com.rae.crowns.content.nuclear.Nucleus;
import com.rae.crowns.content.nuclear.RayTracingRadiation;
import com.rae.crowns.content.thermodynamics.IHaveTemperature;
import com.rae.crowns.init.misc.FluidInit;
import com.rae.crowns.init.misc.NucleusInit;
import com.rae.crowns.init.misc.TagsInit;
import com.rae.formicapi.FormicApiLang;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.createmod.catnip.data.Couple;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

import static com.rae.crowns.content.nuclear.NuclearExplosion.nuclearExplosion;

public class AssemblyBlockEntity extends SmartBlockEntity implements IHaveTemperature, IAmRadioactiveSource,
        IHaveNeutronImpact, IHaveGoggleInformation {

    //TODO put in place a Diffusion algorithm instead of ray tracing -> copy past of conduction with slow and fast
    // absorption rates as proxy for


    //private static final Random r   = new Random();
    //private static final Logger log = LoggerFactory.getLogger(AssemblyBlockEntity.class);

    // TODO: Refactor the entire class
    private static final   int                               SYNC_RATE                  = 8;
    //static                 int                               rayCount                   = 0;
    //private static         float                             negativeThermalCoef        = 0.0075f;
    private final          List<Integer>                     whitelist                  = List.of( // List of nuclei that are shown on goggle tooltip
            NucleusInit.U235.getId(),
            NucleusInit.U238.getId(),
            NucleusInit.Xe135.getId(),
            NucleusInit.Sr90.getId(),
            NucleusInit.Cs137.getId(),

            NucleusInit.Am241Be.getId(),
            NucleusInit.Be9.getId(),

            NucleusInit.Np237.getId(),

            NucleusInit.Cf252.getId(),

            NucleusInit.Pu239.getId(),
            NucleusInit.U239.getId(),
            NucleusInit.Np239.getId()
    );

    //TODO make the ray tracing external. it need to be that way to guaranty stability
    private final          int                               LAZY_TICK_RATE             = 5;
    public                 float                             temperature                = 300;
    public                 float                             C                          = 300000 * 200; //specific thermal capacity J.K-1 it's a 3 ton metal assembly
    public                 HashMap<Nucleus, Float>           inventory                  = new HashMap<>(); // Number of mol for each isotope
    //don't save the receiving fluxes, save the last ones. It's reset each iteration before it can be writen anyway.
    public                 float                             receivingFastFlux          = 0f;//it's a neutron flux in mol.. Before it was in millions of Bq be aware !!!
    public                 float                             receivingSlowFlux          = 0f;
    public                 float                             outgoingFlux               = 0; // Always fast!

    protected              int                               syncCooldown;
    protected              boolean                           queuedSync;
    float  power    = 0;
    double fastAbsorptionChance;
    double slowAbsorptionChance;
    private float                                  lastFastFlux = 0f;
    private float                                  lastSlowFlux = 0f;

    public AssemblyBlockEntity(BlockEntityType<?> blockEntityType, BlockPos blockPos, BlockState state) {
        super(blockEntityType, blockPos, state);
        //nbrOfFission = backgroundActivity;
        setLazyTickRate(LAZY_TICK_RATE);
    }


    public static void reloadConfig() {
        //negativeThermalCoef = CROWNSConfigs.SERVER.nuclear.negativeThermalCoef.getF();
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    @Override
    public void initialize() {
        super.initialize();
        //if (level != null && level.isClientSide) {
        //    this.lazyTickCounter = Math.toIntExact(LAZY_TICK_RATE - level.getGameTime() % LAZY_TICK_RATE);
        //}
        if (this.level instanceof ServerLevel serverLevel)
            RayTracingRadiation.addSource(serverLevel, this.getBlockPos(), this);
    }

    @Override
    public void tick() {
        super.tick();
        assert level != null;
        BlockPos origin = getBlockPos();

        if (!level.isClientSide()) {
            PhysicsWorldData data = PhysicsSaveManager.get((ServerLevel) level);

            if (data != null && !data
                    .ticked(SectionPos.of(getBlockPos()).asLong(), (int) level.getGameTime())) return;
            //we skip computation.
            if (syncCooldown > 0) {
                syncCooldown--;
                if (syncCooldown == 0 && queuedSync)
                    sendData();
            }


            if (temperature > 900) {
                level.setBlock(origin, getBlockState().setValue(AssemblyBlock.TEMPERATURE, AssemblyBlock.Temperature.HOT), 3);
            } else if (temperature > 400) {
                level.setBlock(origin, getBlockState().setValue(AssemblyBlock.TEMPERATURE, AssemblyBlock.Temperature.WARM), 3);
            } else {
                level.setBlock(origin, getBlockState().setValue(AssemblyBlock.TEMPERATURE, AssemblyBlock.Temperature.COLD), 3);
            }

            if (outgoingFlux > 2) {
                level.setBlock(origin, getBlockState().setValue(AssemblyBlock.ACTIVITY, AssemblyBlock.Activity.HIGH), 3);
            } else if (outgoingFlux > 1e-2) {
                level.setBlock(origin, getBlockState().setValue(AssemblyBlock.ACTIVITY, AssemblyBlock.Activity.LOW), 3);
            } else {
                level.setBlock(origin, getBlockState().setValue(AssemblyBlock.ACTIVITY, AssemblyBlock.Activity.NONE), 3);
            }

            // Simulation goes here
            boolean explosive = false;

            outgoingFlux = 0f;

            HashMap<Nucleus, Float> presentElements = new HashMap<>();


            power = 0;
            float volume = 1f; //(1 * (1 + CROWNSConfigs.SERVER.nuclear.negativeThermalCoef.getF() * (temperature - 300))); // How much the thingamajig "expands"

            //doppler broadening
            double factor            = Math.min(Math.sqrt(temperature) / 500, 1);
            float  effectiveSlowFlux = (float) (1 - factor) * receivingSlowFlux;
            float  effectiveFastFlux = (float) (receivingFastFlux + factor * receivingSlowFlux);


            //given the high concentration of elements, it's possible for the first one to absorb everything ->
            // TODO make a repartition bwn the elements based on the c * sigma. (equivalent surface)

            for (Map.Entry<Nucleus, Float> e : inventory.entrySet()) {
                Nucleus nucleus = e.getKey();
                Float   mol     = e.getValue();

                Nucleus.NuclearTransformationResult fast_result    = nucleus.fission(effectiveFastFlux, mol, volume, 0.25f, true); // Fast spectrum
                Nucleus.NuclearTransformationResult thermal_result = nucleus.fission(effectiveSlowFlux, mol, volume, 0.25f, false); // Thermal spectrum
                Nucleus.NuclearTransformationResult decay_result   = nucleus.decay(1f, mol);

                outgoingFlux += (fast_result.neutron_yielded() + thermal_result.neutron_yielded() + decay_result.neutron_yielded()) * 1;
                //TODO what should be the unit of flux  ->  mol...

                double E = fast_result.energy_yielded() + thermal_result.energy_yielded() + decay_result.energy_yielded();

                //WARNING the energy yielded need to be multiplied by the coefficient in the constants
                power += (float) (E / 0.05f * Constants.realismCoefficient);//energy produced during 1 tick.
                //addTemperature((float) (E / C / 20) * Constants.realismCoefficient);
                //TODO only explode or melt if config activated


                // Since it can return null elements, we should check for null before adding
                HashMap<Nucleus, Float> nullableElements = new HashMap<>();
                nullableElements.putAll(fast_result.elements());
                nullableElements.putAll(thermal_result.elements());
                nullableElements.putAll(decay_result.elements());

                for (Map.Entry<Nucleus, Float> entry : nullableElements.entrySet()) {
                    Nucleus tempNucleus = entry.getKey();
                    Float   tempFloat   = entry.getValue();

                    if (tempNucleus != null && tempFloat != null) {
                        presentElements.merge(tempNucleus, tempFloat, Float::sum);
                    }
                }

                float totalConsumed = fast_result.consumed() + thermal_result.consumed() + decay_result.consumed();
                presentElements.merge(nucleus, -totalConsumed, Float::sum);
            }

            if (outgoingFlux < 0)
                System.out.println("WHattt ?");

            lastFastFlux = receivingFastFlux;
            lastSlowFlux = receivingSlowFlux;

            receivingFastFlux = 0;
            receivingSlowFlux = 0;

            presentElements.forEach((nucleus, mol) -> {
                inventory.merge(nucleus, mol, Float::sum);
            }); // To avoid a ConcurrentModificationException


            //float temperatureDifference = temperature - 300;
            //temperature -= temperatureDifference * CROWNSConfigs.SERVER.nuclear.heatLossCoef.getF();// HELLL NO
            //TODO freeze simulation if the temperature is not ticking
            //TODO right now the simulation can say if in the last ticking the chunk section got an update.
            // IF it's frozen due to server overload it will still say that it's ticking even if it's blocked
            // so need to give the last gametick the section got updated and freeze if it's

            if (Float.isNaN(temperature)) {
                temperature = 300;
            }

            if (CROWNSConfigs.SERVER.nuclear.explosion.get()) {
                if (temperature > 3422) meltdown(getBlockPos()); // Melting point of tungsten as placeholder
                if (power > 1e14) standardExplosion(getBlockPos(), 10);
            }

            temperature += power * 0.05f / C;

            sendData();
        }
    }

    @Override
    public void lazyTick() {
        super.lazyTick();
        computeAbsorptionChances();
    }

    @Override
    protected void write(@NotNull CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);

        tag.putFloat("lastFastFlux", lastFastFlux);
        tag.putFloat("lastSlowFlux", lastSlowFlux);
        tag.putFloat("outgoingFlux", outgoingFlux);
        tag.put("composition", saveComposition());
        tag.putFloat("temperature", temperature);
        tag.putFloat("power", power);

    }

    @Override
    public void writeSafe(CompoundTag tag, HolderLookup.Provider registries) {
        super.writeSafe(tag, registries);

        tag.putFloat("lastFastFlux", lastFastFlux);
        tag.putFloat("lastSlowFlux", lastSlowFlux);
        tag.putFloat("outgoingFlux", outgoingFlux);
        tag.put("composition", saveComposition());
        tag.putFloat("temperature", temperature);
        tag.putFloat("power", power);

    }

    @Override
    protected void read(@NotNull CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {

        //nbrOfFission = tag.getFloat("nbrOfFission");
        //additionalNeutronsAbsorbed.startWithValue(tag.getFloat("additionalNeutrons"));
        temperature = tag.getFloat("temperature");
        power = tag.getFloat("power");
        outgoingFlux = tag.getFloat("outgoingFlux");
        lastFastFlux = tag.getFloat("lastFastFlux");
        lastSlowFlux = tag.getFloat("lastSlowFlux");
        setComposition(tag.getCompound("composition"));
        super.read(tag, registries, clientPacket);
    }

    public void setComposition(@Nullable CompoundTag composition) {
        if (composition != null) { // If null, keep the default
            inventory.clear();

            //TODO use a codec
            for (Nucleus nucleus : Nucleus.getAllValues()) {

                int key = nucleus.getId();

                if (composition.contains(String.valueOf(key))) {
                    double mol = composition.getDouble(String.valueOf(key));
                    inventory.put(nucleus, (float) mol);
                }
            }

            //add legacy composition

            for (ResourceLocation resourceLocation : IHaveNeutronImpact.fissileCrossSection.keySet()) {
                if (composition.contains(resourceLocation.toString())) {
                    double concentration = composition.getDouble(resourceLocation.toString());
                    if (resourceLocation.equals(CROWNS.resource("u235"))) {
                        inventory.put(NucleusInit.U235, NucleusInit.U235.massToMole((float) (concentration * 3000)));
                    } else if (resourceLocation.equals(CROWNS.resource("u238"))) {
                        inventory.put(NucleusInit.U238, NucleusInit.U238.massToMole((float) (concentration * 3000)));

                    }
                }
            }

        }
    }

    public @NotNull CompoundTag saveComposition() {
        CompoundTag composition = new CompoundTag();

        for (Map.Entry<Nucleus, Float> entry : inventory.entrySet()) {
            Nucleus nucleus = entry.getKey();
            double  mol     = entry.getValue();

            int key = nucleus.getId();
            composition.putDouble(String.valueOf(key), mol);
        }

        return composition;
    }

    @Override
    public void sendData() {
        if (syncCooldown > 0) {
            queuedSync = true;
            return;
        }
        super.sendData();
        queuedSync = false;
        syncCooldown = SYNC_RATE;
    }

    private void meltdown(@NotNull BlockPos pos) {
        assert level != null;
        level.setBlockAndUpdate(pos, FluidInit.CORIUM.get().getFlowing(8, 15, false).createLegacyBlock());
        //level.removeBlockEntity(pos);
    }

    private void standardExplosion(@NotNull BlockPos pos, float power) {
        assert this.level != null;
        nuclearExplosion(this.level, pos, power);
        // Remove the block after the explosion
        level.setBlockAndUpdate(pos, FluidInit.CORIUM.get().getFlowing(8, 15, false).createLegacyBlock());
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput componentInput) {
        CustomData data = componentInput.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            this.setComposition(data.copyTag().getCompound("composition"));
        }
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        CompoundTag compoundtag = new CompoundTag();
        compoundtag.put("composition", saveComposition());
        components.set(DataComponents.CUSTOM_DATA, CustomData.of(compoundtag));
    }

    @Override
    public float getThermalConductivity() {
        return CROWNSConfigs.SERVER.thermal.assemblyBlock.getF();
    }

    @Override
    public float getTemperature() {
        return temperature;
    }

    @Override
    public void addTemperature(float dT) {
        temperature = Math.max(temperature + dT, 0);
    }

    @Override
    public float getThermalCapacity() {
        return C;
    }

    @Override
    public boolean addToGoggleTooltip(@NotNull List<Component> tooltip, boolean isPlayerSneaking) {
        tooltip.add(Component.literal(""));

        tooltip.add(Component.literal("Temperature:").withStyle(ChatFormatting.DARK_RED)
                .append(FormicApiLang.formatTemperature(temperature).component()).withStyle(ChatFormatting.DARK_RED));

        tooltip.add(Component.literal(""));

        tooltip.add(Component.literal("Thermal flux:").withStyle(ChatFormatting.RED)
                .append(FormicApiLang.numberWithSymbol((float) (lastSlowFlux * 20f * Constants.Na * 1e-6f)).component().append("/s").withStyle(ChatFormatting.AQUA)));
        tooltip.add(Component.literal("Fast flux:").withStyle(ChatFormatting.AQUA)
                .append(FormicApiLang.numberWithSymbol((float) (lastFastFlux * 20f * Constants.Na * 1e-6f)).component().append("/s").withStyle(ChatFormatting.AQUA)));

        tooltip.add(Component.literal("Outgoing flux:").withStyle(ChatFormatting.AQUA)
                .append(FormicApiLang.numberWithSymbol((float) (lastFastFlux * 20f * Constants.Na * 1e-6f)).component().append("/s").withStyle(ChatFormatting.AQUA)));
        tooltip.add(Component.literal("Doppler broadening:").withStyle(ChatFormatting.DARK_RED)
                .append(Component.literal(String.format(" : %.3f%%", Math.min(Math.sqrt(temperature) / 500, 1))).withStyle(ChatFormatting.DARK_RED)));
        tooltip.add(Component.literal(""));

        tooltip.add(Component.literal("Composition:").setStyle(Style.EMPTY.withColor(ChatFormatting.GOLD)));

        inventory.forEach((nucleus, mol) -> {
            //if (!whitelist.contains(nucleus.getId())) return;

            String nucleusName   = CROWNSLang.nucleus(nucleus).string();
            double mass          = nucleus.moleToMass(mol);
            double concentration = mass / 3000;

            //if (concentration * 100 < 0.001) return;
            //Add the element type key : [fissile], [fertile] ....

            tooltip.add(Component.literal("  " + nucleusName).withStyle(Style.EMPTY.withColor(ChatFormatting.YELLOW))
                    .append(Component.literal(String.format(" : %.6f%%", concentration * 100)).withStyle(ChatFormatting.GRAY))
                    .append(Component.literal(String.format("% .8fmol", mol)).withStyle(ChatFormatting.GRAY))
            );
        });

        return true;
    }

    @Override
    public @NotNull Couple<Float> absorbNeutrons(@NotNull Couple<Float> radiationFlux) {

        //float temperatureCoef = 1 / Math.max(1, (temperature - 200) * negativeThermalCoef);
        //System.out.println("temperature coef "+ temperatureCoef);

        receivingFastFlux += radiationFlux.getFirst();
        receivingSlowFlux += radiationFlux.getSecond();

        float factor            = (float) Math.clamp(Math.sqrt(temperature) / 500,0, 1);

        float fastAbsorbed = (float) (radiationFlux.getFirst() * fastAbsorptionChance);
        float slowAbsorbed = (float) (radiationFlux.getSecond()  * slowAbsorptionChance);

        float  effectiveSlowFlux = (1 - factor) * slowAbsorbed;
        float  effectiveFastFlux = fastAbsorbed;// + factor * slowAbsorbed;


        return Couple.create(radiationFlux.getFirst() - effectiveFastFlux, radiationFlux.getSecond() - effectiveSlowFlux);
    }


    private void computeAbsorptionChances(){
        float volume = 1f; //(1 * (1 + CROWNSConfigs.SERVER.nuclear.negativeThermalCoef.getF() * (temperature - 300))); // How much the thingamajig "expands"

        //doppler broadening
        fastAbsorptionChance = 0;
        slowAbsorptionChance = 0;

        for (Map.Entry<Nucleus, Float> e : inventory.entrySet()) {
            Nucleus nucleus = e.getKey();
            Float   mol     = e.getValue();
            if (mol.isNaN()) continue;

            fastAbsorptionChance += nucleus.absorb(1, mol, volume, 0.25f, true); // Fast spectrum
            slowAbsorptionChance += nucleus.absorb(1, mol, volume, 0.25f, false); // Thermal spectrum
        }

        fastAbsorptionChance = Math.clamp(fastAbsorptionChance, 0,1);
        slowAbsorptionChance = Math.clamp(slowAbsorptionChance, 0,1);

    }

    @Override
    public void remove() {
        super.remove();
        if (this.level instanceof ServerLevel serverLevel)
            RayTracingRadiation.removeSource(serverLevel, this.getBlockPos());

    }

    @Override
    public float getEffectiveK() {
        return 0;
    }

    @Override
    public float getPower() {
        return power;
    }

    @Override
    public float getFastNeutronOutput() {
        return outgoingFlux;
    }
}