package dev.orbit.cosmetic.common.protocol;

import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.cosmetic.common.anim.AnimationSettings;
import dev.orbit.cosmetic.common.anim.ParticleSettings;
import dev.orbit.cosmetic.common.anim.AnimationTrigger;
import dev.orbit.cosmetic.common.anim.AxisDrive;
import dev.orbit.cosmetic.common.anim.LoopMode;
import dev.orbit.cosmetic.common.anim.PhysicsLink;
import dev.orbit.cosmetic.common.anim.PhysicsSource;
import dev.orbit.cosmetic.common.anim.TextureAnimation;
import dev.orbit.cosmetic.common.armor.ArmorPart;
import dev.orbit.cosmetic.common.armor.ArmorSlot;
import dev.orbit.cosmetic.common.model.ArmsPart;
import dev.orbit.cosmetic.common.model.TextureStyles;

import java.util.ArrayList;
import java.util.List;

/**
 * Binary encoding of a player's worn cosmetics, as published to Orbit Cloud (base64 in the presence's
 * {@code equip} field): {@code [0x02][count: u8][cosmetic...]}, big-endian; each cosmetic ends with its style
 * (u8), the player's own parts it hides (u8, bits of the anchor ordinals, 0 for none), its
 * particle emitters (see {@link ParticleCodec}) and its animated textures ({@code [count: u8]} then texture (u8),
 * frame width and height (u16 each) and ticks per frame (u8) for each), then extension blocks
 * ({@code [tag: u8][length: u16][bytes]}, closed by tag 0). A reader skips the blocks it does not know, so later
 * versions add data without a new format. Blocks: 1, armor parts ({@code [count: u8]} then group (u16), slot (u8)
 * and flags (u8: 1 hides Minecraft's own piece) for each; see {@link ArmorPart}); 2, the cosmetic's scale of the
 * player's look ({@code [hundredths: u16]}, only when not 1); 3, the movement parts that bend away from blocks
 * ({@code [count: u8]} then group (u16) and the most they bend, in degrees (u8), for each; see
 * {@link PhysicsLink#avoidBlocks}); 4, the movement parts that move the groups inside them too ({@code [count: u8]} then
 * group (u16), how (u8: 1 shared out, 2 each as much) and the delay down the chain in ticks (u8) for each; see
 * {@link PhysicsLink#inside}); 5, the ragdoll movement parts ({@code [count: u8]} then group (u16), stiffness and
 * damping (u8 each, hundredths; damping in hundredths of its most, 3) and gravity (u8, hundredths, up to 2) for each; see
 * {@link PhysicsLink.Ragdoll}).
 * Ragdolls are a block of their own so that versions without them read the part as a stiff one. 6, the armor parts
 * that are single elements (as block 1, with the element's index in the model instead of the group's; versions
 * without it draw those elements as usual). 7, conditions ({@code [count: u8]} then for each: what (u8: 0 a movement
 * part, 1 an emitter), its group (u16) or emitter index (u16), the mode (u8) and the actions (u16 bits); see
 * {@link dev.orbit.cosmetic.common.anim.ActionCondition}; versions without it move and spawn always).
 *
 * <p>Orbit Cloud stores it as sent and only reads the asset IDs, so every client decodes and validates what other
 * players publish with {@link #decode}.
 */
public final class EquipCodec {
	/**
	 * Version of this encoding, published next to it. Clients only show cosmetics published in their own format.
	 * 2: EZAnims triggers (AnimationTrigger's ordinals were renumbered), 16 physics links.
	 */
	public static final int FORMAT = 2;
	/** Hard cap on cosmetics per player. */
	public static final int MAX_EQUIPPED = 16;
	public static final int MAX_ANIMATIONS = 128;
	public static final int MAX_PHYSICS_LINKS = 32;
	public static final int MAX_NAME_CHARS = 64;
	/** Far above what MAX_EQUIPPED cosmetics with every setting encode to. */
	public static final int MAX_BYTES = 64000;

	private static final int TAG = 0x02;
	/** Closes a cosmetic's extension blocks. */
	private static final int END_OF_EXTENSIONS = 0;
	/** Extension blocks a cosmetic may carry; far more than any version writes. */
	private static final int MAX_EXTENSIONS = 32;
	private static final int ARMOR = 1;
	private static final int SCALE = 2;
	private static final int AVOID_BLOCKS = 3;
	private static final int INSIDE = 4;
	private static final int RAGDOLL = 5;
	private static final int ELEMENT_ARMOR = 6;
	private static final int WHEN = 7;
	private static final int CAPE = 8;
	private static final int ARMS = 9;

