package cz.honzasik.hontun.utils;

import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.valueproviders.ConstantFloat;

public final class PackSound extends AbstractSoundInstance {
    private final Sound file;

    public PackSound(Identifier path) {
        super(path, SoundSource.UI, SoundInstance.createUnseededRandom());
        attenuation = SoundInstance.Attenuation.NONE;
        relative = true;
        file = new Sound(path, ConstantFloat.of(1f), ConstantFloat.of(1f), 1, Sound.Type.FILE, true, false, 16);
    }

    @Override
    public WeighedSoundEvents getOrResolve(SoundManager manager) {
        sound = file;
        WeighedSoundEvents events = new WeighedSoundEvents(identifier, null);
        soundEvent = events;
        return events;
    }
}
