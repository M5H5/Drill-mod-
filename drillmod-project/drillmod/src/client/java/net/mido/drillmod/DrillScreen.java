package net.mido.drillmod;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;

public class DrillScreen extends AbstractContainerScreen<DrillMenu> {
	private static final Identifier TEXTURE = Identifier.withDefaultNamespace("textures/gui/container/generic_54.png");
	private static final String[] DIRECTION_NAMES = {"North", "East", "South", "West", "Up", "Down"};

	private final int rows;
	private Button startButton;
	private Button statusButton;
	private Button botButton;
	private Button widthButton;
	private Button limitButton;
	private Button junkButton;
	private Button saveButton;
	private final List<Button> oreButtons = new ArrayList<>();
	private final List<Button> directionButtons = new ArrayList<>();
	private final List<Button> styleButtons = new ArrayList<>();

	public DrillScreen(DrillMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, 176, 114 + (menu.smartLayout() ? 7 : 5) * 18);
		this.rows = menu.smartLayout() ? 7 : 5;
	}

	@Override
	protected void init() {
		super.init();
		oreButtons.clear();
		directionButtons.clear();
		styleButtons.clear();

		// Row 0: fuel slot (left) + start/stop.  Row 1: fuel level + status.
		startButton = addRenderableWidget(Button.builder(Component.literal(menu.bridgeLayout() ? "Start builder" : "Start drill"), b -> press(0))
				.pos(this.leftPos + 28, this.topPos + 17).size(142, 18).build());
		statusButton = addRenderableWidget(Button.builder(Component.literal(""), b -> { })
				.pos(this.leftPos + 6, this.topPos + 35).size(164, 18).build());
		statusButton.active = false;

		// Direction buttons on the left side of the screen (both drills).
		for (int i = 0; i < DIRECTION_NAMES.length; i++) {
			final int id = DrillMenu.DIRECTION_BASE + i;
			directionButtons.add(addRenderableWidget(Button.builder(Component.literal(DIRECTION_NAMES[i]), b -> press(id))
					.pos(this.leftPos - 66, this.topPos + i * 17).size(62, 16).build()));
		}

		if (menu.smartLayout() || menu.bridgeLayout()) {
			// Left side, under the directions: what to do with items it does not need.
			limitButton = addRenderableWidget(Button.builder(Component.literal("Block limit: ON"), b -> press(DrillMenu.LIMIT_BUTTON))
					.pos(this.leftPos - 126, this.topPos + 108).size(122, 16).build());
			if (menu.bridgeLayout()) {
				saveButton = addRenderableWidget(Button.builder(Component.literal("Blocks save mode: OFF"), b -> press(DrillMenu.SAVE_BUTTON))
						.pos(this.leftPos - 126, this.topPos + 144).size(122, 16).build());
			}
			junkButton = addRenderableWidget(Button.builder(Component.literal("Junk: delete"), b -> press(DrillMenu.JUNK_BUTTON))
					.pos(this.leftPos - 126, this.topPos + 126).size(122, 16).build());
		}
		if (menu.bridgeLayout()) {
			// Right side: pick the bridge look.
			for (int i = 0; i < BridgeStyle.values().length; i++) {
				final int id = DrillMenu.STYLE_BASE + i;
				styleButtons.add(addRenderableWidget(Button.builder(Component.literal(BridgeStyle.byIndex(i).label()), b -> press(id))
						.pos(this.leftPos + this.imageWidth + 4 + (i % 2) * 60, this.topPos + 14 + (i / 2) * 17).size(59, 16).build()));
			}
			widthButton = addRenderableWidget(Button.builder(Component.literal("Width: 3"), b -> press(DrillMenu.WIDTH_BUTTON))
					.pos(this.leftPos + this.imageWidth + 4, this.topPos + 14 + ((BridgeStyle.values().length + 1) / 2) * 17).size(119, 16).build());
		}
		if (menu.smartLayout()) {
			// Right side: the Auto mine bot switch, then the ore list (max 5 ores, each gets a reserved slot).
			botButton = addRenderableWidget(Button.builder(Component.literal("Auto mine bot: OFF"), b -> press(DrillMenu.BOT_BUTTON))
					.pos(this.leftPos + this.imageWidth + 4, this.topPos).size(118, 16).build());
			for (int i = 0; i < DrillMod.ORES.size(); i++) {
				final int id = i + 1;
				oreButtons.add(addRenderableWidget(Button.builder(Component.literal(DrillMod.ORES.get(i).name()), b -> press(id))
						.pos(this.leftPos + this.imageWidth + 4, this.topPos + 20 + i * 17).size(118, 16).build()));
			}
		}
	}

	private void press(int id) {
		this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, id);
	}

	private String statusText() {
		if (menu.mode() == DrillBlockEntity.MODE_RETURN && menu.status() == DrillBlockEntity.ST_OK) {
			return "Returning";
		}
		return switch (menu.status()) {
			case DrillBlockEntity.ST_NO_FUEL -> "No fuel";
			case DrillBlockEntity.ST_FULL -> "Inventory full";
			case DrillBlockEntity.ST_LAVA -> "LAVA ahead!";
			case DrillBlockEntity.ST_WATER -> "Water ahead!";
			case DrillBlockEntity.ST_LOOP -> "Stuck in a loop!";
			case DrillBlockEntity.ST_BLOCKED -> "Path blocked";
			case DrillBlockEntity.ST_NEEDS_BLOCKS -> "Needs blocks";
			case DrillBlockEntity.ST_STOPPED -> "Stopped";
			case DrillBlockEntity.ST_ARRIVED -> "Back at start";
			default -> menu.mode() == DrillBlockEntity.MODE_IDLE ? "Stopped" : (menu.bot() ? "Auto mining" : (menu.bridgeLayout() ? "Building" : "Working"));
		};
	}

	private void refreshButtons() {
		String machine = menu.bridgeLayout() ? "builder" : "drill";
		startButton.setMessage(Component.literal((menu.mode() == DrillBlockEntity.MODE_IDLE ? "Start " : "Stop ") + machine));
		statusButton.setMessage(Component.literal("Fuel " + menu.fuelPercent() + "%   |   " + statusText()));

		Direction facing = menu.facing();
		for (int i = 0; i < directionButtons.size(); i++) {
			directionButtons.get(i).visible = !(menu.bridgeLayout() && i >= 4);
			boolean current = DrillMenu.DIRECTIONS[i] == facing;
			directionButtons.get(i).setMessage(Component.literal(current ? "> " + DIRECTION_NAMES[i] + " <" : DIRECTION_NAMES[i]));
		}
		for (int i = 0; i < styleButtons.size(); i++) {
			String label = BridgeStyle.byIndex(i).label();
			styleButtons.get(i).setMessage(menu.style() == i ? Component.literal(label).withStyle(ChatFormatting.YELLOW) : Component.literal(label));
		}
		if (saveButton != null) {
			saveButton.setMessage(Component.literal("Blocks save mode: " + (menu.saveMode() ? "ON" : "OFF")));
		}
		if (limitButton != null) {
			limitButton.setMessage(Component.literal("Block limit: " + (menu.blockLimit() ? "ON" : "OFF")));
		}
		if (junkButton != null) {
			junkButton.setMessage(Component.literal("Junk: " + (menu.dropJunk() ? "drop on ground" : "delete")));
		}
		if (widthButton != null) {
			widthButton.setMessage(Component.literal("Width: " + (3 + 2 * menu.width()) + " blocks"));
		}
		if (botButton != null) {
			botButton.setMessage(Component.literal("Auto mine bot: " + (menu.bot() ? "ON" : "OFF")));
		}
		for (int i = 0; i < oreButtons.size(); i++) {
			int slot = menu.slotOfOre(i);
			String label = slot >= 0 ? "[" + (slot + 1) + "] " : "[ ] ";
			oreButtons.get(i).setMessage(Component.literal(label + DrillMod.ORES.get(i).name()));
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		refreshButtons();
		extractBackground(graphics, mouseX, mouseY, partialTick);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		extractTooltip(graphics, mouseX, mouseY);
		if (menu.bridgeLayout()) {
			drawBridgeInfo(graphics);
		}
		if (menu.smartLayout()) {
			int x = this.leftPos + this.imageWidth + 4;
			int y = this.topPos + 20 + DrillMod.ORES.size() * 17 + 8;
			graphics.text(this.font, Component.literal("The two slots on the right:"), x, y, 0xFFFFFFFF, true);
			graphics.text(this.font, Component.literal("Heart of the Sea = walks through water"), x, y + 11, 0xFF55FFFF, true);
			graphics.text(this.font, Component.literal("Magma Cream / Lava Bucket = walks"), x, y + 22, 0xFFFFAA00, true);
			graphics.text(this.font, Component.literal("through lava"), x, y + 33, 0xFFFFAA00, true);
			graphics.text(this.font, Component.literal("Row of 9 slots = enchanted books:"), x, y + 47, 0xFFFFFFFF, true);
			graphics.text(this.font, Component.literal("Silk Touch, Fortune (more drops),"), x, y + 58, 0xFFAAFFAA, true);
			graphics.text(this.font, Component.literal("Efficiency (faster), Unbreaking"), x, y + 69, 0xFFAAFFAA, true);
			graphics.text(this.font, Component.literal("(fuel lasts longer)"), x, y + 80, 0xFFAAFFAA, true);
		}
	}

	/** Explains which blocks the chosen bridge needs, and what each one is. */
	private void drawBridgeInfo(GuiGraphicsExtractor graphics) {
		int x = this.leftPos + this.imageWidth + 4;
		graphics.text(this.font, Component.literal("Choose a bridge:"), x, this.topPos + 2, 0xFFFFFFFF, true);
		int y = this.topPos + 14 + (((BridgeStyle.values().length + 1) / 2) + 1) * 17 + 6;
		graphics.text(this.font, Component.literal("Put these blocks in the drill:"), x, y, 0xFFFFFFFF, true);
		y += 12;
		BridgeStyle style = BridgeStyle.byIndex(menu.style());
		Item[] items = style.needed();
		String[] info = style.info();
		for (int i = 0; i < items.length; i++) {
			graphics.text(this.font, items[i].getDefaultInstance().getHoverName(), x, y, 0xFFFFFF55, true);
			y += 9;
			graphics.text(this.font, Component.literal(info[i]), x + 4, y, 0xFFAAAAAA, true);
			y += 11;
		}
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		int h = rows * 18 + 17;
		if (rows <= 6) {
			graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, this.leftPos, this.topPos, 0, 0, 176, h, 256, 256);
		} else {
			// the chest texture only has 6 rows: draw 6, then repeat the last row for the extra ones
			graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, this.leftPos, this.topPos, 0, 0, 176, 125, 256, 256);
			for (int r = 6; r < rows; r++) {
				graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, this.leftPos, this.topPos + 125 + (r - 6) * 18, 0, 107, 176, 18, 256, 256);
			}
		}
		graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, this.leftPos, this.topPos + h, 0, 126, 176, 96, 256, 256);
	}
}
