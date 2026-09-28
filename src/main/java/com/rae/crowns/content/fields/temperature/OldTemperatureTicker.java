package com.rae.crowns.content.fields.temperature;

import com.rae.crowns.content.fields.util.AbstractDataLayer;
import com.rae.crowns.content.fields.util.DataLayerType;
import com.rae.crowns.content.fields.util.PhysicsWorldData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;

import java.util.Set;

public class OldTemperatureTicker {
    static final         byte   MIN_X         = 1;
    static final         byte   MAX_X         = 1 << 1;
    static final         byte   MIN_Y         = 1 << 2;
    static final         byte   MAX_Y         = 1 << 3;
    static final         byte   MIN_Z         = 1 << 4;
    static final         byte   MAX_Z         = 1 << 5;
    static final         byte[] BOUNDARY_MASK = new byte[4096];
    private static final float  EPSILON       = 1e-1f;
    public static        int    TICK_PERIOD   = 1;
    public static        float  DT            = TICK_PERIOD / 20f;
    public static        float  CAPACITY      = 3e6f;// high capacity to avoid oscillations

    static {
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {

                    int i = x | (z << 4) | (y << 8);

                    byte mask = 0;

                    if (x == 0) mask |= MIN_X;
                    if (x == 15) mask |= MAX_X;

                    if (y == 0) mask |= MIN_Y;
                    if (y == 15) mask |= MAX_Y;

                    if (z == 0) mask |= MIN_Z;
                    if (z == 15) mask |= MAX_Z;

                    BOUNDARY_MASK[i] = mask;
                }
            }
        }
    }
    //Let's make it non static

    float[] nextTemperature;//buffer for to use for the temperature. it will be used in the pull back.

    // --- PACKING SECTION COORDINATES ---
    public static long packSection(int sx, int sy, int sz) {
        return ((long) sx & 0x3FFFFF) << 42
                | ((long) sz & 0x3FFFFF) << 20
                | ((long) sy & 0xFFFFF);
    }

    public void tick(@NotNull Set<Long> tickingSections, @NotNull PhysicsWorldData data) {
        pushDynamicData(data);

        // --- MAIN TICK LOOP FOR SECTIONS ---
        for (long packedSection : tickingSections) {
            int sx = unpackSectionX(packedSection);
            int sy = unpackSectionY(packedSection);
            int sz = unpackSectionZ(packedSection);

            TemperatureDataLayer temperatureData        = (TemperatureDataLayer) data.getLayer(packedSection, DataLayerType.TEMPERATURE);
            TemperatureDataLayer defaultTemperatureData = (TemperatureDataLayer) data.getLayer(packedSection, DataLayerType.DEFAULT_TEMPERATURE);
            ConductionDataLayer  conductionData         = (ConductionDataLayer) data.getLayer(packedSection, DataLayerType.CONDUCTION);
            ResilienceDataLayer  resilienceData         = (ResilienceDataLayer) data.getLayer(packedSection, DataLayerType.RESILIENCE);

            if (temperatureData == null || conductionData == null || resilienceData == null || defaultTemperatureData == null)
                continue;

            long xmSection = SectionPos.asLong(sx - 1, sy, sz);
            long xpSection = SectionPos.asLong(sx + 1, sy, sz);

            long ymSection = SectionPos.asLong(sx, sy - 1, sz);
            long ypSection = SectionPos.asLong(sx, sy + 1, sz);

            long zmSection = SectionPos.asLong(sx, sy, sz - 1);
            long zpSection = SectionPos.asLong(sx, sy, sz + 1);

            TemperatureDataLayer tempXm = (TemperatureDataLayer) data.getLayer(xmSection, DataLayerType.TEMPERATURE);
            TemperatureDataLayer tempXp = (TemperatureDataLayer) data.getLayer(xpSection, DataLayerType.TEMPERATURE);
            TemperatureDataLayer tempYm = (TemperatureDataLayer) data.getLayer(ymSection, DataLayerType.TEMPERATURE);
            TemperatureDataLayer tempYp = (TemperatureDataLayer) data.getLayer(ypSection, DataLayerType.TEMPERATURE);
            TemperatureDataLayer tempZm = (TemperatureDataLayer) data.getLayer(zmSection, DataLayerType.TEMPERATURE);
            TemperatureDataLayer tempZp = (TemperatureDataLayer) data.getLayer(zpSection, DataLayerType.TEMPERATURE);

            ConductionDataLayer condXm = (ConductionDataLayer) data.getLayer(xmSection, DataLayerType.CONDUCTION);
            ConductionDataLayer condXp = (ConductionDataLayer) data.getLayer(xpSection, DataLayerType.CONDUCTION);
            ConductionDataLayer condYm = (ConductionDataLayer) data.getLayer(ymSection, DataLayerType.CONDUCTION);
            ConductionDataLayer condYp = (ConductionDataLayer) data.getLayer(ypSection, DataLayerType.CONDUCTION);
            ConductionDataLayer condZm = (ConductionDataLayer) data.getLayer(zmSection, DataLayerType.CONDUCTION);
            ConductionDataLayer condZp = (ConductionDataLayer) data.getLayer(zpSection, DataLayerType.CONDUCTION);

            //TODO iterate over center first then neighbors to avoid branching.

            // Interior cells only: x,y,z in [1,14]
            // No cross-section checks required.
            boolean anySignificantChange = false;
            boolean[] boundaryChanged = new boolean[6];//use this to say if sections need to tick next time or not.

            //float[] getDirect...;

            for (short y = 1; y < 15; y++) {
                for (short z = 1; z < 15; z++) {

                    short base = (short) ((y << 8) | (z << 4));

                    for (short x = 1; x < 15; x++) {

                        short idx = (short) (base | x);

                        float selfDefaultTemp = defaultTemperatureData.getDirect(idx);
                        float selfTemp        = temperatureData.getDirect(idx);
                        float selfCond        = conductionData.getDirect(idx);

                        float totalFlux = 0f;

                        // direct neighbors
                        short xm = (short) (idx - 1);
                        short xp = (short) (idx + 1);
                        short zm = (short) (idx - 16);
                        short zp = (short) (idx + 16);
                        short ym = (short) (idx - 256);
                        short yp = (short) (idx + 256);

                        totalFlux += conduct(temperatureData, conductionData, xm, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, xp, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, ym, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, yp, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, zm, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, zp, selfCond, selfTemp);

                        float res = resilienceData.getDirect(idx);

                        float newTemp =
                                (float) Mth.clamp(
                                        selfTemp + ((selfDefaultTemp - selfTemp) * res * 1000f + (1 - res) * totalFlux) * DT / CAPACITY,
                                        TemperatureDataLayer.MIN_TEMPERATURE,
                                        TemperatureDataLayer.MAX_TEMPERATURE
                                );

                        //set in the array instead.
                        if (newTemp != selfTemp) {
                            temperatureData.setDirect(idx, newTemp);

                            if (Mth.abs(selfTemp - newTemp) > EPSILON) {
                                anySignificantChange = true;

                            }
                        }
                    }
                }
            }

            if (tempXm != null && condXm != null) {
                for (short y = 1; y < 15; y++) {
                    for (short z = 1; z < 15; z++) {
                        short idx = (short) ((y << 8) | (z << 4));

                        float selfDefaultTemp = defaultTemperatureData.getDirect(idx);
                        float selfTemp        = temperatureData.getDirect(idx);
                        float selfCond        = conductionData.getDirect(idx);

                        float totalFlux = 0f;

                        short xm = (short) (idx + 15); // local x=15 in xmSection
                        short xp = (short) (idx + 1);
                        short zm = (short) (idx - 16);
                        short zp = (short) (idx + 16);
                        short ym = (short) (idx - 256);
                        short yp = (short) (idx + 256);

                        totalFlux += conduct(tempXm, condXm, xm, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, xp, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, ym, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, yp, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, zm, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, zp, selfCond, selfTemp);

                        float res = resilienceData.getDirect(idx);

                        float newTemp =
                                (float) Mth.clamp(
                                        selfTemp + ((selfDefaultTemp - selfTemp) * res * 1000f + totalFlux) * DT / CAPACITY,
                                        TemperatureDataLayer.MIN_TEMPERATURE,
                                        TemperatureDataLayer.MAX_TEMPERATURE
                                );

                        if (newTemp != selfTemp) {
                            temperatureData.setDirect(idx, newTemp);

                            if (Mth.abs(selfTemp - newTemp) > EPSILON) {
                                boundaryChanged[0] = true;
                                anySignificantChange = true;
                            }
                        }
                    }
                }
            }

            // + X (x = 15, cross-section neighbor is xpSection)
            if (tempXp != null && condXp != null) {
                for (short y = 1; y < 15; y++) {
                    for (short z = 1; z < 15; z++) {
                        short idx = (short) (15 | (y << 8) | (z << 4));

                        float selfDefaultTemp = defaultTemperatureData.getDirect(idx);
                        float selfTemp        = temperatureData.getDirect(idx);
                        float selfCond        = conductionData.getDirect(idx);

                        float totalFlux = 0f;

                        short xm = (short) (idx - 1);
                        short xp = (short) (idx - 15); // local x=0 in xpSection
                        short zm = (short) (idx - 16);
                        short zp = (short) (idx + 16);
                        short ym = (short) (idx - 256);
                        short yp = (short) (idx + 256);

                        totalFlux += conduct(temperatureData, conductionData, xm, selfCond, selfTemp);
                        totalFlux += conduct(tempXp, condXp, xp, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, ym, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, yp, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, zm, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, zp, selfCond, selfTemp);

                        float res = resilienceData.getDirect(idx);

                        float newTemp =
                                (float) Mth.clamp(
                                        selfTemp + ((selfDefaultTemp - selfTemp) * res * 1000f + totalFlux) * DT / CAPACITY,
                                        TemperatureDataLayer.MIN_TEMPERATURE,
                                        TemperatureDataLayer.MAX_TEMPERATURE
                                );

                        if (newTemp != selfTemp) {
                            temperatureData.setDirect(idx, newTemp);

                            if (Mth.abs(selfTemp - newTemp) > EPSILON) {
                                boundaryChanged[1] = true;
                                anySignificantChange = true;
                            }
                        }
                    }
                }
            }

            // Y faces

            // - Y (y = 0, cross-section neighbor is ymSection)
            if (tempYm != null && condYm != null) {
                for (short x = 1; x < 15; x++) {
                    for (short z = 1; z < 15; z++) {
                        short idx = (short) ((z << 4) | x);

                        float selfDefaultTemp = defaultTemperatureData.getDirect(idx);
                        float selfTemp        = temperatureData.getDirect(idx);
                        float selfCond        = conductionData.getDirect(idx);

                        float totalFlux = 0f;

                        short xm = (short) (idx - 1);
                        short xp = (short) (idx + 1);
                        short zm = (short) (idx - 16);
                        short zp = (short) (idx + 16);
                        short ym = (short) (idx + 3840); // local y=15 in ymSection
                        short yp = (short) (idx + 256);

                        totalFlux += conduct(temperatureData, conductionData, xm, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, xp, selfCond, selfTemp);
                        totalFlux += conduct(tempYm, condYm, ym, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, yp, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, zm, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, zp, selfCond, selfTemp);

                        float res = resilienceData.getDirect(idx);

                        float newTemp =
                                (float) Mth.clamp(
                                        selfTemp + ((selfDefaultTemp - selfTemp) * res * 1000f + totalFlux) * DT / CAPACITY,
                                        TemperatureDataLayer.MIN_TEMPERATURE,
                                        TemperatureDataLayer.MAX_TEMPERATURE
                                );

                        if (newTemp != selfTemp) {
                            temperatureData.setDirect(idx, newTemp);

                            if (Mth.abs(selfTemp - newTemp) > EPSILON) {
                                boundaryChanged[2] = true;
                                anySignificantChange = true;
                            }
                        }
                    }
                }
            }

            // + Y (y = 15, cross-section neighbor is ypSection)
            if (tempYp != null && condYp != null) {
                for (short x = 1; x < 15; x++) {
                    for (short z = 1; z < 15; z++) {
                        short idx = (short) (3840 | (z << 4) | x);

                        float selfDefaultTemp = defaultTemperatureData.getDirect(idx);
                        float selfTemp        = temperatureData.getDirect(idx);
                        float selfCond        = conductionData.getDirect(idx);

                        float totalFlux = 0f;

                        short xm = (short) (idx - 1);
                        short xp = (short) (idx + 1);
                        short zm = (short) (idx - 16);
                        short zp = (short) (idx + 16);
                        short ym = (short) (idx - 256);
                        short yp = (short) (idx - 3840); // local y=0 in ypSection

                        totalFlux += conduct(temperatureData, conductionData, xm, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, xp, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, ym, selfCond, selfTemp);
                        totalFlux += conduct(tempYp, condYp, yp, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, zm, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, zp, selfCond, selfTemp);

                        float res = resilienceData.getDirect(idx);

                        float newTemp =
                                (float) Mth.clamp(
                                        selfTemp + ((selfDefaultTemp - selfTemp) * res * 1000f + totalFlux) * DT / CAPACITY,
                                        TemperatureDataLayer.MIN_TEMPERATURE,
                                        TemperatureDataLayer.MAX_TEMPERATURE
                                );

                        if (newTemp != selfTemp) {
                            temperatureData.setDirect(idx, newTemp);

                            if (Mth.abs(selfTemp - newTemp) > EPSILON) {
                                boundaryChanged[3] = true;
                                anySignificantChange = true;
                            }
                        }
                    }
                }
            }

            // Z faces

            // - Z (z = 0, cross-section neighbor is zmSection)
            if (tempZm != null && condZm != null) {
                for (short x = 1; x < 15; x++) {
                    for (short y = 1; y < 15; y++) {
                        short idx = (short) ((y << 8) | x);

                        float selfDefaultTemp = defaultTemperatureData.getDirect(idx);
                        float selfTemp        = temperatureData.getDirect(idx);
                        float selfCond        = conductionData.getDirect(idx);

                        float totalFlux = 0f;

                        short xm = (short) (idx - 1);
                        short xp = (short) (idx + 1);
                        short zm = (short) (idx + 240); // local z=15 in zmSection
                        short zp = (short) (idx + 16);
                        short ym = (short) (idx - 256);
                        short yp = (short) (idx + 256);

                        totalFlux += conduct(temperatureData, conductionData, xm, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, xp, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, ym, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, yp, selfCond, selfTemp);
                        totalFlux += conduct(tempZm, condZm, zm, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, zp, selfCond, selfTemp);

                        float res = resilienceData.getDirect(idx);

                        float newTemp =
                                (float) Mth.clamp(
                                        selfTemp + ((selfDefaultTemp - selfTemp) * res * 1000f + totalFlux) * DT / CAPACITY,
                                        TemperatureDataLayer.MIN_TEMPERATURE,
                                        TemperatureDataLayer.MAX_TEMPERATURE
                                );

                        if (newTemp != selfTemp) {
                            temperatureData.setDirect(idx, newTemp);

                            if (Mth.abs(selfTemp - newTemp) > EPSILON) {
                                boundaryChanged[4] = true;
                                anySignificantChange = true;
                            }
                        }
                    }
                }
            }

            // + Z (z = 15, cross-section neighbor is zpSection)
            if (tempZp != null && condZp != null) {
                for (short x = 1; x < 15; x++) {
                    for (short y = 1; y < 15; y++) {
                        short idx = (short) ((y << 8) | 240 | x);

                        float selfDefaultTemp = defaultTemperatureData.getDirect(idx);
                        float selfTemp        = temperatureData.getDirect(idx);
                        float selfCond        = conductionData.getDirect(idx);

                        float totalFlux = 0f;

                        short xm = (short) (idx - 1);
                        short xp = (short) (idx + 1);
                        short zm = (short) (idx - 16);
                        short zp = (short) (idx - 240); // local z=0 in zpSection
                        short ym = (short) (idx - 256);
                        short yp = (short) (idx + 256);

                        totalFlux += conduct(temperatureData, conductionData, xm, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, xp, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, ym, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, yp, selfCond, selfTemp);
                        totalFlux += conduct(temperatureData, conductionData, zm, selfCond, selfTemp);
                        totalFlux += conduct(tempZp, condZp, zp, selfCond, selfTemp);

                        float res = resilienceData.getDirect(idx);

                        float newTemp =
                                (float) Mth.clamp(
                                        selfTemp + ((selfDefaultTemp - selfTemp) * res * 1000f + totalFlux) * DT / CAPACITY,
                                        TemperatureDataLayer.MIN_TEMPERATURE,
                                        TemperatureDataLayer.MAX_TEMPERATURE
                                );

                        if (newTemp != selfTemp) {
                            temperatureData.setDirect(idx, newTemp);

                            if (Mth.abs(selfTemp - newTemp) > EPSILON) {
                                boundaryChanged[5] = true;
                                anySignificantChange = true;
                            }
                        }
                    }
                }
            }

            //TODO make the edges and the corner

            // --- WAKE UP NEIGHBOR SECTIONS WHOSE SHARED FACE ACTUALLY CHANGED ---
            if (boundaryChanged[0]) data.setNeedTicking(xmSection);
            if (boundaryChanged[1]) data.setNeedTicking(xpSection);
            if (boundaryChanged[2]) data.setNeedTicking(ymSection);
            if (boundaryChanged[3]) data.setNeedTicking(ypSection);
            if (boundaryChanged[4]) data.setNeedTicking(zmSection);
            if (boundaryChanged[5]) data.setNeedTicking(zpSection);
            if (anySignificantChange) data.setNeedTicking(packedSection);
            else data.setNoTicking(packedSection);
        }

        pullDynamicData(data);
    }

    /**
     * Copies dynamic (entity/block-source) temperatures into the section layers before ticking.
     */
    private void pushDynamicData(@NotNull PhysicsWorldData data) {
        data.getDynamicData().forEach((key, source) -> {
            BlockPos pos           = BlockPos.of(key);//allocation = bad
            int      sx            = pos.getX() >> 4;
            int      sy            = pos.getY() >> 4;
            int      sz            = pos.getZ() >> 4;
            long     packedSection = SectionPos.asLong(sx, sy, sz);

            AbstractDataLayer tempLayer    = data.getLayer(packedSection, DataLayerType.TEMPERATURE);
            AbstractDataLayer defaultLayer = data.getLayer(packedSection, DataLayerType.DEFAULT_TEMPERATURE);
            AbstractDataLayer condLayer    = data.getLayer(packedSection, DataLayerType.CONDUCTION);
            AbstractDataLayer resLayer     = data.getLayer(packedSection, DataLayerType.RESILIENCE);

            if (tempLayer == null || defaultLayer == null || condLayer == null || resLayer == null) return;

            int lx = pos.getX() & 15;
            int ly = pos.getY() & 15;
            int lz = pos.getZ() & 15;

            float temp     = source.getTemperature();
            short localIdx = index3DTo1D(lx, ly, lz);
            tempLayer.setDirect(localIdx, temp);
            defaultLayer.setDirect(localIdx, temp);
            resLayer.setDirect(localIdx, 0f);
            condLayer.setDirect(localIdx, source.getThermalConductivity());

            data.setNeedTicking(packedSection);
        });
    }

    public static int unpackSectionX(long packed) {
        return (int) (packed >> 42);
    }

    public static int unpackSectionY(long packed) {
        return (int) (packed << 44 >> 44);
    }

    public static int unpackSectionZ(long packed) {
        return (int) (packed << 22 >> 42);
    }

    private static float conduct(TemperatureDataLayer temperatureData, ConductionDataLayer conductionData, short xm, float selfCond, float selfTemp) {
        float blend = 2 * (conductionData.getDirect(xm) * selfCond) / (conductionData.getDirect(xm) + selfCond);//harmonic mean
        return (float) ((temperatureData.getDirect(xm) - selfTemp) * Math.min(blend, 1e5));
    }

    /**
     * Feeds the resulting section temperatures back into the dynamic sources after ticking.
     */
    private void pullDynamicData(@NotNull PhysicsWorldData data) {
        data.getDynamicData().forEach((key, source) -> {
            BlockPos pos           = BlockPos.of(key);//allocation = bad
            int      sx            = pos.getX() >> 4;
            int      sy            = pos.getY() >> 4;
            int      sz            = pos.getZ() >> 4;
            long     packedSection = SectionPos.asLong(sx, sy, sz);

            AbstractDataLayer tempLayer = data.getLayer(packedSection, DataLayerType.TEMPERATURE);

            if (tempLayer == null) return;

            int lx = pos.getX() & 15;
            int ly = pos.getY() & 15;
            int lz = pos.getZ() & 15;

            short localIdx = index3DTo1D(lx, ly, lz);
            source.addTemperature(tempLayer.getDirect(localIdx) - source.getTemperature());

            data.setNeedTicking(packedSection);
        });
    }

    private static short index3DTo1D(int x, int y, int z) {
        return (short) ((y << 8) | (z << 4) | x);
    }

    /**
     * Same physics as {@link #tick}, but instead of 7 hand-unrolled loops (interior + 6 faces),
     * this walks every cell in the section once and uses {@link #BOUNDARY_MASK} to decide, per
     * axis, whether the neighbor is in the same section or across a section boundary.
     * <p>
     * Trade-off vs {@link #tick}: one branch per axis per cell (6 branches/cell, ~4096 cells)
     * instead of zero branches for the ~2744 interior cells and a handful of unrolled loops for
     * the ~1352 boundary cells. Kept side-by-side with {@code tick} so the two strategies can be
     * benchmarked against each other.
     */
    public void cleanerTick(@NotNull Set<Long> tickingSections, @NotNull PhysicsWorldData data) {
        pushDynamicData(data);

        if (nextTemperature == null || nextTemperature.length < tickingSections.size() * 4096) {
            nextTemperature = new float[tickingSections.size() * 4096];
        }

        int sectionIdx = 0;
        for (long packedSection : tickingSections) {
            int sx = unpackSectionX(packedSection);
            int sy = unpackSectionY(packedSection);
            int sz = unpackSectionZ(packedSection);

            TemperatureDataLayer temperatureData        = (TemperatureDataLayer) data.getLayer(packedSection, DataLayerType.TEMPERATURE);
            TemperatureDataLayer defaultTemperatureData = (TemperatureDataLayer) data.getLayer(packedSection, DataLayerType.DEFAULT_TEMPERATURE);
            ConductionDataLayer  conductionData         = (ConductionDataLayer) data.getLayer(packedSection, DataLayerType.CONDUCTION);
            ResilienceDataLayer  resilienceData         = (ResilienceDataLayer) data.getLayer(packedSection, DataLayerType.RESILIENCE);
            //we can assert that they are not null
            if (temperatureData == null || conductionData == null || resilienceData == null || defaultTemperatureData == null)
                continue;

            long xmSection = SectionPos.asLong(sx - 1, sy, sz);
            long xpSection = SectionPos.asLong(sx + 1, sy, sz);
            long ymSection = SectionPos.asLong(sx, sy - 1, sz);
            long ypSection = SectionPos.asLong(sx, sy + 1, sz);
            long zmSection = SectionPos.asLong(sx, sy, sz - 1);
            long zpSection = SectionPos.asLong(sx, sy, sz + 1);

            TemperatureDataLayer tempXm = (TemperatureDataLayer) data.getLayer(xmSection, DataLayerType.TEMPERATURE);
            TemperatureDataLayer tempXp = (TemperatureDataLayer) data.getLayer(xpSection, DataLayerType.TEMPERATURE);
            TemperatureDataLayer tempYm = (TemperatureDataLayer) data.getLayer(ymSection, DataLayerType.TEMPERATURE);
            TemperatureDataLayer tempYp = (TemperatureDataLayer) data.getLayer(ypSection, DataLayerType.TEMPERATURE);
            TemperatureDataLayer tempZm = (TemperatureDataLayer) data.getLayer(zmSection, DataLayerType.TEMPERATURE);
            TemperatureDataLayer tempZp = (TemperatureDataLayer) data.getLayer(zpSection, DataLayerType.TEMPERATURE);

            ConductionDataLayer condXm = (ConductionDataLayer) data.getLayer(xmSection, DataLayerType.CONDUCTION);
            ConductionDataLayer condXp = (ConductionDataLayer) data.getLayer(xpSection, DataLayerType.CONDUCTION);
            ConductionDataLayer condYm = (ConductionDataLayer) data.getLayer(ymSection, DataLayerType.CONDUCTION);
            ConductionDataLayer condYp = (ConductionDataLayer) data.getLayer(ypSection, DataLayerType.CONDUCTION);
            ConductionDataLayer condZm = (ConductionDataLayer) data.getLayer(zmSection, DataLayerType.CONDUCTION);
            ConductionDataLayer condZp = (ConductionDataLayer) data.getLayer(zpSection, DataLayerType.CONDUCTION);

            boolean[] boundaryChanged      = new boolean[6];
            boolean   anySignificantChange = false;

            //we can pull the data directly.

            for (short idx = 0; idx < 4096; idx++) {
                byte mask = BOUNDARY_MASK[idx];

                float selfDefaultTemp = defaultTemperatureData.getDirect(idx);
                float selfTemp        = temperatureData.getDirect(idx);
                float selfCond        = conductionData.getDirect(idx);

                float totalFlux = 0f;

                // -X
                if ((mask & MIN_X) != 0) {
                    if (tempXm != null && condXm != null) {
                        totalFlux += conduct(tempXm, condXm, (short) (idx + 15), selfCond, selfTemp);
                    }
                } else {
                    totalFlux += conduct(temperatureData, conductionData, (short) (idx - 1), selfCond, selfTemp);
                }

                // +X
                if ((mask & MAX_X) != 0) {
                    if (tempXp != null && condXp != null) {
                        totalFlux += conduct(tempXp, condXp, (short) (idx - 15), selfCond, selfTemp);
                    }
                } else {
                    totalFlux += conduct(temperatureData, conductionData, (short) (idx + 1), selfCond, selfTemp);
                }

                // -Y
                if ((mask & MIN_Y) != 0) {
                    if ( tempYm != null && condYm != null) {
                        totalFlux += conduct(tempYm, condYm, (short) (idx + 3840), selfCond, selfTemp);
                    }
                } else {
                    totalFlux += conduct(temperatureData, conductionData, (short) (idx - 256), selfCond, selfTemp);
                }

                // +Y
                if ((mask & MAX_Y) != 0 ) {
                    if (tempYp != null && condYp != null) {
                        totalFlux += conduct(tempYp, condYp, (short) (idx - 3840), selfCond, selfTemp);
                    }
                } else {
                    totalFlux += conduct(temperatureData, conductionData, (short) (idx + 256), selfCond, selfTemp);
                }

                // -Z
                if ((mask & MIN_Z) != 0) {
                    if (tempZm != null && condZm != null) {
                        totalFlux += conduct(tempZm, condZm, (short) (idx + 240), selfCond, selfTemp);
                    }
                } else {
                    totalFlux += conduct(temperatureData, conductionData, (short) (idx - 16), selfCond, selfTemp);
                }

                // +Z
                if ((mask & MAX_Z) != 0) {
                    if (tempZp != null && condZp != null) {
                        totalFlux += conduct(tempZp, condZp, (short) (idx - 240), selfCond, selfTemp);
                    }
                } else {
                    totalFlux += conduct(temperatureData, conductionData, (short) (idx + 16), selfCond, selfTemp);
                }

                float res = resilienceData.getDirect(idx);

                float newTemp = selfTemp + ((selfDefaultTemp - selfTemp) * res * 1e5f + totalFlux) * DT / CAPACITY;


                nextTemperature[sectionIdx * 4096 + idx] = newTemp;
                //temperatureData.setDirect(idx, newTemp);

                if ((selfTemp - newTemp) > EPSILON || (newTemp - selfTemp) > EPSILON) {
                    //data.setNeedTicking(packedSection);
                    anySignificantChange = true;

                    if (mask != 0) {
                        if ((mask & MIN_X) != 0) boundaryChanged[0] = true;
                        if ((mask & MAX_X) != 0) boundaryChanged[1] = true;
                        if ((mask & MIN_Y) != 0) boundaryChanged[2] = true;
                        if ((mask & MAX_Y) != 0) boundaryChanged[3] = true;
                        if ((mask & MIN_Z) != 0) boundaryChanged[4] = true;
                        if ((mask & MAX_Z) != 0) boundaryChanged[5] = true;
                    }

                }
            }
            if (boundaryChanged[0]) data.setNeedTicking(xmSection);
            if (boundaryChanged[1]) data.setNeedTicking(xpSection);
            if (boundaryChanged[2]) data.setNeedTicking(ymSection);
            if (boundaryChanged[3]) data.setNeedTicking(ypSection);
            if (boundaryChanged[4]) data.setNeedTicking(zmSection);
            if (boundaryChanged[5]) data.setNeedTicking(zpSection);
            if (anySignificantChange) data.setNeedTicking(packedSection);
            else data.setNoTicking(packedSection);
            sectionIdx++;
        }

        sectionIdx = 0;
        for (long packedSection : tickingSections) {
            for (short idx = 0; idx < 4096; idx++) {
                TemperatureDataLayer temperatureData = (TemperatureDataLayer) data.getLayer(packedSection, DataLayerType.TEMPERATURE);

                assert temperatureData != null;
                temperatureData.setDirect(idx, nextTemperature[sectionIdx * 4096 + idx]);
            }
            sectionIdx++;
        }

        pullDynamicData(data);
    }
}