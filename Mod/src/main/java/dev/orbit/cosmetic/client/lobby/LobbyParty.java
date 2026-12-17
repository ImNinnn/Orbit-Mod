package dev.orbit.cosmetic.client.lobby;
//? if >=26.1 {

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.anim.Wearer;
import dev.orbit.cosmetic.client.library.EmoteLibrary;
import dev.orbit.cosmetic.common.protocol.AssetId;
import dev.orbit.cosmetic.common.protocol.EmoteSignal;
import dev.orbit.cosmetic.common.protocol.EquippedCosmetic;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/** What the players in the lobby wear and play: the party's as Orbit Cloud tells it, the player's own as it happens. */
final class LobbyParty {
	private static int seq;

	private LobbyParty() {
	}

	static void played(EmoteLibrary.LocalEmote emote) {
		LobbyScene.emote(Minecraft.getInstance().getUser().getProfileId(),
			new Wearer.Emote(emote.asset(), true, ++seq, emote.file().particles(), OrbitClient.get().menuTime(), 0).withTextures(emote.file().textureAnimations()));
	}

	static void dress(UUID player, List<EquippedCosmetic> cosmetics, @Nullable EmoteSignal emote, double age) {
		OrbitClient orbit = OrbitClient.get();
		boolean hidden = orbit.isHidden(player);
		LobbyScene.worn(player, hidden ? List.of() : cosmetics);
		AssetId asset = emote == null || hidden ? null : AssetId.tryParse(emote.sha256());
		Wearer.Emote playing = LobbyScene.emoteOf(player);
		if (asset == null) {
			if (playing != null) {
				LobbyScene.emote(player, null);
			}
		} else if (!LobbyScene.hasPlayed(player, emote.seq())) {
			// The same start is not played again (it may have ended here meanwhile).
			LobbyScene.emote(player, new Wearer.Emote(asset, true, emote.seq(), emote.particles(), orbit.menuTime(), age).withTextures(emote.textures()));
			LobbyScene.played(player, emote.seq());
		}
	}
}
//?}
