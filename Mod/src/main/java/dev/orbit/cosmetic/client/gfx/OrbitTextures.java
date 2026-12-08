package dev.orbit.cosmetic.client.gfx;

import net.minecraft.client.Minecraft;
//? if >=26.4 {
/*import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
*///?} else {
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
//?}
//? if >=1.21.2 {
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
//?} else {
/*import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.texture.HttpTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import org.lwjgl.opengl.GL11;

import java.nio.file.Files;
*///?}
//? if >=1.21.9
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * The textures Orbit makes itself: pictures it uploads under its own names (cosmetic textures, screenshots, group
 * pictures, server icons, masked skins), and skins and capes it downloads. Each Minecraft version provides this one
 * class, so the rest of Orbit never meets that version's texture classes.
 * <p>
 * Render thread, except where a method says otherwise.
 */
public final class OrbitTextures {
	//? if >=1.21.9
	private static @Nullable SkinTextureDownloader downloader;

	//? if >=26.4 {
	/*/^*
	 * Since 26.4 a texture is only on the graphics card: Orbit keeps the pictures it uploads (to change them, and to
	 * read them back), with what the card holds for each.
	 ^/
	private record Kept(OrbitImage image, TextureResources texture) {
		void close() {
			texture.close();
			image.close();
		}
	}

	private static final Map<Identifier, Kept> kept = new ConcurrentHashMap<>();
	/^* Copies of the skins the game downloads (see SkinTextureDownloaderMixin), by texture: masks are made from them. ^/
	private static final Map<Identifier, OrbitImage> downloaded = new ConcurrentHashMap<>();

	/^* A skin the game downloaded, as it registers it (any thread): a copy is kept for {@link #pixels}. ^/
	public static void downloaded(Identifier texture, com.mojang.blaze3d.platform.NativeImage pixels) {
		OrbitImage old = downloaded.put(texture, OrbitImage.of(pixels).copy());
		if (old != null) {
			old.close();
		}
	}
	*///?}

	private OrbitTextures() {
	}

	/** Uploads a picture as the texture {@code id} (replacing one of that name). The texture now owns the picture. */
	public static void register(Identifier id, String label, OrbitImage image) {
		//? if >=26.4 {
		/*TextureResources texture = TextureResources.from2dImage(() -> label, image.raw());
		Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(texture));
		// Made now, not when first drawn: that can be inside a render pass, where uploading is not allowed.
		Minecraft.getInstance().getTextureManager().getTexture(id);
		Kept old = kept.put(id, new Kept(image, texture));
		if (old != null) {
			old.close();
		}
		*///?} else if >=1.21.2 {
		Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> label, image.raw()));
		//?} else {
		/*Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image.raw()));
		*///?}
	}

	/**
	 * Copies new pixels into a texture made by {@link #register} and uploads them again (the picture must have the
	 * same size; it stays the caller's). Does nothing when there is no such texture.
	 */
	public static void update(Identifier id, OrbitImage pixels) {
		//? if >=26.4 {
		/*Kept texture = kept.get(id);
		if (texture != null) {
			texture.image().copyFrom(pixels);
			texture.image().raw().writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture.texture().texture());
		}
		*///?} else {
		if (Minecraft.getInstance().getTextureManager().getTexture(id) instanceof DynamicTexture texture && texture.getPixels() != null) {
			texture.getPixels().copyFrom(pixels.raw());
			texture.upload();
		}
		//?}
	}

	/** Frees a texture (and its picture). */
	public static void release(Identifier id) {
		Minecraft.getInstance().getTextureManager().release(id);
		//? if >=26.4 {
		/*Kept texture = kept.remove(id);
		if (texture != null) {
			texture.close();
		}
		*///?}
	}

	/**
	 * A copy of a texture's pixels, to change and upload under another name: textures made in the game (downloaded
	 * skins) keep theirs; the others (the default skins) are read from the resources. Null when it has none.
	 */
	public static @Nullable OrbitImage pixels(Identifier texture) throws IOException {
		Minecraft minecraft = Minecraft.getInstance();
		//? if >=26.4 {
		/*Kept mine = kept.get(texture);
		if (mine != null) {
			return mine.image().copy();
		}
		OrbitImage skin = downloaded.get(texture);
		if (skin != null) {
			return skin.copy();
		}
		*///?} else {
		AbstractTexture loaded = minecraft.getTextureManager().getTexture(texture);
		if (loaded instanceof DynamicTexture dynamic && dynamic.getPixels() != null) {
			return OrbitImage.of(dynamic.getPixels()).copy();
		}
		//?}
		//? if <1.21.2 {
		/*// Before 1.21.2 downloaded skins keep no pixels: they are read back from the graphics card.
		if (loaded instanceof HttpTexture) {
			RenderSystem.bindTexture(loaded.getId());
			int width = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
			int height = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
			if (width <= 1 || height <= 1) {
				return null;
			}
			NativeImage image = new NativeImage(width, height, false);
			image.downloadTexture(0, false);
			return OrbitImage.of(image);
		}
		*///?}
		Optional<Resource> resource = minecraft.getResourceManager().getResource(texture);
		if (resource.isEmpty()) {
			return null;
		}
		try (InputStream in = resource.get().open()) {
			return OrbitImage.read(in);
		}
	}

	/**
	 * Downloads a skin or cape (or reads {@code localCopy} if it is there already, saving it there otherwise) and
	 * registers it as {@code id}; the future gives {@code id} once it is ready. {@code url} may be a {@code file:}
	 * URL. A skin ({@code skin} true) in the old 64 by 32 layout is converted, as Minecraft does for players.
	 */
	public static CompletableFuture<Identifier> downloadSkin(Identifier id, Path localCopy, String url, boolean skin) {
		//? if >=1.21.9 {
		if (downloader == null) {
			Minecraft minecraft = Minecraft.getInstance();
			downloader = new SkinTextureDownloader(minecraft.getProxy(), minecraft.getTextureManager(), minecraft);
		}
		return downloader.downloadAndRegisterSkin(id, localCopy, url, skin).thenApply(ClientAsset.Texture::texturePath);
		//?} else if >=1.21.2 {
		/*// Before 1.21.9 the downloader is static and gives the texture's name itself.
		return SkinTextureDownloader.downloadAndRegisterSkin(id, localCopy, url, skin);
		*///?} else {
		/*// Before 1.21.2 the game's skin textures download themselves (only over HTTP: a file is copied to where the
		// texture reads its local copy).
		CompletableFuture<Identifier> ready = new CompletableFuture<>();
		if (url.startsWith("file:") && !Files.isRegularFile(localCopy)) {
			try {
				Files.createDirectories(localCopy.getParent());
				Files.copy(Path.of(java.net.URI.create(url)), localCopy);
			} catch (IOException | RuntimeException e) {
				return CompletableFuture.failedFuture(e);
			}
		}
		Minecraft.getInstance().getTextureManager().register(id, new HttpTexture(localCopy.toFile(), url, DefaultPlayerSkin.getDefaultTexture(), skin, () -> ready.complete(id)));
		return ready;
		*///?}
	}
}