	private EquipCodec() {
	}

	public static byte[] encode(List<EquippedCosmetic> cosmetics) {
		ByteWriter out = new ByteWriter(64);
		out.writeByte(TAG);
		int count = Math.min(cosmetics.size(), MAX_EQUIPPED);
		out.writeByte(count);
		for (int i = 0; i < count; i++) {
			EquippedCosmetic cosmetic = cosmetics.get(i);
			out.writeFixed(cosmetic.asset().bytes());
			out.writeString(cosmetic.name(), MAX_NAME_CHARS);
			int animations = Math.min(cosmetic.animations().size(), MAX_ANIMATIONS);
			out.writeByte(animations);
			for (int a = 0; a < animations; a++) {
				AnimationSettings settings = cosmetic.animations().get(a);
				out.writeByte(settings.trigger().ordinal());
				out.writeByte(settings.loop().ordinal());
				out.writeShort(Math.round(settings.speed() * 100));
				out.writeByte(settings.priority());
				out.writeBoolean(settings.interrupt());
				out.writeShort(Math.round(settings.minWait() * 10));
				out.writeShort(Math.round(settings.maxWait() * 10));
			}
			int links = Math.min(cosmetic.physics().size(), MAX_PHYSICS_LINKS);
			out.writeByte(links);
			for (int l = 0; l < links; l++) {
				PhysicsLink link = cosmetic.physics().get(l);
				out.writeShort(link.bone());
				for (AxisDrive drive : link.axes()) {
					out.writeByte(drive.source().ordinal());
					out.writeInt(Float.floatToIntBits(drive.strength()));
					out.writeInt(Float.floatToIntBits(drive.min()));
					out.writeInt(Float.floatToIntBits(drive.max()));
					out.writeInt(Float.floatToIntBits(drive.resistance()));
				}
			}
			out.writeByte(Clamp.clamp(cosmetic.style(), 0, TextureStyles.MAX - 1));
			out.writeByte(cosmetic.replaces());
			ParticleCodec.write(out, cosmetic.particles());
			ParticleCodec.writeTextures(out, cosmetic.textures());
			List<ArmorPart> allArmor = cosmetic.armor().subList(0, Math.min(cosmetic.armor().size(), ArmorPart.MAX_PER_COSMETIC));
			for (int block : new int[] {ARMOR, ELEMENT_ARMOR}) {
				List<ArmorPart> armor = allArmor.stream().filter(part -> (part.element() >= 0) == (block == ELEMENT_ARMOR)).toList();
				if (armor.isEmpty()) {
					continue;
				}
				out.writeByte(block);
				out.writeShort(1 + armor.size() * 4);
				out.writeByte(armor.size());
				for (ArmorPart part : armor) {
					out.writeShort(block == ELEMENT_ARMOR ? part.element() : part.bone());
					out.writeByte(part.slot().ordinal());
					out.writeByte(part.hideVanilla() ? 1 : 0);
				}
			}
			List<PhysicsLink> avoiding = cosmetic.physics().subList(0, links).stream().filter(link -> link.avoidBlocks() > 0).toList();
			if (!avoiding.isEmpty()) {
				out.writeByte(AVOID_BLOCKS);
				out.writeShort(1 + avoiding.size() * 3);
				out.writeByte(avoiding.size());
				for (PhysicsLink link : avoiding) {
					out.writeShort(link.bone());
					out.writeByte(link.avoidBlocks());
				}
			}
			List<PhysicsLink> inside = cosmetic.physics().subList(0, links).stream()
				.filter(link -> link.inside() == PhysicsLink.Inside.SPLIT || link.inside() == PhysicsLink.Inside.EACH).toList();
			if (!inside.isEmpty()) {
				out.writeByte(INSIDE);
				out.writeShort(1 + inside.size() * 4);
				out.writeByte(inside.size());
				for (PhysicsLink link : inside) {
					out.writeShort(link.bone());
					out.writeByte(link.inside().ordinal());
					out.writeByte(link.followDelay());
				}
			}
			List<PhysicsLink> ragdolls = cosmetic.physics().subList(0, links).stream().filter(link -> link.inside() == PhysicsLink.Inside.RAGDOLL).toList();
			if (!ragdolls.isEmpty()) {
				out.writeByte(RAGDOLL);
				out.writeShort(1 + ragdolls.size() * 5);
				out.writeByte(ragdolls.size());
				for (PhysicsLink link : ragdolls) {
					out.writeShort(link.bone());
					out.writeByte(Math.round(link.ragdoll().stiffness() * 100));
					// Hundredths of the most damping, so the byte stays within 0 to 100 as older versions check.
					out.writeByte(Math.round(link.ragdoll().damping() / PhysicsLink.Ragdoll.MAX_DAMPING * 100));
					out.writeByte(Math.round(link.ragdoll().gravity() * 100));
				}
			}
			List<int[]> conditions = new ArrayList<>();
			for (PhysicsLink link : cosmetic.physics().subList(0, links)) {
				if (!link.when().isAlways()) {
					conditions.add(new int[] {0, link.bone(), link.when().mode().ordinal(), link.when().actions()});
				}
			}
			for (int p = 0; p < Math.min(cosmetic.particles().size(), ParticleSettings.MAX_EMITTERS); p++) {
				dev.orbit.cosmetic.common.anim.ActionCondition when = cosmetic.particles().get(p).when();
				if (!when.isAlways()) {
					conditions.add(new int[] {1, p, when.mode().ordinal(), when.actions()});
				}
			}
			if (!conditions.isEmpty()) {
				out.writeByte(WHEN);
				out.writeShort(1 + conditions.size() * 6);
				out.writeByte(conditions.size());
				for (int[] c : conditions) {
					out.writeByte(c[0]);
					out.writeShort(c[1]);
					out.writeByte(c[2]);
					out.writeShort(c[3]);
				}
			}
			int scale = Math.round(cosmetic.scale() * 100);
			if (scale != 100) {
				out.writeByte(SCALE);
				out.writeShort(2);
				out.writeShort(scale);
			}
			int cape = Math.round(cosmetic.cape() * 100);
			if (cape != 100) {
				out.writeByte(CAPE);
				out.writeShort(1);
				out.writeByte(cape);
			}
			List<ArmsPart> arms = cosmetic.arms().subList(0, Math.min(cosmetic.arms().size(), ArmsPart.MAX_PER_COSMETIC));
			if (!arms.isEmpty()) {
				out.writeByte(ARMS);
				out.writeShort(1 + arms.size() * 3);
				out.writeByte(arms.size());
				for (ArmsPart part : arms) {
					out.writeShort(part.unit());
					out.writeByte(part.slim() ? 1 : 0);
				}
			}
			out.writeByte(END_OF_EXTENSIONS);
		}
		return out.toByteArray();
	}

