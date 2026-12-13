package cz.honzasik.hontun.compat;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;

public final class ParticleAccess {
    private ParticleAccess() {
    }

    public static double x(ClientboundLevelParticlesPacket p) {
        return p.x();
    }

    public static double y(ClientboundLevelParticlesPacket p) {
        return p.y();
    }

    public static double z(ClientboundLevelParticlesPacket p) {
        return p.z();
    }

    public static ParticleOptions particle(ClientboundLevelParticlesPacket p) {
        return p.particle();
    }
}
