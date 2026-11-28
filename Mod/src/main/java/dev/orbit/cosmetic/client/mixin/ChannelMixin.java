package dev.orbit.cosmetic.client.mixin;

import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.SoundBuffer;
import dev.orbit.cosmetic.client.video.GameSound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.ByteBuffer;

/** Tells a recording's sound what happens to the game's sound channels. */
@Mixin(Channel.class)
abstract class ChannelMixin {
	@Shadow
	private AudioStream stream;

	@Unique
	private final GameSound.Mirror orbit$mirror = GameSound.mirror();

	@Inject(method = "play", at = @At("HEAD"))
	private void orbit$play(CallbackInfo ci) {
		orbit$mirror.play();
	}

	@Inject(method = "pause", at = @At("HEAD"))
	private void orbit$pause(CallbackInfo ci) {
		orbit$mirror.pause();
	}

	@Inject(method = "unpause", at = @At("HEAD"))
	private void orbit$unpause(CallbackInfo ci) {
		orbit$mirror.resume();
	}

	@Inject(method = {"stop", "destroy"}, at = @At("HEAD"))
	private void orbit$stop(CallbackInfo ci) {
		orbit$mirror.stop();
	}

	@Inject(method = "setSelfPosition", at = @At("HEAD"))
	private void orbit$place(Vec3 position, CallbackInfo ci) {
		orbit$mirror.place(position.x, position.y, position.z);
	}

	@Inject(method = "setPitch", at = @At("HEAD"))
	private void orbit$pitch(float pitch, CallbackInfo ci) {
		orbit$mirror.pitch(pitch);
	}

	@Inject(method = "setLooping", at = @At("HEAD"))
	private void orbit$looping(boolean looping, CallbackInfo ci) {
		orbit$mirror.looping(looping);
	}

	@Inject(method = "setVolume", at = @At("HEAD"))
	private void orbit$volume(float volume, CallbackInfo ci) {
		orbit$mirror.gain(volume);
	}

	@Inject(method = "disableAttenuation", at = @At("HEAD"))
	private void orbit$noAttenuation(CallbackInfo ci) {
		orbit$mirror.attenuation(0);
	}

	@Inject(method = "linearAttenuation", at = @At("HEAD"))
	private void orbit$attenuation(float maxDistance, CallbackInfo ci) {
		orbit$mirror.attenuation(maxDistance);
	}

	@Inject(method = "setRelative", at = @At("HEAD"))
	private void orbit$relative(boolean relative, CallbackInfo ci) {
		orbit$mirror.relative(relative);
	}

	@Inject(method = "attachStaticBuffer", at = @At("HEAD"))
	private void orbit$attach(SoundBuffer buffer, CallbackInfo ci) {
		orbit$mirror.attach(buffer);
	}

	@Inject(method = "attachBufferStream", at = @At("HEAD"))
	private void orbit$attachStream(AudioStream stream, CallbackInfo ci) {
		orbit$mirror.attachStream();
	}

	@ModifyArg(method = "pumpBuffers", at = @At(value = "INVOKE",
		target = "Lcom/mojang/blaze3d/audio/SoundBuffer;<init>(Ljava/nio/ByteBuffer;Ljavax/sound/sampled/AudioFormat;)V"), index = 0)
	private ByteBuffer orbit$part(ByteBuffer data) {
		if (data != null && stream != null) {
			orbit$mirror.part(data, stream.getFormat());
		}
		return data;
	}
}
