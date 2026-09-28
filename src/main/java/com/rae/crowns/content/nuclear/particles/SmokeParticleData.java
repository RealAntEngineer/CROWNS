package com.rae.crowns.content.nuclear.particles;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.rae.crowns.init.client.ParticleTypeInit;
import com.simibubi.create.foundation.particle.ICustomParticleDataWithSprite;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public record SmokeParticleData(double beans) implements ParticleOptions, ICustomParticleDataWithSprite<SmokeParticleData> {
    // Codec for serialization and deserialization
    public static final MapCodec<SmokeParticleData>                             CODEC        = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.DOUBLE.fieldOf("beans").forGetter(SmokeParticleData::beans) // Codec for the initialT
    ).apply(instance, SmokeParticleData::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, SmokeParticleData> STREAM_CODEC = StreamCodec
            .composite(
                    ByteBufCodecs.DOUBLE, SmokeParticleData::beans,
                    SmokeParticleData::new
            );

    public SmokeParticleData(){
        this(0);
    }

    @Override
    public ParticleType<?> getType() {
        return ParticleTypeInit.NUKE_BLAST.get();
    }

    @Override
    public MapCodec<SmokeParticleData> getCodec(ParticleType<SmokeParticleData> type) {
        return CODEC;
    }

    @Override
    public StreamCodec<? super RegistryFriendlyByteBuf, SmokeParticleData> getStreamCodec() {
        return STREAM_CODEC;
    }

    @Override
    public ParticleEngine.SpriteParticleRegistration<SmokeParticleData> getMetaFactory() {
        return SmokeParticle.Factory::new;
    }
}