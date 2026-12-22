package dev.orbit.settings.impl;

import com.mojang.blaze3d.platform.NativeImage;
import dev.orbit.settings.impl.mixin.UiImageAccessor;
import net.minecraft.client.Minecraft;
//? if >=26.4 {
/*import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;

import java.util.HashMap;
import java.util.Map;
*///?} else {
import net.minecraft.client.renderer.texture.DynamicTexture;
//?}
import net.minecraft.resources.Identifier;

/** Pictures the library puts on the graphics card itself (what {@link MediaPlayer} plays). Render thread only. */
final class UiTextures {
	//? if >=26.4 {
	/*/^* Since 26.4 a texture is only on the graphics card: the picture is kept beside it, to change it. ^/
	private record Kept(NativeImage image, TextureResources texture) {
	}

	private static final Map<Identifier, Kept> KEPT = new HashMap<>();
	*///?}

	private UiTextures() {
	}

	private static void write(NativeImage image, byte[] rgba) {
		if (rgba.length != image.getWidth() * image.getHeight() * 4) {
			throw new IllegalArgumentException("Wrong size");
		}
		long address = ((UiImageAccessor) (Object) image).orbit_settings_api$pixels();
		org.lwjgl.system.MemoryUtil.memByteBuffer(address, rgba.length).put(rgba);
	}

	/** Makes the texture {@code id} from pixels of 4 bytes each (red, green, blue, alpha), row by row. */
	static void make(Identifier id, int width, int height, byte[] rgba) {
		NativeImage image = new NativeImage(width, height, false);
		write(image, rgba);
		//? if >=26.4 {
		/*TextureResources texture = TextureResources.from2dImage(() -> "Orbit Settings API media", image);
		Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(texture));
		// Made now, not when first drawn: that can be inside a render pass, where uploading is not allowed.
		Minecraft.getInstance().getTextureManager().getTexture(id);
		KEPT.put(id, new Kept(image, texture));
		*///?} else if >=1.21.2 {
		Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "Orbit Settings API media", image));
		//?} else {
		/*Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
		*///?}
	}

	/** Gives a texture made here other pixels, of the same size. */
	static void change(Identifier id, byte[] rgba) {
		//? if >=26.4 {
		/*Kept kept = KEPT.get(id);
		if (kept != null) {
			write(kept.image(), rgba);
			kept.image().writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), kept.texture().texture());
		}
		*///?} else {
		if (Minecraft.getInstance().getTextureManager().getTexture(id) instanceof DynamicTexture texture && texture.getPixels() != null) {
			write(texture.getPixels(), rgba);
			texture.upload();
		}
		//?}
	}

	static void free(Identifier id) {
		Minecraft.getInstance().getTextureManager().release(id);
		//? if >=26.4 {
		/*Kept kept = KEPT.remove(id);
		if (kept != null) {
			kept.texture().close();
			kept.image().close();
		}
		*///?}
	}
}
