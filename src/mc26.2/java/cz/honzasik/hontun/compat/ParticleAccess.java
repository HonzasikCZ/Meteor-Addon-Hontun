package cz.honzasik.hontun.compat;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;

public final class ParticleAccess {
    private ParticleAccess() {
    }

    public static double x(ClientboundLevelParticlesPacket p) {
        return p.getX();
    }

    public static double y(ClientboundLevelParticlesPacket p) {
        return p.getY();
    }

    public static double z(ClientboundLevelParticlesPacket p) {
        return p.getZ();
    }

    public static ParticleOptions particle(ClientboundLevelParticlesPacket p) {
        return p.getParticle();
    }
}
