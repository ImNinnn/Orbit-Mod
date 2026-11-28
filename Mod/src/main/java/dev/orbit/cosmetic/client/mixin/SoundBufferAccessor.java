package dev.orbit.cosmetic.client.mixin;

import com.mojang.blaze3d.audio.SoundBuffer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import javax.sound.sampled.AudioFormat;
import java.nio.ByteBuffer;

/** A sound's samples (until they are handed to OpenAL), for recordings. */
@Mixin(SoundBuffer.class)
public interface SoundBufferAccessor {
	@Accessor("data")
	@Nullable
	ByteBuffer orbit$data();

	@Accessor("format")
	AudioFormat orbit$format();
}
