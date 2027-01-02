package com.skydreams.mixin;

import com.skydreams.config.SkydreamsConfig;
import com.skydreams.slayer.SlayerTracker;
import com.skydreams.slayer.TubaTimerTracker;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1. Detects Weird / Weirder Tuba wolf howl sounds even when other mods hide the action bar.
 * 2. Prevents the Vampire Slayer Killer Spring `entity.wither.spawn` spam bug from overloading
 *    and muting Minecraft's sound engine (only active during Vampire T3–T5 Killer Spring).
 */
@Mixin(SoundManager.class)
public class SoundManagerMixin {
    @Unique
    private long skydreams$lastWitherSpawnMs = 0L;

    @Inject(method = "play", at = @At("HEAD"), cancellable = true)
    private void skydreams$throttleKillerSpringWitherSound(
        SoundInstance sound,
        CallbackInfoReturnable<SoundEngine.PlayResult> cir
    ) {
        if (sound == null) return;
        String path = sound.getIdentifier().getPath();
        TubaTimerTracker.INSTANCE.onSoundPlayed(path);

        if (!SkydreamsConfig.INSTANCE.getData().getSlayerVampSpringSoundFix()) return;
        if (!SlayerTracker.INSTANCE.isVampireKillerSpringActive()) return;

        if ("entity.wither.spawn".equals(path)) {
            long now = System.currentTimeMillis();
            if (now - this.skydreams$lastWitherSpawnMs < 450L) {
                cir.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
                return;
            }
            this.skydreams$lastWitherSpawnMs = now;
        }
    }
}
