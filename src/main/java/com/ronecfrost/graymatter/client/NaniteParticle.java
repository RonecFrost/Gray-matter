package com.ronecfrost.graymatter.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/** A cheap shaded cube sprite with a curved flight path and a stationary condensation phase. */
public final class NaniteParticle extends TextureSheetParticle {
    private final double sx, sy, sz, dx, dy, dz;
    private final float phase;
    private NaniteParticle(ClientLevel level, double x, double y, double z,
        double vx, double vy, double vz, SpriteSet sprites) {
        super(level, x, y, z);
        sx = x; sy = y; sz = z; dx = vx * 8; dy = vy * 8; dz = vz * 8;
        phase = random.nextFloat() * Mth.TWO_PI;
        lifetime = 22; hasPhysics = false;
        quadSize = .035f + random.nextFloat() * .025f;
        pickSprite(sprites);
    }
    @Override public void tick() {
        xo = x; yo = y; zo = z;
        if (++age >= lifetime) { remove(); return; }
        float t = Math.min(1f, age / 8f);
        double swirl = Math.sin(t * Math.PI) * .14;
        setPos(sx + dx * t + Math.cos(phase + t * 8) * swirl,
            sy + dy * t + Math.sin(t * Math.PI) * .15,
            sz + dz * t + Math.sin(phase + t * 8) * swirl);
        if (age > 18) alpha = Math.max(0f, (22f - age) / 4f);
    }
    @Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }
    public static final class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        public Provider(SpriteSet sprites) { this.sprites = sprites; }
        @Override public Particle createParticle(SimpleParticleType type, ClientLevel level,
            double x, double y, double z, double vx, double vy, double vz) {
            return new NaniteParticle(level, x, y, z, vx, vy, vz, sprites);
        }
    }
}