	/** Decodes data published by another player. Anything malformed throws {@link ProtocolException}. */
	public static List<EquippedCosmetic> decode(byte[] payload) throws ProtocolException {
		if (payload.length == 0 || payload.length > MAX_BYTES) {
			throw new ProtocolException("Bad equip size " + payload.length);
		}
		ByteReader in = new ByteReader(payload);
		if (in.readUnsignedByte() != TAG) {
			throw new ProtocolException("Not an equip list");
		}
		int count = in.readUnsignedByte();
		if (count > MAX_EQUIPPED) {
			throw new ProtocolException("Too many cosmetics");
		}
		List<EquippedCosmetic> result = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			AssetId asset = AssetId.fromBytes(in.readFixed(32));
			String name = in.readString(MAX_NAME_CHARS);
			int animations = in.readUnsignedByte();
			if (animations > MAX_ANIMATIONS) {
				throw new ProtocolException("Too many animations");
			}
			List<AnimationSettings> settings = new ArrayList<>(animations);
			for (int a = 0; a < animations; a++) {
				int trigger = in.readUnsignedByte();
				int loop = in.readUnsignedByte();
				int speed = in.readUnsignedShort();
				int priority = in.readUnsignedByte();
				boolean interrupt = in.readBoolean();
				int minWait = in.readUnsignedShort();
				int maxWait = in.readUnsignedShort();
				if (trigger >= AnimationTrigger.count() || loop >= LoopMode.values().length) {
					throw new ProtocolException("Unknown animation setting");
				}
				settings.add(new AnimationSettings(AnimationTrigger.byOrdinal(trigger), LoopMode.byOrdinal(loop), speed / 100f, priority, interrupt,
					minWait / 10f, maxWait / 10f));
			}
			int links = in.readUnsignedByte();
			if (links > MAX_PHYSICS_LINKS) {
				throw new ProtocolException("Too many physics links");
			}
			List<PhysicsLink> physics = new ArrayList<>(links);
			for (int l = 0; l < links; l++) {
				int bone = in.readUnsignedShort();
				List<AxisDrive> axes = new ArrayList<>(PhysicsLink.AXES);
				for (int a = 0; a < PhysicsLink.AXES; a++) {
					int source = in.readUnsignedByte();
					if (source >= PhysicsSource.values().length) {
						throw new ProtocolException("Unknown physics source");
					}
					axes.add(new AxisDrive(PhysicsSource.byOrdinal(source), Float.intBitsToFloat(in.readInt()), Float.intBitsToFloat(in.readInt()), Float.intBitsToFloat(in.readInt()),
						Float.intBitsToFloat(in.readInt())));
				}
				physics.add(new PhysicsLink(bone, axes));
			}
			int style = in.readUnsignedByte();
			if (style >= TextureStyles.MAX) {
				throw new ProtocolException("Unknown style");
			}
			int replaces = in.readUnsignedByte();
			if ((replaces & ~dev.orbit.cosmetic.common.model.BodyParts.all()) != 0) {
				throw new ProtocolException("Unknown hidden parts");
			}
			List<ParticleSettings> particles = ParticleCodec.read(in);
			List<TextureAnimation> animated = ParticleCodec.readTextures(in);
			List<ArmorPart> armor = List.of();
			float scale = 1;
			float cape = 1;
			List<ArmsPart> arms = new ArrayList<>();
			for (int blocks = 0; ; blocks++) {
				int tag = in.readUnsignedByte();
				if (tag == END_OF_EXTENSIONS) {
					break;
				}
				if (blocks >= MAX_EXTENSIONS) {
					throw new ProtocolException("Too many extension blocks");
				}
				int length = in.readUnsignedShort();
				if (tag == ARMOR) {
					armor = concat(armor, readArmor(in, length, false));
				} else if (tag == ELEMENT_ARMOR) {
					armor = concat(armor, readArmor(in, length, true));
				} else if (tag == SCALE) {
					if (length != 2) {
						throw new ProtocolException("Bad scale");
					}
					scale = in.readUnsignedShort() / 100F;
				} else if (tag == CAPE) {
					int percent = in.readUnsignedByte();
					if (length != 1 || percent > 100) {
						throw new ProtocolException("Bad cape movement");
					}
					cape = percent / 100F;
				} else if (tag == ARMS) {
					int parts = in.readUnsignedByte();
					if (parts + arms.size() > ArmsPart.MAX_PER_COSMETIC || length != 1 + parts * 3) {
						throw new ProtocolException("Bad arm parts");
					}
					for (int p = 0; p < parts; p++) {
						int unit = in.readUnsignedShort();
						arms.add(new ArmsPart(unit, in.readBoolean()));
					}
				} else if (tag == AVOID_BLOCKS) {
					physics = readAvoidBlocks(in, length, physics);
				} else if (tag == INSIDE) {
					physics = readInside(in, length, physics);
				} else if (tag == RAGDOLL) {
					physics = readRagdolls(in, length, physics);
				} else if (tag == WHEN) {
					int conditions = in.readUnsignedByte();
					if (conditions > MAX_PHYSICS_LINKS + ParticleSettings.MAX_EMITTERS || length != 1 + conditions * 6) {
						throw new ProtocolException("Bad conditions");
					}
					physics = new ArrayList<>(physics);
					particles = new ArrayList<>(particles);
					for (int c = 0; c < conditions; c++) {
						int what = in.readUnsignedByte();
						int index = in.readUnsignedShort();
						int mode = in.readUnsignedByte();
						int actions = in.readUnsignedShort();
						if (what > 1 || mode >= dev.orbit.cosmetic.common.anim.ActionCondition.Mode.values().length) {
							throw new ProtocolException("Bad condition");
						}
						dev.orbit.cosmetic.common.anim.ActionCondition when =
							new dev.orbit.cosmetic.common.anim.ActionCondition(dev.orbit.cosmetic.common.anim.ActionCondition.Mode.values()[mode], actions);
						if (what == 0) {
							for (int l = 0; l < physics.size(); l++) {
								if (physics.get(l).bone() == index) {
									physics.set(l, physics.get(l).withWhen(when));
								}
							}
						} else if (index < particles.size()) {
							particles.set(index, particles.get(index).withWhen(when));
						}
					}
				} else {
					// Skipped, as from a newer version.
					in.readFixed(length);
				}
			}
			result.add(new EquippedCosmetic(asset, name, settings, physics, style, particles, replaces, animated, armor, scale, cape, arms));
		}
		in.expectEnd();
		return result;
	}

	/** The movement parts with the ones in an avoid-blocks block set to bend away from blocks. */
	private static List<PhysicsLink> readAvoidBlocks(ByteReader in, int length, List<PhysicsLink> physics) throws ProtocolException {
		int count = in.readUnsignedByte();
		if (count > MAX_PHYSICS_LINKS || length != 1 + count * 3) {
			throw new ProtocolException("Bad avoid-blocks parts");
		}
		List<PhysicsLink> result = new ArrayList<>(physics);
		for (int i = 0; i < count; i++) {
			int bone = in.readUnsignedShort();
			int degrees = in.readUnsignedByte();
			for (int l = 0; l < result.size(); l++) {
				if (result.get(l).bone() == bone) {
					result.set(l, result.get(l).withAvoidBlocks(degrees));
				}
			}
		}
		return result;
	}

	/** The movement parts with the ones in an inside block set to move the groups inside them. */
	private static List<PhysicsLink> readInside(ByteReader in, int length, List<PhysicsLink> physics) throws ProtocolException {
		int count = in.readUnsignedByte();
		if (count > MAX_PHYSICS_LINKS || length != 1 + count * 4) {
			throw new ProtocolException("Bad inside parts");
		}
		List<PhysicsLink> result = new ArrayList<>(physics);
		for (int i = 0; i < count; i++) {
			int bone = in.readUnsignedShort();
			int mode = in.readUnsignedByte();
			int delay = in.readUnsignedByte();
			if (mode < 1 || mode > PhysicsLink.Inside.EACH.ordinal() || delay > PhysicsLink.MAX_FOLLOW_DELAY) {
				throw new ProtocolException("Bad inside part");
			}
			for (int l = 0; l < result.size(); l++) {
				if (result.get(l).bone() == bone) {
					result.set(l, result.get(l).withInside(PhysicsLink.Inside.values()[mode], delay));
				}
			}
		}
		return result;
	}

	/** The movement parts with the ones in a ragdoll block made ragdolls. */
	private static List<PhysicsLink> readRagdolls(ByteReader in, int length, List<PhysicsLink> physics) throws ProtocolException {
		int count = in.readUnsignedByte();
		if (count > MAX_PHYSICS_LINKS || length != 1 + count * 5) {
			throw new ProtocolException("Bad ragdoll parts");
		}
		List<PhysicsLink> result = new ArrayList<>(physics);
		for (int i = 0; i < count; i++) {
			int bone = in.readUnsignedShort();
			int stiffness = in.readUnsignedByte();
			int damping = in.readUnsignedByte();
			int gravity = in.readUnsignedByte();
			if (stiffness > 100 || damping > 100 || gravity > PhysicsLink.Ragdoll.MAX_GRAVITY * 100) {
				throw new ProtocolException("Bad ragdoll part");
			}
			for (int l = 0; l < result.size(); l++) {
				if (result.get(l).bone() == bone) {
					result.set(l, result.get(l).withRagdoll(new PhysicsLink.Ragdoll(stiffness / 100F, gravity / 100F, damping / 100F * PhysicsLink.Ragdoll.MAX_DAMPING)));
				}
			}
		}
		return result;
	}

	private static List<ArmorPart> concat(List<ArmorPart> a, List<ArmorPart> b) throws ProtocolException {
		if (a.size() + b.size() > ArmorPart.MAX_PER_COSMETIC) {
			throw new ProtocolException("Too many armor parts");
		}
		List<ArmorPart> result = new ArrayList<>(a);
		result.addAll(b);
		return result;
	}

	/**
	 * Armor parts; for elements, the group is not known here (-1): {@link ArmorPart#bone} is filled in from the model
	 * where it is drawn (see ArmorDress).
	 */
	private static List<ArmorPart> readArmor(ByteReader in, int length, boolean elements) throws ProtocolException {
		int count = in.readUnsignedByte();
		if (count > ArmorPart.MAX_PER_COSMETIC || length != 1 + count * 4) {
			throw new ProtocolException("Bad armor parts");
		}
		List<ArmorPart> parts = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			int bone = in.readUnsignedShort();
			int slot = in.readUnsignedByte();
			int flags = in.readUnsignedByte();
			if (slot >= ArmorSlot.count() || (flags & ~1) != 0) {
				throw new ProtocolException("Bad armor part");
			}
			parts.add(elements ? new ArmorPart(-1, ArmorSlot.byOrdinal(slot), (flags & 1) != 0, bone) : new ArmorPart(bone, ArmorSlot.byOrdinal(slot), (flags & 1) != 0));
		}
		return parts;
	}
}
