package dev.orbit.cosmetic.client.lobby;
//? if >=26.1 {

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import dev.orbit.cosmetic.client.anim.ParticleSystem;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The lobby's scene as one picture of the GUI (see LobbyRenderer).
 *
 * @param mesh the blocks, or null for none
 * @param players who stands there
 * @param blockEntities chests, signs and the like
 * @param particles the blocks' particles, from the scene's feet; null for none
 * @param emitted the particles of what the players wear, in the captured world's coordinates ({@code originX}... is the
 *                scene's feet)
 * @param size GUI pixels a block
 * @param rotation how the scene is turned for the camera
 * @param down how far under the picture's middle the feet are (GUI pixels)
 * @param wave how far the wave the blocks come and go in has gone (0 to 1; 1 when the menus are not switching)
 * @param bolt a lightning bolt striking, or null
 * @param entities the world's entities (mobs, vehicles, decorations...)
 * @param distance how far the camera is from the feet (GUI pixels): the scene is seen in perspective from there
 */
public record LobbyBatch(int x0, int y0, int x1, int y1, @Nullable LobbyMesh mesh, List<Standing> players, List<Placed> blockEntities,
	@Nullable ParticlesRenderState particles, List<ParticleSystem> emitted, double originX, double originY, double originZ, float size, Quaternionf rotation, float down,
	float wave, @Nullable Struck bolt, List<LobbyCritters.Shown> entities, float distance)
	implements PictureInPictureRenderState {
	/** A player, from the feet of the scene (blocks). */
	record Standing(AvatarRenderState state, float x, float y, float z) {
	}

	/** A lightning bolt, from where it strikes (blocks from the feet of the scene). */
	record Struck(net.minecraft.client.renderer.entity.state.LightningBoltRenderState state, float x, float y, float z) {
	}

	/** A block entity, from the feet of the scene (blocks). */
	record Placed(BlockEntityRenderState state, float x, float y, float z) {
	}

	@Override
	public float scale() {
		return 1;
	}

	@Override
	public @Nullable ScreenRectangle scissorArea() {
		return null;
	}

	@Override
	public @Nullable ScreenRectangle bounds() {
		return new ScreenRectangle(x0, y0, x1 - x0, y1 - y0);
	}
}
//?}
