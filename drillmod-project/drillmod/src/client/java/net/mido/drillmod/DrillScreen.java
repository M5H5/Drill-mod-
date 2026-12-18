package net.mido.drillmod;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

public class DrillScreen extends AbstractContainerScreen<DrillMenu> {
	private static final Identifier TEXTURE = Identifier.withDefaultNamespace("textures/gui/container/generic_54.png");
	private static final String[] DIRECTION_NAMES = {"North", "East", "South", "West", "Up", "Down"};

	private final int rows;
	private Button startButton;
	private Button statusButton;
	private Button botButton;
	private final List<Button> oreButtons = new ArrayList<>();
	private final List<Button> directionButtons = new ArrayList<>();

	public DrillScreen(DrillMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, 176, 114 + (menu.smartLayout() ? 6 : 5) * 18);
		this.rows = menu.smartLayout() ? 6 : 5;
	}

	@Override
	protected void init() {
		super.init();
		oreButtons.clear();
		directionButtons.clear();

		// Row 0: fuel slot (left) + start/stop.  Row 1: fuel level + status.
		startButton = addRenderableWidget(Button.builder(Component.literal("Start drill"), b -> press(0))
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

		if (menu.smartLayout()) {
			// Row 2: 5 reserved ore slots (left) + the Xray bot switch.
			botButton = addRenderableWidget(Button.builder(Component.literal("Xray bot: OFF"), b -> press(DrillMenu.BOT_BUTTON))
					.pos(this.leftPos + 97, this.topPos + 53).size(73, 18).build());
			// Ore list on the right side.
			for (int i = 0; i < DrillMod.ORES.size(); i++) {
				final int id = i + 1;
				oreButtons.add(addRenderableWidget(Button.builder(Component.literal(DrillMod.ORES.get(i).name()), b -> press(id))
						.pos(this.leftPos + this.imageWidth + 4, this.topPos + i * 17).size(110, 16).build()));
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
			case DrillBlockEntity.ST_BLOCKED -> "Path blocked";
			case DrillBlockEntity.ST_NEEDS_BLOCKS -> "Needs blocks";
			case DrillBlockEntity.ST_STOPPED -> "Stopped";
			case DrillBlockEntity.ST_ARRIVED -> "Back at start";
			default -> menu.mode() == DrillBlockEntity.MODE_IDLE ? "Stopped" : (menu.bot() ? "Hunting" : "Working");
		};
	}

	private void refreshButtons() {
		startButton.setMessage(Component.literal(menu.mode() == DrillBlockEntity.MODE_IDLE ? "Start drill" : "Stop drill"));
		statusButton.setMessage(Component.literal("Fuel " + menu.fuelPercent() + "%   |   " + statusText()));

		Direction facing = menu.facing();
		for (int i = 0; i < directionButtons.size(); i++) {
			boolean current = DrillMenu.DIRECTIONS[i] == facing;
			directionButtons.get(i).setMessage(Component.literal(current ? "> " + DIRECTION_NAMES[i] + " <" : DIRECTION_NAMES[i]));
		}
		if (botButton != null) {
			botButton.setMessage(Component.literal("Xray bot: " + (menu.bot() ? "ON" : "OFF")));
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
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		int h = rows * 18 + 17;
		graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, this.leftPos, this.topPos, 0, 0, 176, h, 256, 256);
		graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, this.leftPos, this.topPos + h, 0, 126, 176, 96, 256, 256);
	}
}
