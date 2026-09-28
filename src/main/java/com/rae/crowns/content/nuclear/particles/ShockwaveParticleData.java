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

public record ShockwaveParticleData(double strength) implements ParticleOptions, ICustomParticleDataWithSprite<ShockwaveParticleData> {
    // Codec for serialization and deserialization
    public static final MapCodec<ShockwaveParticleData> CODEC = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
            Codec.DOUBLE.fieldOf("initialT").forGetter(ShockwaveParticleData::strength)
            ).apply(instance, ShockwaveParticleData::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, ShockwaveParticleData> STREAM_CODEC = StreamCodec
            .composite(
                    ByteBufCodecs.DOUBLE, ShockwaveParticleData::strength,
                    ShockwaveParticleData::new
            );

    public ShockwaveParticleData(){
        this(0);
    }

    @Override
    public ParticleType<?> getType() {
        return ParticleTypeInit.SHOCKWAVE.get();
    }

    @Override
    public MapCodec<ShockwaveParticleData> getCodec(ParticleType<ShockwaveParticleData> type) {
        return CODEC;
    }

    @Override
    public StreamCodec<? super RegistryFriendlyByteBuf, ShockwaveParticleData> getStreamCodec() {
        return STREAM_CODEC;
    }

    @Override
    public ParticleEngine.SpriteParticleRegistration<ShockwaveParticleData> getMetaFactory() {
        return ShockwaveParticle.Factory::new;
    }
}