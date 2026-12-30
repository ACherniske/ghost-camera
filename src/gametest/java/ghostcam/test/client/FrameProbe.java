package ghostcam.test.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

/** What the last drawn frame held. Minecraft empties its lists after drawing, so the probe mixins copy them here. */
public final class FrameProbe {
	public record Drawn(EntityType<?> type, Vec3 at) {
	}

	/** Whether an invisible player is drawn as a spectator would see them. */
	public static boolean seeThrough;

	/** A hand in front of the camera, with how far it is lowered (0 to 1) and swung. */
	public record Hand(InteractionHand hand, Item item, float lowered, float swing) {
	}

	/** Filled while the last frame was drawn. */
	public static final List<Hand> hands = new ArrayList<>();
	public static int useTicksLeft;
	/** Whether the map in the main hand has a picture. */
	public static boolean mapKnown;
	/** Fire or water over the whole picture. */
	public static boolean bodyOverlay;
	/** Whether flames were drawn over the picture. */
	public static boolean fireDrawn;
	public static List<Drawn> entities = List.of();
	public static boolean ownBodyDrawn;
	public static boolean handsReady;
	public static boolean outlinesOn;
	/** Whether terrain behind solid blocks is left out. */
	public static boolean smartCull;
	//? if <26 {
	/*public static float fogEnd;
	/^* The numbers for the light, in the order the shader takes them. ^/
	public static final List<Float> light = new ArrayList<>();
	*///?}
	//? if <26.3
	//public static net.minecraft.resources.@org.jspecify.annotations.Nullable Identifier look;
	public static float nausea;
	public static float portal;
	/** The most degrees the picture was turned up or down from the shot in any frame, until set back. */
	public static double mostPitch;
	/** Counted up on every frame that draws it. */
	public static int hotbars;
	public static int vignettes;
	/** The text last drawn above the hotbar. */
	public static String overlayText = "";
	public static int crosshairs;
	public static int effectIcons;
	/** The texts with a backdrop in the last frame, from the first drawn to the last, with their colours. */
	public static final Map<String, Integer> texts = new LinkedHashMap<>();
	/** All texts of the last frame, also those with a backdrop. */
	public static final Set<String> allTexts = new LinkedHashSet<>();
	/** Where each of them begins, from 0 at the left of the window to 1 at the right. Never emptied. */
	public static final Map<String, Double> textAt = new LinkedHashMap<>();
	/** And how far down, in pixels of the screen's scale. */
	public static final Map<String, Double> textY = new LinkedHashMap<>();
	/** The names of all sprites of the last frame. */
	public static final Set<String> sprites = new LinkedHashSet<>();
	/** Where the last of each kind was, from 0 at the left of the window to 1 at the right. Never emptied. */
	public static final Map<String, Double> spriteAt = new LinkedHashMap<>();
	/** The names of all whole textures of the last frame. */
	public static final Set<String> textures = new LinkedHashSet<>();
	/** Where the last map began, in pixels of the screen's scale. */
	public static float mapX;
	public static float mapY;
	/** The names of all sounds handed to the sound system, until emptied. */
	public static final List<String> sounds = new ArrayList<>();
	/** Counted up for every map drawn on the screen, not in the world. */
	public static int maps;
	/** Counted up for every jukebox song handed to the sound system. */
	public static int songs;

	private FrameProbe() {
	}

	static void resetCounts() {
		hotbars = 0;
		vignettes = 0;
		crosshairs = 0;
		effectIcons = 0;
		overlayText = "";
		songs = 0;
	}
}
