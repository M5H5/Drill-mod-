package net.mido.drillmod;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** The four bridge looks the Bridge Builder can build. Each needs 4 blocks (plus torches). */
public enum BridgeStyle {
	FANCY("Fancy", Items.BIRCH_PLANKS, Items.BIRCH_LOG, Items.BIRCH_FENCE, Items.STRIPPED_BIRCH_LOG,
			"light wood boards: the floor", "tree trunks: support pillars",
			"thin fences: side railings", "smooth logs: lamp posts"),
	ROYAL("Royal", Items.STONE_BRICKS, Items.STONE_BRICKS, Items.STONE_BRICK_WALL, Items.MOSSY_STONE_BRICKS,
			"grey bricks: floor + tunnel walls", "same bricks: support pillars",
			"castle walls: side railings", "mossy bricks: decor + lamp posts"),
	ORGANIC("Organic", Items.COARSE_DIRT, Items.COBBLESTONE, Items.FERN, Items.OAK_LOG,
			"rough dirt: the path", "grey stones: rock pillars",
			"leafy plants: grass tufts", "tree trunks: lamp posts"),
	MESSY("Messy", Items.DARK_OAK_PLANKS, Items.DARK_OAK_LOG, Items.DARK_OAK_FENCE, Items.SPRUCE_PLANKS,
			"dark boards: the floor", "dark trunks: support pillars",
			"broken railings (random)", "other boards: random patches");

	public static final String TORCH_INFO = "lights: lamp posts + dark tunnels";

	private final String label;
	private final Item deck;
	private final Item pillar;
	private final Item rail;
	private final Item accent;
	private final String[] info;

	BridgeStyle(String label, Item deck, Item pillar, Item rail, Item accent,
			String deckInfo, String pillarInfo, String railInfo, String accentInfo) {
		this.label = label;
		this.deck = deck;
		this.pillar = pillar;
		this.rail = rail;
		this.accent = accent;
		this.info = new String[] {deckInfo, pillarInfo, railInfo, accentInfo, TORCH_INFO};
	}

	public String label() { return label; }
	public Item deck() { return deck; }
	public Item pillar() { return pillar; }
	public Item rail() { return rail; }
	public Item accent() { return accent; }
	public String[] info() { return info; }

	/** The 5 blocks to show the player, in the same order as info(). */
	public Item[] needed() {
		return new Item[] {deck, pillar, rail, accent, Items.TORCH};
	}

	public static BridgeStyle byIndex(int i) {
		BridgeStyle[] all = values();
		return all[Math.floorMod(i, all.length)];
	}
}
