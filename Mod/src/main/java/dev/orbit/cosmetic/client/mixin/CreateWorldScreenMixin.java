package dev.orbit.cosmetic.client.mixin;

import com.mojang.datafixers.util.Pair;
import dev.orbit.cosmetic.client.content.WorldDatapacks;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.WorldDataConfiguration;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;
import java.util.function.Consumer;

/** The Content menu's datapacks in every new world (see {@link WorldDatapacks}). */
@Mixin(CreateWorldScreen.class)
abstract class CreateWorldScreenMixin {
	@Shadow
	@Final
	WorldCreationUiState uiState;
	@Shadow
	private @Nullable Path tempDataPackDir;
	/** Done once per screen: the screen opens again after its packs are loaded, and on resizes. */
	@Unique
	private boolean orbit$datapacksAdded;

	@Shadow
	private @Nullable Pair<Path, PackRepository> getDataPackSelectionSettings(WorldDataConfiguration configuration) {
		throw new AssertionError();
	}

	@Shadow
	private void tryApplyNewDataPacks(PackRepository packs, boolean askForExperiments, Consumer<WorldDataConfiguration> onAbort) {
		throw new AssertionError();
	}

	@Inject(method = "init()V", at = @At("TAIL"))
	private void orbit$addDatapacks(CallbackInfo ci) {
		if (orbit$datapacksAdded) {
			return;
		}
		orbit$datapacksAdded = true;
		// Re-creating a world brings that world's packs (its folder exists already): left as they were.
		if (tempDataPackDir != null || WorldDatapacks.enabled().isEmpty()) {
			return;
		}
		Pair<Path, PackRepository> selection = getDataPackSelectionSettings(uiState.getSettings().dataConfiguration());
		if (selection != null && WorldDatapacks.addTo(selection.getFirst(), selection.getSecond())) {
			// As after the Data Packs screen: loaded (a short wait), then back to this screen.
			tryApplyNewDataPacks(selection.getSecond(), true, configuration -> {
			});
		}
	}
}
