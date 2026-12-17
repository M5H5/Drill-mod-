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
	private static final int ROWS = 5;

	private Button driveButton;
	private Button storeButton;

	public LinkedChestScreen(LinkedChestMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title);
		this.imageHeight = 114 + ROWS * 18;
		this.inventoryLabelY = this.imageHeight - 94;
	}

	@Override
	protected void init() {
		super.init();
		driveButton = addRenderableWidget(Button.builder(Component.literal("Return the drill"), b -> press(0))
				.pos(this.leftPos + 6, this.topPos + 17).size(164, 18).build());
		storeButton = addRenderableWidget(Button.builder(Component.literal("Store items in this chest"), b -> press(1))
				.pos(this.leftPos + 6, this.topPos + 35).size(164, 18).build());
	}

	private void press(int id) {
		this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, id);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		int mode = menu.drillMode();
		driveButton.setMessage(Component.literal(switch (mode) {
			case DrillBlockEntity.MODE_WORK -> "Return the drill";
			case DrillBlockEntity.MODE_RETURN -> "Drill is returning...";
			case DrillBlockEntity.MODE_IDLE -> "Start the drill";
			default -> "No drill connected";
		}));
		storeButton.setMessage(Component.literal("Store items in this chest: " + (menu.storeHere() ? "ON" : "OFF")));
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
