package dev.orbit.cosmetic.client.mixin;

import dev.orbit.cosmetic.client.render.PlayerFrame;
import dev.orbit.cosmetic.client.gfx.PlayerState;
import dev.orbit.cosmetic.client.gfx.PlayerBody;
import dev.orbit.cosmetic.client.render.EmotePoser;
import dev.orbit.cosmetic.client.render.Pivots;
import dev.orbit.cosmetic.common.model.Anchor;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.player.PlayerModel;
//? if >=1.21.2 {
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
//?} else {
/*import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.LivingEntity;
*///?}
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies a playing emote after the game (or a model mod) posed the player, hides the parts cosmetics hide and
 * moves the joints they move.
 * The game poses the model again for every player it draws, so this is right for each of them; model mods such as
 * EMF pose the same model, so their parts are hidden too.
 */
@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin {
	//? if >=1.21.2 {
	/** The game shows the body and limbs again in every pose, but never the head: it is shown here. */
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("HEAD"))
	private void orbit$showHead(AvatarRenderState state, CallbackInfo ci) {
		((PlayerModel) (Object) this).head.visible = true;
		orbit$unshift();
	}

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
	private void orbit$applyEmote(AvatarRenderState state, CallbackInfo ci) {
		PlayerBody model = PlayerBody.of((PlayerModel) (Object) this);
		PlayerFrame frame = PlayerState.of(state).frame();
		if (frame == null) {
			return;
		}
		if (frame.emote != null) {
			EmotePoser.apply(model, frame.emote);
		}
		// Each part's skin layer (hat, jacket, sleeve, trouser leg) is its child, so it goes with it.
		EmotePoser.hide(model, frame.hiddenParts());
		orbit$shift(model, frame.partShifts);
		// The layers drawing items, armor and the elytra read where the Figura pivots are now.
		frame.pivots = Pivots.locate(frame.pieces, model);
	}
	//?} else {
	/*@Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
	private void orbit$unshiftParts(LivingEntity entity, float walkPos, float walkSpeed, float ageInTicks, float headYaw, float headPitch, CallbackInfo ci) {
		orbit$unshift();
	}

	// Before 1.21.2 the model is posed from the player entity, which carries Orbit's state while it is drawn (the
	// player renderer shows every part again for each player).
	@Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
	private void orbit$applyEmote(LivingEntity entity, float walkPos, float walkSpeed, float ageInTicks, float headYaw, float headPitch, CallbackInfo ci) {
		PlayerState state = entity instanceof AbstractClientPlayer player ? PlayerState.of(player) : null;
		PlayerFrame frame = state == null ? null : state.frame();
		if (frame == null) {
			return;
		}
		PlayerBody model = PlayerBody.of((PlayerModel<?>) (Object) this);
		if (frame.emote != null) {
			EmotePoser.apply(model, frame.emote);
		}
		EmotePoser.hide(model, frame.hiddenParts());
		orbit$shift(model, frame.partShifts);
		frame.pivots = Pivots.locate(frame.pieces, model);
	}
	*///?}

	/**
	 * The moves of the player's parts last applied (see PlayerFrame#partShifts): the game does not set every part's
	 * position in each pose, so they are taken back before it poses the model again.
	 */
	@Unique
	private float @Nullable [] orbit$shifted;

	/** Moves the player's hidden parts to where cosmetics put their joints, so they turn there. */
	@Unique
	private void orbit$shift(PlayerBody model, float @Nullable [] shifts) {
		orbit$unshift();
		if (shifts != null) {
			orbit$move(model, shifts, 1);
			orbit$shifted = shifts;
		}
	}

	@Unique
	private void orbit$unshift() {
		if (orbit$shifted != null) {
			orbit$move(PlayerBody.of((HumanoidModel<?>) (Object) this), orbit$shifted, -1);
			orbit$shifted = null;
		}
	}

	@Unique
	private static void orbit$move(PlayerBody model, float[] shifts, float sign) {
		float[] pose = new float[9];
		for (Anchor anchor : Anchor.values()) {
			int o = anchor.ordinal() * 3;
			if (anchor == Anchor.ROOT || shifts[o] == 0 && shifts[o + 1] == 0 && shifts[o + 2] == 0) {
				continue;
			}
			model.transform(anchor, pose);
			pose[0] += sign * shifts[o];
			pose[1] += sign * shifts[o + 1];
			pose[2] += sign * shifts[o + 2];
			model.setTransform(anchor, pose);
		}
	}
}
