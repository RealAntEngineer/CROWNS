package com.rae.crowns.content.nuclear;

import com.rae.crowns.CROWNS;
import com.rae.crowns.config.CROWNSConfigs;
import com.rae.crowns.content.RayTraceUtil;
import com.rae.crowns.content.nuclear.rod.IRodContainerBlockEntity;
import com.rae.crowns.init.misc.TagsInit;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2BooleanOpenHashMap;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@EventBusSubscriber()
public class RayTracingRadiation {

    private static final Map<ServerLevel, RayTracingRadiation> storage = new HashMap<>();

    public Map<BlockPos, IAmRadioactiveSource> radiationSources = new HashMap<>();

    public Map<BlockPos, List<RayCachedContext>> cache = new HashMap<>();

    public static void addSource(ServerLevel level, BlockPos pos, IAmRadioactiveSource source) {
        // getOrDefault never stored the new tracer, so sources were lost.
        RayTracingRadiation tracer = storage.computeIfAbsent(level, l -> new RayTracingRadiation());
        tracer.radiationSources.put(pos, source);
        tracer.cache.remove(pos);
    }

    public static void removeSource(ServerLevel level, BlockPos pos) {
        // getOrDefault never stored the new tracer, so sources were lost.
        RayTracingRadiation tracer = storage.computeIfAbsent(level, l -> new RayTracingRadiation());
        tracer.radiationSources.remove(pos);
        tracer.cache.remove(pos);
    }

