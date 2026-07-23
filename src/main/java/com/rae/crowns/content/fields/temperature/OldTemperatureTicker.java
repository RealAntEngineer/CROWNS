package com.rae.crowns.content.fields.temperature;

import com.rae.crowns.CROWNS;
import com.rae.crowns.content.fields.util.AbstractDataLayer;
import com.rae.crowns.content.fields.util.DataLayerType;
import com.rae.crowns.content.fields.util.PhysicsWorldData;
import com.rae.crowns.content.thermodynamics.IHaveTemperature;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;

import java.util.*;

public class OldTemperatureTicker {
    private static final float EPSILON = 1e-1f;
    public static int TICK_PERIOD = 1;
    public static float DT          = TICK_PERIOD / 20f;
    public static float CAPACITY    = 3e4f;

    static final byte MIN_X = 1;
    static final byte MAX_X = 1 << 1;
    static final byte MIN_Y = 1 << 2;
    static final byte MAX_Y = 1 << 3;
    static final byte MIN_Z = 1 << 4;
    static final byte MAX_Z = 1 << 5;

    static final byte[] BOUNDARY_MASK = new byte[4096];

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

    // --- PACKING SECTION COORDINATES ---
    public static long packSection(int sx, int sy, int sz) {
        return ((long) sx & 0x3FFFFF) << 42
                | ((long) sz & 0x3FFFFF) << 20
                | ((long) sy & 0xFFFFF);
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


    private static short index3DTo1D(int x, int y, int z) {
        return (short) ((y << 8) | (z << 4) | x);
    }

    public static void tick(@NotNull Set<Long> tickingSections, @NotNull PhysicsWorldData data) {
        //List<Vec3i> toDump = new ArrayList<>();

        // --- DYNAMIC DATA LOOP ---

        //TODO sort by sections first
        data.getDynamicData().forEach((key, source) -> {
            BlockPos pos = BlockPos.of(key);//allocation = bad
            int sx = pos.getX() >> 4;
            int sy = pos.getY() >> 4;
            int sz = pos.getZ() >> 4;
            long packedSection = SectionPos.asLong(sx, sy, sz);

            AbstractDataLayer tempLayer    = data.getLayer(packedSection, DataLayerType.TEMPERATURE);
            AbstractDataLayer defaultLayer = data.getLayer(packedSection, DataLayerType.DEFAULT_TEMPERATURE);
            AbstractDataLayer  condLayer    = data.getLayer(packedSection, DataLayerType.CONDUCTION);
            AbstractDataLayer  resLayer     = data.getLayer(packedSection, DataLayerType.RESILIENCE);

            if (tempLayer == null || defaultLayer == null || condLayer == null || resLayer == null) return;

            int lx = pos.getX() & 15;
            int ly = pos.getY() & 15;
            int lz = pos.getZ() & 15;

            float temp = source.getTemperature();
            short localIdx = index3DTo1D(lx, ly, lz);
            tempLayer.setDirect(localIdx, temp);
            defaultLayer.setDirect(localIdx, temp);
            resLayer.setDirect(localIdx, 0f);
            condLayer.setDirect(localIdx, source.getThermalConductivity());

            data.setNeedTicking(packedSection);
        });

        // --- MAIN TICK LOOP FOR SECTIONS ---
        BlockPos.MutableBlockPos base = new BlockPos.MutableBlockPos();
        for (long packedSection : tickingSections) {
            int                      sx   = unpackSectionX(packedSection);
            int                      sy   = unpackSectionY(packedSection);
            int                      sz   = unpackSectionZ(packedSection);
            base.set(sx << 4, sy << 4, sz << 4);

            TemperatureDataLayer temperatureData        = (TemperatureDataLayer) data.getLayer(packedSection, DataLayerType.TEMPERATURE);
            TemperatureDataLayer defaultTemperatureData = (TemperatureDataLayer) data.getLayer(packedSection, DataLayerType.DEFAULT_TEMPERATURE);
            ConductionDataLayer  conductionData         = (ConductionDataLayer) data.getLayer(packedSection, DataLayerType.CONDUCTION);
            ResilienceDataLayer  resilienceData         = (ResilienceDataLayer) data.getLayer(packedSection, DataLayerType.RESILIENCE);

            if (temperatureData == null || conductionData == null || resilienceData == null || defaultTemperatureData == null) continue;

            //TODO iterate over center first then neighbors to avoid branching.
            for (short x = 1; x < 15; x++) {
                for (short y = 1; y < 15; y++) {
                    for (short z = 1; z < 15; z++) {



                        //BlockPos pos = base.move(x, y, z);

                        float selfDefaultTemp = defaultTemperatureData.get(x, y, z);
                        float selfTemp        = temperatureData.get(x, y, z);
                        float selfCond        = conductionData.get(x, y, z);

                        float totalFlux = 0;
                        //float weights = 0;
                        float maxTemp = selfTemp;
                        float minTemp = selfTemp;

                        // --- NEIGHBORS ---
                        for (Direction dir : Direction.values()) {
                            short nx = (short) (x + dir.getStepX());
                            short ny = (short) (y + dir.getStepY());
                            short nz = (short) (z + dir.getStepZ());


                            //this changed compared to previous version check if it's still valid (I don't think it's right.)
                            if (0 <= nx && nx < 16 && 0 <= ny && ny < 16 && 0 <= nz && nz < 16) {
                                float neighborTemp = temperatureData.get(nx, ny, nz);
                                float neighborCond = conductionData.get(nx, ny, nz);

                                maxTemp = Math.max(neighborTemp, maxTemp);
                                minTemp = Math.min(neighborTemp, minTemp);

                                float blend = (neighborCond * selfCond) / (neighborCond + selfCond);
                                totalFlux += (neighborTemp - selfTemp) * blend;
                            } else {
                                // --- CROSS-SECTION NEIGHBORS ---
                                int nsx = sx, nsy = sy, nsz = sz;
                                short lx  = nx, ly = ny, lz = nz;

                                if (nx < 0) {
                                    nsx--;
                                    lx += 16;
                                } else if (nx >= 16) {
                                    nsx++;
                                    lx -= 16;
                                }

                                if (ny < 0) {
                                    nsy--;
                                    ly += 16;
                                } else if (ny >= 16) {
                                    nsy++;
                                    ly -= 16;
                                }

                                if (nz < 0) {
                                    nsz--;
                                    lz += 16;
                                } else if (nz >= 16) {
                                    nsz++;
                                    lz -= 16;
                                }

                                //TODO embed neighbors into the DataLayer -> will be populated and maintained by the PhysicsWorldData.
                                long                 neighborPacked   = packSection(nsx, nsy, nsz);
                                TemperatureDataLayer neighborTempData = (TemperatureDataLayer) data.getLayer(neighborPacked, DataLayerType.TEMPERATURE);
                                ConductionDataLayer  neighborCondData = (ConductionDataLayer) data.getLayer(neighborPacked, DataLayerType.CONDUCTION);

                                if (neighborTempData != null && neighborCondData != null) {
                                    float neighborTemp = neighborTempData.get(lx, ly, lz);
                                    float neighborCond = neighborCondData.get(lx, ly, lz);

                                    maxTemp = Math.max(neighborTemp, maxTemp);
                                    minTemp = Math.min(neighborTemp, minTemp);
                                    //conduction bwn neighbor.
                                    float blend = (neighborCond * selfCond) / (neighborCond + selfCond);
                                    totalFlux += (neighborTemp - selfTemp) * blend;
                                    //weights += blend;
                                }
                            }
                        }

                        float res = resilienceData.get(x, y, z);
                        float newTemp =
                                (float) Mth.clamp(
                                        selfTemp + //
                                                ((selfDefaultTemp - selfTemp) * res * 1000d //ground callback
                                                ) * DT / CAPACITY,//fluxes sums.
                            /*Mth.clamp((selfDefaultTemp - selfTemp) * resilienceData.get(x, y, z) + totalFlux / weights,
                                    minTemp, maxTemp),*/
                                        TemperatureDataLayer.MIN_TEMPERATURE, TemperatureDataLayer.MAX_TEMPERATURE);

                        //newTemp = newTemp * 0.9f + selfTemp * 0.1f;
                        //TODO new temp should be stored in a working buffer then sent to the section at once.
                        // That way directional bias is removed. You could use a direct access to the underlying array for that.

                        //TODO do a separate loop to send the temperature to the dynamic data, this is way too expensive.


                        //for now new temp get written directly and dynamic is done afterward.
                        if (newTemp != selfTemp) {
                            temperatureData.set(x, y, z, newTemp);
                            if (Mth.abs(selfTemp - newTemp) > EPSILON) {
                                data.setNeedTicking(packedSection);

                                // --- MARK CROSS-SECTION DIRTY SECTIONS ---
                                for (Direction dir : Direction.values()) {
                                    int nx = x + dir.getStepX();
                                    int ny = y + dir.getStepY();
                                    int nz = z + dir.getStepZ();

                                    if (nx < 0 || nx >= 16 || ny < 0 || ny >= 16 || nz < 0 || nz >= 16) {
                                        int  nsx            = sx + (nx < 0 ? -1 : nx >= 16 ? 1 : 0);
                                        int  nsy            = sy + (ny < 0 ? -1 : ny >= 16 ? 1 : 0);
                                        int  nsz            = sz + (nz < 0 ? -1 : nz >= 16 ? 1 : 0);
                                        long neighborPacked = packSection(nsx, nsy, nsz);
                                        data.setNeedTicking(neighborPacked);
                                    }
                                }
                            } else {
                                data.setNeedTicking(packedSection);//if we have a buffer we can reduce those calls.
                            }
                        } else {
                            data.setNoTicking(packedSection);//same
                        }
                    }
                }
            }
        }


        data.getDynamicData().forEach((key, source) -> {
            BlockPos pos = BlockPos.of(key);//allocation = bad
            int sx = pos.getX() >> 4;
            int sy = pos.getY() >> 4;
            int sz = pos.getZ() >> 4;
            long packedSection = SectionPos.asLong(sx, sy, sz);

            AbstractDataLayer tempLayer    = data.getLayer(packedSection, DataLayerType.TEMPERATURE);
            AbstractDataLayer defaultLayer = data.getLayer(packedSection, DataLayerType.DEFAULT_TEMPERATURE);
            AbstractDataLayer  condLayer    = data.getLayer(packedSection, DataLayerType.CONDUCTION);
            AbstractDataLayer  resLayer     = data.getLayer(packedSection, DataLayerType.RESILIENCE);

            if (tempLayer == null || defaultLayer == null || condLayer == null || resLayer == null) return;

            int lx = pos.getX() & 15;
            int ly = pos.getY() & 15;
            int lz = pos.getZ() & 15;

            short localIdx = index3DTo1D(lx, ly, lz);
            source.addTemperature(source.getTemperature() - tempLayer.getDirect(localIdx));

            data.setNeedTicking(packedSection);
        });
    }
}
