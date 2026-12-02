package dev.orbit.cosmetic.client.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.screenshot.ScreenshotToasts;
import dev.orbit.cosmetic.client.video.RecordKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.File;
import java.util.function.Consumer;

/**
 * A saved screenshot shows as Orbit's screenshot notification instead of its name in the chat (the menu's panorama
 * pictures show nothing). The screenshot key
 * also starts (held) and stops recordings.
 */
@Mixin(Screenshot.class)
abstract class ScreenshotMixin {
	//? if >=1.21.2 {
	@Inject(method = "grab(Ljava/io/File;Ljava/lang/String;Lcom/mojang/blaze3d/pipeline/RenderTarget;ILjava/util/function/Consumer;)V", at = @At("HEAD"), cancellable = true)
	private static void orbit$recordKey(File folder, @Nullable String name, RenderTarget target, int downscale, Consumer<Component> callback, CallbackInfo ci) {
	//?} else {
	/*@Inject(method = "grab(Ljava/io/File;Ljava/lang/String;Lcom/mojang/blaze3d/pipeline/RenderTarget;Ljava/util/function/Consumer;)V", at = @At("HEAD"), cancellable = true)
	private static void orbit$recordKey(File folder, @Nullable String name, RenderTarget target, Consumer<Component> callback, CallbackInfo ci) {
	*///?}
		// A name is given for other pictures than the key's (panoramas).
		if (name == null && !RecordKey.pressed()) {
			ci.cancel();
		}
	}

	//? if >=1.21.2 {
	@ModifyVariable(
		method = "grab(Ljava/io/File;Ljava/lang/String;Lcom/mojang/blaze3d/pipeline/RenderTarget;ILjava/util/function/Consumer;)V",
		at = @At("HEAD"),
		argsOnly = true
	)
	//?} else {
	/*// Before 1.21.2 screenshots have no downscale argument.
	@ModifyVariable(
		method = "grab(Ljava/io/File;Ljava/lang/String;Lcom/mojang/blaze3d/pipeline/RenderTarget;Ljava/util/function/Consumer;)V",
		at = @At("HEAD"),
		argsOnly = true
	)
	*///?}
	private static Consumer<Component> orbit$showAsNotification(Consumer<Component> callback) {
		if (dev.orbit.cosmetic.client.gui.MenuPanorama.capturing()) {
			// The menu's panorama pictures are not screenshots: no notification, no message.
			return message -> {
			};
		}
		boolean previews = OrbitClient.get().config().screenshotNotifications;
		return message -> {
			File file = savedFile(message);
			if (file == null) {
				callback.accept(message);
				return;
			}
			// Shown once the key is let go: a press held long enough is a recording instead.
			Minecraft.getInstance().execute(() -> RecordKey.saved(file.toPath(), () -> {
				if (previews) {
					OrbitClient.get().social().addScreenshot();
					ScreenshotToasts.show(file.toPath());
				} else {
					callback.accept(message);
				}
			}));
		};
	}

	/** The file of a "screenshot saved" message (its name links to it), or null for anything else. */
	private static File savedFile(Component message) {
		if (message.getContents() instanceof TranslatableContents contents && contents.getKey().equals("screenshot.success") && contents.getArgs().length > 0
			//? if >=1.21.5 {
			&& contents.getArgs()[0] instanceof Component name && name.getStyle().getClickEvent() instanceof ClickEvent.OpenFile open) {
			return open.file();
		}
			//?} else {
			/*&& contents.getArgs()[0] instanceof Component name && name.getStyle().getClickEvent() != null
			&& name.getStyle().getClickEvent().getAction() == ClickEvent.Action.OPEN_FILE) {
			return new File(name.getStyle().getClickEvent().getValue());
		}
			*///?}
		return null;
	}
}
