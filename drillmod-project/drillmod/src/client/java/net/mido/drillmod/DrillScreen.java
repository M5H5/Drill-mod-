package net.mido.drillmod;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

public class DrillScreen extends AbstractContainerScreen<DrillMenu> {
	private static final Identifier TEXTURE = Identifier.withDefaultNamespace("textures/gui/container/generic_54.png");
	private static final int ROWS = 4;

	private Button startButton;
	private final List<Button> oreButtons = new ArrayList<>();

	public DrillScreen(DrillMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title);
		this.imageHeight = 114 + ROWS * 18;
		this.inventoryLabelY = this.imageHeight - 94;
	}

	@Override
	protected void init() {
		super.init();
		oreButtons.clear();
		startButton = addRenderableWidget(Button.builder(Component.literal("Start drill"), b -> press(0))
				.pos(this.leftPos + 30, this.topPos + 18).size(62, 18).build());
		if (menu.isSmart()) {
			for (int i = 0; i < DrillMod.ORES.size(); i++) {
				final int id = i + 1;
				oreButtons.add(addRenderableWidget(Button.builder(Component.literal(DrillMod.ORES.get(i).name()), b -> press(id))
						.pos(this.leftPos + this.imageWidth + 4, this.topPos + i * 16).size(98, 15).build()));
			}
		}
	}

	private void press(int id) {
		this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, id);
	}

	private void refreshButtons() {
		startButton.setMessage(Component.literal(menu.mode() == DrillBlockEntity.MODE_IDLE ? "Start drill" : "Stop drill"));
		for (int i = 0; i < oreButtons.size(); i++) {
			boolean on = (menu.oreMask() & (1 << i)) != 0;
			oreButtons.get(i).setMessage(Component.literal((on ? "[x] " : "[ ] ") + DrillMod.ORES.get(i).name()));
		}
	}

	private String statusText() {
		if (menu.mode() == DrillBlockEntity.MODE_RETURN && menu.status() == DrillBlockEntity.ST_OK) {
			return "Returning";
		}
		return switch (menu.status()) {
			case DrillBlockEntity.ST_NO_FUEL -> "No fuel";
			case DrillBlockEntity.ST_FULL -> "Inventory full";
			case DrillBlockEntity.ST_LAVA -> "LAVA ahead!";
			case DrillBlockEntity.ST_BLOCKED -> "Path blocked";
			case DrillBlockEntity.ST_NEEDS_BLOCKS -> "Needs blocks";
			case DrillBlockEntity.ST_STOPPED -> "Stopped";
			case DrillBlockEntity.ST_ARRIVED -> "Back at start";
			default -> menu.mode() == DrillBlockEntity.MODE_IDLE ? "Stopped" : "Working";
		};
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
		int h = ROWS * 18 + 17;
		graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, this.leftPos, this.topPos, 0, 0, 176, h, 256, 256);
		graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, this.leftPos, this.topPos + h, 0, 126, 176, 96, 256, 256);
		graphics.text(this.font, Component.literal("Fuel " + menu.fuelPercent() + "%"), this.leftPos + 96, this.topPos + 20, 0xFF404040, false);
		graphics.text(this.font, Component.literal(statusText()), this.leftPos + 96, this.topPos + 28, 0xFF404040, false);
	}
}