    static int tickCounter = 0;
    @SubscribeEvent
    public static void levelTick(LevelTickEvent.Pre event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            double range = CROWNSConfigs.SERVER.nuclear.radiationRange.getF();
            RayTracingRadiation tracer = storage.get(serverLevel);
            if (tracer == null) return;
            ArrayList<BlockPos> toRemove = new ArrayList<>();
            for(BlockPos pos : tracer.radiationSources.keySet()) {

                //clean invalidated cache :

                BlockEntity be = serverLevel.getBlockEntity(pos);
                if (!(be instanceof IAmRadioactiveSource bes && bes.equals(tracer.radiationSources.get(pos)) && !be.isRemoved())) {
                    CROWNS.LOGGER.warn("Unclean radiation source delete, resting cache");
                    toRemove.add(pos);
                    continue;
                }


                List<RayCachedContext> cachedContext = tracer.cache.get(pos);

                if (cachedContext == null || tickCounter % 10 == 0) {
                    //reset the cache every 0.5 seconds. -> had position hash to randomize it
                    cachedContext = RayCachedContext.constructRays(serverLevel, pos, range);
                    tracer.cache.put(pos, cachedContext);
                }

                if (cachedContext.isEmpty()) continue;

                float coef = 1f;///cachedContext.size();
                for (RayCachedContext cxt : cachedContext) {
                    Couple<Float> startFlux = Couple.create(tracer.radiationSources.get(pos).getFastNeutronOutput() * coef, 0f);
                    cxt.send(startFlux);
                }
            }

            for (BlockPos pos : toRemove){
                tracer.radiationSources.remove(pos);
                tracer.cache.remove(pos);
            }

            tickCounter +=1;
        }
    }

    /**
     * One ray, stored as a chain of steps. Each step = "the transfer accumulated through the
     * medium since the previous step" + "every IHaveNeutronImpact found in the cell that ends the step".
     */
    public static final class RayCachedContext {

        /** An impact and the ray cell where it was met (a rod needs the cell to know if it overhangs into it). */
        public record Hit(IHaveNeutronImpact impact, BlockPos pos) {}

        // Static medium transfer (coal, water...) between the previous step and this one.
        // Upper triangular: thermal never turns back into fast.
        //   fastOut = fastIn * fastToFast
        //   slowOut = fastIn * fastToSlow + slowIn * slowToSlow
        private final float fastToFast;
        private final float fastToSlow;
        private final float slowToSlow;

        /** Several impacts can share the same cell (fissile BE + a rod overhanging into it). */
        private final List<Hit> impacts;

        @Nullable
        private RayCachedContext nextStep;

        private RayCachedContext(Transfer transfer, List<Hit> impacts) {
            this.fastToFast = transfer.ff;
            this.fastToSlow = transfer.ft;
            this.slowToSlow = transfer.tt;
            this.impacts = impacts;
        }

        /** Sends the flux along the whole ray. Iterative, so ray length can't blow the stack. */
        public void send(Couple<Float> incomingFlux) {
            Couple<Float> flux = incomingFlux;
            for (RayCachedContext step = this; step != null; step = step.nextStep) {
                float fast = flux.getFirst();
                float slow = flux.getSecond();
                flux = Couple.create(fast * step.fastToFast, fast * step.fastToSlow + slow * step.slowToSlow);

                for (Hit hit : step.impacts) {
                    flux = hit.impact().absorbNeutrons(flux, hit.pos());
                }
            }
        }


        // ------------------------------------------------------------------------------------
        // construction
        // ------------------------------------------------------------------------------------

        /** Builds every ray of the sphere around origin, sharing the lookup caches. Rays that meet nothing are dropped. */
        public static List<RayCachedContext> constructRays(Level level, BlockPos origin, double range) {
            int    steps        = (int) range;
            double rangeInverse = 1 / range;

            List<BlockPos> frontier = RayTraceUtil.getSphereSurface(BlockPos.ZERO, steps, true);
            Caches         caches   = new Caches();
            List<RayCachedContext> rays = new ArrayList<>(frontier.size());
            float initialCoef = 1f/frontier.size();

            for (BlockPos f : frontier) {
                RayCachedContext ray = constructRay(level, origin, f.getX() * rangeInverse,
                        f.getY() * rangeInverse, f.getZ() * rangeInverse, steps, caches, initialCoef);
                if (ray != null) rays.add(ray);
            }
            return rays;
        }

        /**
         * Walks one ray and records, without applying any flux:
         * - the medium transfer between consecutive impacts,
         * - the impacts themselves (as a list per cell).
         *
         * @return the first step of the ray, or null if the ray meets no IHaveNeutronImpact.
         */
        @Nullable
        public static RayCachedContext constructRay(Level level, BlockPos origin, double dx, double dy, double dz,
                                                    int steps, Caches caches, float initialCoef) {
            double cx = origin.getX();
            double cy = origin.getY();
            double cz = origin.getZ();

            BlockPos.MutableBlockPos child    = new BlockPos.MutableBlockPos();
            BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();

            Transfer         transfer = new Transfer();
            transfer.ff *= initialCoef;
            transfer.ft *= initialCoef;
            transfer.tt *= initialCoef;

            RayCachedContext head     = null;
            RayCachedContext tail     = null;
            //first transfer get divided by the surface portion aka the number of blocks on the frontier.

            for (int i = 0; i < steps; i++) {
                cx += dx;
                cy += dy;
                cz += dz;
                child.set(Mth.floor(cx), Mth.floor(cy), Mth.floor(cz));   // net.minecraft.util.Mth
                if (child.equals(origin)) continue;

                if (!level.isLoaded(child)) break; // don't force-load chunks

                BlockState state = level.getBlockState(child);

                // ---------- impacts in this cell ----------
                List<Hit> cellHits = null;

                BlockEntity be = caches.hasBlockEntity(state) ? caches.blockEntity(level, child) : null;
                if (be instanceof IHaveNeutronImpact impact) {
                    cellHits = new ArrayList<>(2);
                    cellHits.add(new Hit(impact, child.immutable()));
                }

                // A rod can hang past its own cell into a neighbor along its axis.
                // Register it here too; the rod decides at send time (offset may change) whether it
                // really occupies this cell.
                if (!(be instanceof IRodContainerBlockEntity)) {
                    for (Direction dir : Direction.values()) {
                        neighbor.setWithOffset(child, dir);
                        if (caches.blockEntity(level, neighbor) instanceof IRodContainerBlockEntity rod
                                && rod.getAxis() == dir.getAxis()) {
                            if (cellHits == null) cellHits = new ArrayList<>(2);
                            cellHits.add(new Hit(rod, child.immutable()));
                        }
                    }
                }

                // ---------- close the step ----------
                // The ray is stored as a singly linked list: head -> step1 -> step2 -> ...
                //   head = first step (what we return, it keeps the whole chain reachable)
                //   tail = last step created so far (only a cursor, so we can append without walking the list)
                if (cellHits != null) {
                    // 1. Build a step. Its constructor COPIES the current transfer values
                    //    (medium crossed since the previous impact), so resetting `transfer` afterwards is safe.
                    RayCachedContext step = new RayCachedContext(transfer, cellHits);

                    // 2. Link it at the end of the chain.
                    if (head == null) {
                        head = step;              // first impact of this ray: it becomes the start of the chain
                    } else {
                        tail.nextStep = step;     // writes into the OLD last step: "you are followed by `step`"
                    }

                    // 3. Move the cursor. This only changes the local variable, the old last step
                    //    keeps its nextStep and stays reachable through head -> ... -> nextStep.
                    tail = step;

                    // 4. Start accumulating the medium for the NEXT step (coal/water after this cell...).
                    transfer.reset();
                }

                // ---------- medium (applies to what comes AFTER this cell's impacts, like the old tracer) ----------
                if (!state.isAir()) {
                    if (TagsInit.CustomBlockTags.COAL_BLOCK.matches(state)) {
                        transfer.moderate(0.7f);
                    } else if (TagsInit.CustomBlockTags.GOLD_BLOCK.matches(state)) {
                        break; // everything past here is stopped
                    }
                }

                FluidState fluid = state.getFluidState();
                if (!fluid.isEmpty() && fluid.is(FluidTags.WATER)) {
                    transfer.moderate(0.5f);
                }
            }

            // whatever medium is left in `transfer` is after the last impact: nobody sees it, drop it.
            return head;
        }

        // ------------------------------------------------------------------------------------
        // helpers
        // ------------------------------------------------------------------------------------

        /** Mutable accumulator for the medium between two impacts. */
        private static final class Transfer {
            float ff = 1f, ft = 0f, tt = 1f;

            void reset() {
                ff = 1f;
                ft = 0f;
                tt = 1f;
            }

            /** fast -> thermal conversion of a fraction m of the fast flux. */
            void moderate(float m) {
                float slowed = ff * m;
                ff -= slowed;
                ft += slowed;
            }

            /** would be used for absorbing media (kept for symmetry with the old code). */
            void absorb(float a) {
                float k = 1f - a;
                ff *= k;
                ft *= k;
                tt *= k;
            }
        }

        /** Lookup caches, shareable across all rays of one source. */
        public static final class Caches {
            private final Long2ObjectOpenHashMap<BlockEntity> beCache          = new Long2ObjectOpenHashMap<>();
            private final Object2BooleanOpenHashMap<Block>    blockHasEntity   = new Object2BooleanOpenHashMap<>();

            boolean hasBlockEntity(BlockState state) {
                return blockHasEntity.computeIfAbsent(state.getBlock(), b -> state.hasBlockEntity());
            }

            @Nullable
            BlockEntity blockEntity(Level level, BlockPos pos) {
                long        key = pos.asLong();
                BlockEntity be  = beCache.get(key);
                if (be == null && !beCache.containsKey(key)) {
                    be = level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
                    beCache.put(key, be);
                }
                return be;
            }
        }
    }
}