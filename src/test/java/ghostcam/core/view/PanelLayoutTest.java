package ghostcam.core.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.view.PanelLayout.Mark;
import ghostcam.core.view.PanelLayout.MarkKind;
import ghostcam.core.view.PanelLayout.Slot;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PanelLayoutTest {
	private static final int HIGH = 400;
	/** With how many slots Minecraft has them. */
	private static final Map<String, Integer> KINDS = new LinkedHashMap<>();

	static {
		KINDS.put("minecraft:crafting", 10);
		KINDS.put("minecraft:crafter_3x3", 10);
		KINDS.put("minecraft:furnace", 3);
		KINDS.put("minecraft:blast_furnace", 3);
		KINDS.put("minecraft:smoker", 3);
		KINDS.put("minecraft:brewing_stand", 5);
		KINDS.put("minecraft:anvil", 3);
		KINDS.put("minecraft:smithing", 4);
		KINDS.put("minecraft:grindstone", 3);
		KINDS.put("minecraft:cartography_table", 3);
		KINDS.put("minecraft:enchantment", 2);
		KINDS.put("minecraft:stonecutter", 2);
		KINDS.put("minecraft:loom", 4);
		KINDS.put("minecraft:beacon", 1);
		KINDS.put("minecraft:merchant", 3 + 3 * 10);
		KINDS.put("ghostcam:mount", 17);
		KINDS.put("minecraft:generic_9x3", 27);
		KINDS.put("minecraft:generic_9x6", 54);
		KINDS.put("minecraft:generic_3x3", 9);
		KINDS.put("minecraft:hopper", 5);
		KINDS.put("ghostcam:inventory", 41);
		KINDS.put("", 7);
	}

	private static Slot slot(PanelLayout layout, int index) {
		return layout.slots().stream().filter(s -> s.index() == index).findFirst().orElseThrow();
	}

	private static List<Mark> marks(PanelLayout layout, MarkKind kind) {
		return layout.marks().stream().filter(m -> m.kind() == kind).toList();
	}

	@Test
	void craftingIsAGridAndWhatComesOut() {
		for (boolean roomy : new boolean[] {false, true}) {
			var layout = PanelLayout.of("minecraft:crafting", 10, roomy, HIGH);
			Mark arrow = marks(layout, MarkKind.ARROW).getFirst();
			assertTrue(slot(layout, 0).x() >= arrow.x() + arrow.width(), "the result after the arrow");
			assertEquals(slot(layout, 0).y() + slot(layout, 0).size() / 2, arrow.y() + arrow.height() / 2, 1, "level with it");
			assertEquals(slot(layout, 1).y(), slot(layout, 3).y());
			assertEquals(slot(layout, 1).x(), slot(layout, 7).x());
			assertTrue(slot(layout, 2).x() > slot(layout, 1).x() && slot(layout, 4).y() > slot(layout, 1).y() && slot(layout, 9).x() < arrow.x());
		}
	}

	/** Minecraft puts the crafter's result last. */
	@Test
	void crafterIsLikeCrafting() {
		var table = PanelLayout.of("minecraft:crafting", 10, true, HIGH);
		var crafter = PanelLayout.of("minecraft:crafter_3x3", 10, true, HIGH);
		assertEquals(slot(table, 0).x(), slot(crafter, 9).x());
		assertEquals(slot(table, 1).x(), slot(crafter, 0).x());
	}

	@Test
	void furnacesAreAlike() {
		var furnace = PanelLayout.of("minecraft:furnace", 3, true, HIGH);
		assertEquals(furnace, PanelLayout.of("minecraft:blast_furnace", 3, true, HIGH));
		assertEquals(furnace, PanelLayout.of("minecraft:smoker", 3, true, HIGH));
		Mark flame = marks(furnace, MarkKind.FLAME).getFirst();
		assertTrue(slot(furnace, 0).y() < flame.y() && flame.y() < slot(furnace, 1).y(), "the fire between what burns and what cooks");
		assertEquals(0, marks(furnace, MarkKind.ARROW).getFirst().number());
		assertEquals(1, flame.number());
	}

	@Test
	void othersHaveWhatBelongsToThem() {
		var stand = PanelLayout.of("minecraft:brewing_stand", 5, true, HIGH);
		assertEquals(slot(stand, 0).y(), slot(stand, 2).y());
		assertEquals(1, marks(stand, MarkKind.BUBBLES).size());
		assertEquals(1, marks(stand, MarkKind.BREW).size());
		assertEquals(1, marks(stand, MarkKind.FUEL).size());
		var anvil = PanelLayout.of("minecraft:anvil", 3, true, HIGH);
		assertEquals(1, marks(anvil, MarkKind.PLUS).size());
		assertEquals(1, marks(anvil, MarkKind.COST).size());
		assertEquals(List.of(0, 1, 2), marks(PanelLayout.of("minecraft:enchantment", 2, true, HIGH), MarkKind.OFFER).stream().map(Mark::number).toList());
		var beacon = PanelLayout.of("minecraft:beacon", 1, true, HIGH);
		assertEquals(1, marks(beacon, MarkKind.PYRAMID).size());
		assertEquals(List.of(1, 2), marks(beacon, MarkKind.POWER).stream().map(Mark::number).toList());
	}

	@Test
	void everyTradeIsARow() {
		for (boolean roomy : new boolean[] {false, true}) {
			var few = PanelLayout.of("minecraft:merchant", 3 + 3 * 4, roomy, HIGH);
			assertEquals(List.of(0, 1, 2, 3), marks(few, MarkKind.TRADE).stream().map(Mark::number).toList());
			assertEquals(slot(few, 3).x(), slot(few, 12).x(), "one below the other");
			assertEquals(slot(few, 3).y(), slot(few, 5).y(), "price and goods");
			assertTrue(slot(few, 5).x() > slot(few, 4).x() && slot(few, 4).x() > slot(few, 3).x());
			assertTrue(slot(few, 0).y() > slot(few, 14).y(), "what is paid now is below");
			var many = PanelLayout.of("minecraft:merchant", 3 + 3 * 10, roomy, HIGH);
			assertTrue(slot(many, 3 + 3 * 5).x() > slot(many, 5).x(), "the second half beside the first");
			assertTrue(many.height() < 180, "was " + many.height());
			var low = PanelLayout.of("minecraft:merchant", 3 + 3 * 10, roomy, 120);
			assertTrue(low.height() <= 120, "was " + low.height());
			assertTrue(low.slots().stream().anyMatch(s -> s.index() == 2), "still with what is paid now");
		}
		assertEquals(3, PanelLayout.of("minecraft:merchant", 3, true, HIGH).slots().size());
	}

	@Test
	void aMountHasItsChestBeside() {
		var donkey = PanelLayout.of("ghostcam:mount", 17, true, HIGH);
		assertEquals(slot(donkey, 0).x(), slot(donkey, 1).x());
		assertTrue(slot(donkey, 1).y() > slot(donkey, 0).y());
		assertTrue(slot(donkey, 2).x() > slot(donkey, 0).x() + 20);
		assertEquals(slot(donkey, 2).x(), slot(donkey, 7).x(), "five beside each other");
		assertEquals(slot(donkey, 2).x(), slot(donkey, 12).x(), "three rows");
		assertEquals(2, PanelLayout.of("ghostcam:mount", 2, true, HIGH).slots().size());
	}

	@Test
	void theRestIsRows() {
		var chest = PanelLayout.of("minecraft:generic_9x3", 27, true, HIGH);
		assertEquals(slot(chest, 0).y(), slot(chest, 8).y());
		assertEquals(slot(chest, 0).x(), slot(chest, 18).x());
		assertTrue(chest.marks().isEmpty());
		var dispenser = PanelLayout.of("minecraft:generic_3x3", 9, true, HIGH);
		assertEquals(slot(dispenser, 0).x(), slot(dispenser, 6).x());
		var unknown = PanelLayout.of("other:machine", 5, true, HIGH);
		assertEquals(slot(unknown, 0).y(), slot(unknown, 4).y());
		assertTrue(PanelLayout.of("", 0, true, HIGH).slots().isEmpty());
	}

	/** Another version, or a mod that changed it. */
	@Test
	void kindWithOtherSlotsIsRows() {
		assertTrue(PanelLayout.of("minecraft:furnace", 12, true, HIGH).marks().isEmpty());
		assertEquals(12, PanelLayout.of("minecraft:furnace", 12, true, HIGH).slots().size());
		assertEquals(1, PanelLayout.of("minecraft:anvil", 1, true, HIGH).slots().size());
	}

	@Test
	void everythingIsInside() {
		KINDS.forEach((kind, items) -> {
			for (boolean roomy : new boolean[] {false, true}) {
				var layout = PanelLayout.of(kind, items, roomy, HIGH);
				String which = kind + " " + roomy;
				assertEquals(items, layout.slots().size(), which);
				for (Slot a : layout.slots()) {
					assertTrue(a.index() >= 0 && a.index() < items, which);
					assertTrue(a.x() >= PanelLayout.EDGE && a.y() >= PanelLayout.TOP && a.x() + a.size() <= layout.width() - PanelLayout.EDGE && a.y() + a.size() <= layout.height() - PanelLayout.EDGE, which + a);
					for (Slot b : layout.slots()) {
						assertTrue(a == b || a.index() != b.index() && (a.x() + a.size() <= b.x() || b.x() + b.size() <= a.x() || a.y() + a.size() <= b.y() || b.y() + b.size() <= a.y()), which + a + b);
					}
					for (Mark m : layout.marks()) {
						assertTrue(a.x() + a.size() <= m.x() || m.x() + m.width() <= a.x() || a.y() + a.size() <= m.y() || m.y() + m.height() <= a.y(), which + a + m);
					}
				}
				for (Mark m : layout.marks()) {
					assertTrue(m.x() >= PanelLayout.EDGE && m.y() >= PanelLayout.TOP && m.x() + m.width() <= layout.width() - PanelLayout.EDGE && m.y() + m.height() <= layout.height() - PanelLayout.EDGE, which + m);
				}
			}
		});
	}

	/** The offhand is no bigger than the rest, and level with the boots and the hotbar. */
	@Test
	void ownInventoryIsEven() {
		for (int items : new int[] {41, 46}) {
			for (boolean roomy : new boolean[] {false, true}) {
				var layout = PanelLayout.of("ghostcam:inventory", items, roomy, HIGH);
				assertEquals(items, layout.slots().size());
				for (int i = 0; i < 41; i++) {
					assertEquals(roomy ? 20 : 18, slot(layout, i).size(), "slot " + i);
				}
				assertEquals(slot(layout, 0).x(), slot(layout, 3).x(), "armor in a column");
				assertEquals(slot(layout, 3).y(), slot(layout, 4).y(), "boots and offhand");
				assertEquals(slot(layout, 4).y(), slot(layout, 32).y(), "offhand and hotbar");
				assertEquals(slot(layout, 5).x(), slot(layout, 32).x(), "rows above the hotbar");
				assertEquals(slot(layout, 0).y(), slot(layout, 5).y(), "helmet and first row");
				assertTrue(layout.width() <= 263 && layout.height() < 170, "was " + layout.width() + " x " + layout.height());
				assertEquals(items == 46 ? 1 : 0, marks(layout, MarkKind.ARROW).size());
				for (Slot a : layout.slots()) {
					assertTrue(layout.slots().stream().allMatch(b -> a == b || a.x() + a.size() <= b.x() || b.x() + b.size() <= a.x() || a.y() + a.size() <= b.y() || b.y() + b.size() <= a.y()), "overlaps " + a);
				}
			}
		}
	}

	/** On a small window, or with a big scale of the interface. */
	@Test
	void aBigChestFits() {
		var layout = PanelLayout.of("minecraft:generic_9x6", 54, true, 110);
		assertTrue(layout.height() <= 110, "was " + layout.height());
		assertTrue(layout.slots().size() >= 27 && layout.slots().size() < 54, "was " + layout.slots().size());
		assertEquals(0, layout.slots().size() % 9);
	}

	@Test
	void slotsHaveRoomIfTheyShould() {
		var layout = PanelLayout.of("minecraft:crafting", 10, true, HIGH);
		assertEquals(20, slot(layout, 1).size());
		assertEquals(26, slot(layout, 0).size());
		assertEquals(18, slot(PanelLayout.of("minecraft:crafting", 10, false, HIGH), 1).size());
	}
}
