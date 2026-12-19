package net.mido.drillmod;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** The bridge looks the Bridge Builder can build. Each needs a few blocks (plus torches). */
public enum BridgeStyle {
	FANCY("Fancy", false, true, Items.BIRCH_PLANKS, Items.BIRCH_LOG, Items.BIRCH_FENCE, Items.STRIPPED_BIRCH_LOG,
			"light wood boards: the floor", "tree trunks: support pillars",
			"thin fences: side railings", "smooth logs: lamp posts"),
	ROYAL("Royal", false, true, Items.STONE_BRICKS, Items.STONE_BRICKS, Items.STONE_BRICK_WALL, Items.MOSSY_STONE_BRICKS,
			"grey bricks: floor + tunnel walls", "same bricks: support pillars",
			"castle walls: side railings", "mossy bricks: decor + lamp posts"),
	ORGANIC("Organic", false, true, Items.COARSE_DIRT, Items.COBBLESTONE, Items.FERN, Items.OAK_LOG,
			"rough dirt: the path", "grey stones: rock pillars",
			"leafy plants: grass tufts", "tree trunks: lamp posts"),
	MESSY("Messy", false, true, Items.DARK_OAK_PLANKS, Items.DARK_OAK_LOG, Items.DARK_OAK_FENCE, Items.SPRUCE_PLANKS,
			"dark boards: the floor", "dark trunks: support pillars",
			"broken railings (random)", "other boards: random patches"),
	FUTURISTIC("Futuristic", false, true, Items.SMOOTH_QUARTZ, Items.QUARTZ_PILLAR, Items.GLASS_PANE, Items.SEA_LANTERN,
			"smooth white quartz: the floor", "quartz pillars: supports",
			"glass panes: clear railings", "sea lanterns: glowing lamp posts"),
	END("End", false, true, Items.END_STONE_BRICKS, Items.PURPUR_PILLAR, Items.END_ROD, Items.PURPUR_BLOCK,
			"end stone bricks: the floor", "purpur pillars: supports",
			"end rods: glowing railings", "purpur blocks: lamp posts"),
	NETHER("Nether", false, true, Items.NETHER_BRICKS, Items.RED_NETHER_BRICKS, Items.NETHER_BRICK_FENCE, Items.CHISELED_NETHER_BRICKS,
			"nether bricks: the floor", "red nether bricks: supports",
			"nether fences: railings", "chiseled bricks: lamp posts"),
	CHERRY("Cherry", false, true, Items.CHERRY_PLANKS, Items.CHERRY_LOG, Items.CHERRY_FENCE, Items.STRIPPED_CHERRY_LOG,
			"pink boards: the floor", "cherry trunks: supports",
			"cherry fences: railings", "smooth pink logs: lamp posts"),
	BAMBOO("Bamboo", false, true, Items.BAMBOO_PLANKS, Items.BAMBOO_BLOCK, Items.BAMBOO_FENCE, Items.STRIPPED_BAMBOO_BLOCK,
			"bamboo boards: the floor", "bamboo blocks: supports",
			"bamboo fences: railings", "smooth bamboo: lamp posts"),
	ANCIENT("Ancient", false, true, Items.DEEPSLATE_BRICKS, Items.POLISHED_DEEPSLATE, Items.DEEPSLATE_BRICK_WALL, Items.CHISELED_DEEPSLATE,
			"dark bricks: the floor", "polished deepslate: supports",
			"dark brick walls: railings", "chiseled deepslate: lamp posts"),
	/** Straight, flat, no climbing and no pillars: a road for boats. Blue ice is the fastest ice and never melts. */
	ICE("Ice bridge", true, false, Items.BLUE_ICE, Items.PACKED_ICE, Items.PACKED_ICE, Items.SEA_LANTERN,
			"blue ice: fastest for boats, never melts", "(not needed: the road floats)",
			"packed ice: side walls (never melts)", "sea lanterns: lamp posts");

	public static final String TORCH_INFO = "lights: lamp posts + dark tunnels";

	private final String label;
	private final boolean straight;
	private final boolean pillars;
	private final Item deck;
	private final Item pillar;
	private final Item rail;
	private final Item accent;
	private final String deckInfo;
	private final String pillarInfo;
	private final String railInfo;
	private final String accentInfo;

	BridgeStyle(String label, boolean straight, boolean pillars, Item deck, Item pillar, Item rail, Item accent,
			String deckInfo, String pillarInfo, String railInfo, String accentInfo) {
		this.label = label;
		this.straight = straight;
		this.pillars = pillars;
		this.deck = deck;
		this.pillar = pillar;
		this.rail = rail;
		this.accent = accent;
		this.deckInfo = deckInfo;
		this.pillarInfo = pillarInfo;
		this.railInfo = railInfo;
		this.accentInfo = accentInfo;
	}

	public String label() { return label; }
	/** Straight styles never climb or follow the water: they dig through whatever is in the way. */
	public boolean straight() { return straight; }
	public boolean pillars() { return pillars; }
	public Item deck() { return deck; }
	public Item pillar() { return pillar; }
	public Item rail() { return rail; }
	public Item accent() { return accent; }

	/** The blocks to show the player (and for the generator to make), in the same order as info(). */
	public Item[] needed() {
		List<Item> list = new ArrayList<>();
		list.add(deck);
		if (pillars) {
			list.add(pillar);
		}
		list.add(rail);
		list.add(accent);
		list.add(Items.TORCH);
		return list.toArray(new Item[0]);
	}

	public String[] info() {
		List<String> list = new ArrayList<>();
		list.add(deckInfo);
		if (pillars) {
			list.add(pillarInfo);
		}
		list.add(railInfo);
		list.add(accentInfo);
		list.add(TORCH_INFO);
		return list.toArray(new String[0]);
	}

	public static BridgeStyle byIndex(int i) {
		BridgeStyle[] all = values();
		return all[Math.floorMod(i, all.length)];
	}
}
