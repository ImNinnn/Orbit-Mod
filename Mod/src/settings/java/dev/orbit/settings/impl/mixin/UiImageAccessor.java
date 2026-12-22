package dev.orbit.settings.impl.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where a picture's pixels are in memory, to copy a whole video frame at once. */
@Mixin(NativeImage.class)
public interface UiImageAccessor {
	@Accessor("pixels")
	long orbit_settings_api$pixels();
}
