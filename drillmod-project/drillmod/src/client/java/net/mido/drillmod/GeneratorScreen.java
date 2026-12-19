package net.mido.drillmod;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;

public class GeneratorScreen extends AbstractContainerScreen<GeneratorMenu> {
	private static final Identifier TEXTURE = Identifier.withDefaultNamespace("textures/gui/container/generic_54.png");
	private static final int ROWS = 3;

	private Button toggleButton;
	private Button statusButton;

	public GeneratorScreen(GeneratorMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, 176, 114 + ROWS * 18);
	}

	@Override
	protected void init() {
		super.init();
		toggleButton = addRenderableWidget(Button.builder(Component.literal("Generating: OFF"), b -> press())
				.pos(this.leftPos + 84, this.topPos + 17).size(86, 18).build());
		statusButton = addRenderableWidget(Button.builder(Component.literal(""), b -> { })
				.pos(this.leftPos + 6, this.topPos + 35).size(164, 18).build());
		statusButton.active = false;
	}

	private void press() {
		this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, 0);
	}

	private String statusText() {
		return switch (menu.status()) {
			case GeneratorBlockEntity.ST_OFF -> "Switched off";
			case GeneratorBlockEntity.ST_NO_FUEL -> "No fuel";
			case GeneratorBlockEntity.ST_NO_TOOL -> "Needs the right tool";
			case GeneratorBlockEntity.ST_NO_LINK -> "Not linked to a builder";
			case GeneratorBlockEntity.ST_OUT_FULL -> "Output full";
			case GeneratorBlockEntity.ST_STOCKED -> "Builder fully stocked";
			case GeneratorBlockEntity.ST_WORKING -> "Making " + currentItem() + " " + menu.progress() + "%";
			default -> "Idle";
		};
	}

	private String currentItem() {
		Item[] needed = BridgeStyle.byIndex(menu.styleIndex()).needed();
		int i = menu.itemIndex();
		return i >= 0 && i < needed.length ? needed[i].getDefaultInstance().getHoverName().getString() : "blocks";
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		toggleButton.setMessage(Component.literal("Generating: " + (menu.enabled() ? "ON" : "OFF")));
		statusButton.setMessage(Component.literal("Fuel " + menu.fuelPercent() + "%  |  " + statusText()));
		extractBackground(graphics, mouseX, mouseY, partialTick);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		extractTooltip(graphics, mouseX, mouseY);
		int x = this.leftPos + this.imageWidth + 4;
		int y = this.topPos + 2;
		graphics.text(this.font, Component.literal("Slots, left to right:"), x, y, 0xFFFFFFFF, true);
		String[] lines = {"1  Fuel (coal, wood...)", "2  Axe: wood, planks, sticks", "3  Pickaxe: stone, ores, ice", "4  Shovel: dirt, sand",
				"Better fuel + tools = faster.", "Output goes to the linked builder,", "or a chest next to the robot."};
		for (int i = 0; i < lines.length; i++) {
			graphics.text(this.font, Component.literal(lines[i]), x, y + 12 + i * 11, i < 4 ? 0xFFFFFF55 : 0xFFAAAAAA, true);
		}
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		int h = ROWS * 18 + 17;
		graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, this.leftPos, this.topPos, 0, 0, 176, h, 256, 256);
		graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, this.leftPos, this.topPos + h, 0, 126, 176, 96, 256, 256);
	}
}
