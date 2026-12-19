package net.mido.drillmod;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

public class LinkedChestScreen extends AbstractContainerScreen<LinkedChestMenu> {
	private static final Identifier TEXTURE = Identifier.withDefaultNamespace("textures/gui/container/generic_54.png");
	private static final int ROWS = 6;

	private Button driveButton;
	private Button storeButton;
	private Button statusButton;

	public LinkedChestScreen(LinkedChestMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, 176, 114 + ROWS * 18);
	}

	@Override
	protected void init() {
		super.init();
		driveButton = addRenderableWidget(Button.builder(Component.literal("Return the drill"), b -> press(0))
				.pos(this.leftPos + 6, this.topPos + 17).size(164, 18).build());
		storeButton = addRenderableWidget(Button.builder(Component.literal("Store items in this chest"), b -> press(1))
				.pos(this.leftPos + 6, this.topPos + 35).size(164, 18).build());
		// Row 2: the drill's fuel slot (left) + why it works / stopped.
		statusButton = addRenderableWidget(Button.builder(Component.literal(""), b -> { })
				.pos(this.leftPos + 28, this.topPos + 53).size(142, 18).build());
		statusButton.active = false;
	}

	private void press(int id) {
		this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, id);
	}

	private String statusText() {
		int mode = menu.drillMode();
		if (mode < 0) {
			return "No drill connected";
		}
		if (mode == DrillBlockEntity.MODE_RETURN && menu.drillStatus() == DrillBlockEntity.ST_OK) {
			return "Returning";
		}
		return switch (menu.drillStatus()) {
			case DrillBlockEntity.ST_NO_FUEL -> "Stopped: no fuel";
			case DrillBlockEntity.ST_FULL -> "Stopped: inventory full";
			case DrillBlockEntity.ST_LAVA -> "Stopped: lava ahead";
			case DrillBlockEntity.ST_WATER -> "Stopped: water ahead";
			case DrillBlockEntity.ST_LOOP -> "Stopped: stuck in a loop";
			case DrillBlockEntity.ST_BLOCKED -> "Stopped: path blocked";
			case DrillBlockEntity.ST_NEEDS_BLOCKS -> "Stopped: needs blocks";
			case DrillBlockEntity.ST_ARRIVED -> "Back at its start";
			case DrillBlockEntity.ST_STOPPED -> "Stopped by you";
			default -> mode == DrillBlockEntity.MODE_IDLE ? "Stopped" : "Working";
		};
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		int mode = menu.drillMode();
		boolean bridge = menu.bridgeDrill();
		driveButton.setMessage(Component.literal(switch (mode) {
			case DrillBlockEntity.MODE_WORK -> bridge ? "Stop the bridge builder" : "Return the drill";
			case DrillBlockEntity.MODE_RETURN -> "Drill is returning...";
			case DrillBlockEntity.MODE_IDLE -> bridge ? "Start the bridge builder" : "Start the drill";
			default -> "No drill connected";
		}));
		String storeLabel = bridge ? "Use blocks from this chest: " : "Store items in this chest: ";
		storeButton.setMessage(Component.literal(storeLabel + (menu.storeHere() ? "ON" : "OFF")));
		statusButton.setMessage(Component.literal("Fuel " + menu.fuelPercent() + "%  |  " + statusText()));
		extractBackground(graphics, mouseX, mouseY, partialTick);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		extractTooltip(graphics, mouseX, mouseY);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		int h = ROWS * 18 + 17;
		graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, this.leftPos, this.topPos, 0, 0, 176, h, 256, 256);
		graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, this.leftPos, this.topPos + h, 0, 126, 176, 96, 256, 256);
	}
}
