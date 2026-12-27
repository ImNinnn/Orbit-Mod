package dev.orbit.cosmetic.client.mixin;

import dev.orbit.cosmetic.client.browser.Browser;
import net.minecraft.client.OptionInstance;
//? if >=1.21 {
import net.minecraft.client.gui.screens.options.SoundOptionsScreen;
//?} else
/*import net.minecraft.client.gui.screens.SoundOptionsScreen;*/
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Arrays;

/** The in-game browser's volume, after Minecraft's own in its sound settings (with MCEF installed). */
@Mixin(SoundOptionsScreen.class)
abstract class SoundOptionsScreenMixin {
	@Inject(method = "getAllSoundOptionsExceptMaster()[Lnet/minecraft/client/OptionInstance;", at = @At("RETURN"), cancellable = true)
	private void orbit$addBrowser(CallbackInfoReturnable<OptionInstance<?>[]> cir) {
		if (!Browser.isInstalled()) {
			return;
		}
		OptionInstance<?>[] options = Arrays.copyOf(cir.getReturnValue(), cir.getReturnValue().length + 1);
		options[options.length - 1] = new OptionInstance<>("orbit_cosmetic.browser.volume",
			OptionInstance.cachedConstantTooltip(Component.translatable("orbit_cosmetic.browser.volume.tooltip")),
			(caption, volume) -> volume == 0 ? Component.translatable("options.generic_value", caption, net.minecraft.network.chat.CommonComponents.OPTION_OFF)
				: Component.translatable("options.percent_value", caption, (int) Math.round(volume * 100)),
			OptionInstance.UnitDouble.INSTANCE, (double) Browser.volume(), volume -> Browser.setVolume(volume.floatValue()));
		cir.setReturnValue(options);
	}
}
