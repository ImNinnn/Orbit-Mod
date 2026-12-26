package dev.orbit.cosmetic.client.map;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.settings.gfx.OrbitGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/** The entities the game sees around, as dots on the map: players white, mobs yellow, items red, the rest purple. */
final class MapEntities {
	/** Where a place of the world is on the map being drawn. */
	interface Place {
		/** x and y on the screen, or null when that is not on it. */
		double @Nullable [] at(double x, double z);
	}

	private static final int MOST = 500;
	/** In a cave: those this far over or under the player are on another floor. */
	private static final int FLOOR = 16;

	private MapEntities() {
	}

	/** Its colour, or 0 when that kind is not shown. */
	private static int color(Entity entity, ClientConfig config) {
		if (entity instanceof Player) {
			return config.mapPlayers ? 0xFFFFFFFF : 0;
		}
		if (entity instanceof Mob) {
			return config.mapMobs ? 0xFFFFD83D : 0;
		}
		if (entity instanceof ItemEntity) {
			return config.mapItems ? 0xFFFF3B3B : 0;
		}
		return config.mapOthers ? 0xFFB45CFF : 0;
	}

	/** Draws them; the one under the pointer (if it is on the map), or null. */
	static @Nullable Entity draw(OrbitGraphics graphics, Place place, float partialTick, double mouseX, double mouseY) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer self = minecraft.player;
		if (self == null || minecraft.level == null || !MapRules.entities()) {
			return null;
		}
		ClientConfig config = OrbitClient.get().config();
		boolean cave = WorldMap.showsCave();
		Integer chosen = WorldMap.chosenY();
		double floor = chosen == null ? self.getY() : chosen - FLOOR;
		double range = config.mapEntityRange >= ClientConfig.MAP_ENTITY_RANGE_MOST ? Double.MAX_VALUE : (double) config.mapEntityRange * config.mapEntityRange;
		Entity under = null;
		int drawn = 0;
		for (Entity entity : minecraft.level.entitiesForRendering()) {
			int color = entity == self ? 0 : color(entity, config);
			if (color == 0 || entity.isInvisibleTo(self) || cave && Math.abs(entity.getY() - floor) > FLOOR || entity.distanceToSqr(self) > range) {
				continue;
			}
			double[] at = place.at(entity.xo + (entity.getX() - entity.xo) * partialTick, entity.zo + (entity.getZ() - entity.zo) * partialTick);
			if (at == null) {
				continue;
			}
			graphics.push();
			graphics.translate((float) at[0], (float) at[1]);
			graphics.scale(0.5F, 0.5F);
			MapArt.dot(graphics, color, entity instanceof Player);
			graphics.pop();
			if (Math.abs(at[0] - mouseX) <= 4 && Math.abs(at[1] - mouseY) <= 4) {
				under = entity;
			}
			if (++drawn >= MOST) {
				break;
			}
		}
		return under;
	}
}
