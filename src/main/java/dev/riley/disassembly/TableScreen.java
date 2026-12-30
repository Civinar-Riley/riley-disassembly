package dev.riley.disassembly;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

import java.util.ArrayList;
import java.util.List;

import static dev.riley.disassembly.TableMenu.*;
import static dev.riley.disassembly.TableInventory.*;

@EventBusSubscriber(modid = Disassembly.ID, value = Dist.CLIENT)
public final class TableScreen extends AbstractContainerScreen<TableMenu> {
    private static final int INK = 0xff39393c, MUTED = 0xff54575a;
    private static final ResourceLocation SYMBOLS = Disassembly.id("textures/gui/symbols.png");
    private static final String[] SUPPLIES = {"wheel", "books", "fuel"};
    private PanelButton toggle, previous, next, work, collect;

    @SubscribeEvent
    public static void register(RegisterMenuScreensEvent event) {
        event.register(Disassembly.MENU.get(), TableScreen::new);
    }

    public TableScreen(TableMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 214;
        imageHeight = 234;
    }

    private static Component label(String name, Object... args) {
        return Component.translatable("screen.riley_disassembly." + name, args);
    }

    @Override
    protected void init() {
        super.init();
        toggle = button(161, 7, 45, 15, TOGGLE, "auto_off");
        previous = button(LEFT, 96, 12, 14, PREVIOUS, "previous");
        next = button(LEFT + 42, 96, 12, 14, NEXT, "next");
        work = button(LEFT, 116, 54, 16, START, "start");
        collect = button(RIGHT, 116, 54, 16, COLLECT, "collect");
        updateButtons();
    }

    private PanelButton button(int x, int y, int w, int h, int action, String message) {
        return addRenderableWidget(new PanelButton(leftPos + x, topPos + y, w, h, action, label(message), b -> {
            int id = action;
            if (action == START) id = menu.remaining() > 0 ? STOP : hasShiftDown() ? BATCH : START;
            if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }));
    }

    private void updateButtons() {
        boolean auto = menu.automatic();
        boolean busy = menu.remaining() > 0;
        toggle.active = auto || !busy;
        toggle.setMessage(label(auto ? "auto_on" : "auto_off"));
        previous.active = next.active = !auto && !busy && menu.choices() > 1;
        work.active = !auto && (busy || menu.status() == Status.READY);
        work.setMessage(label(auto ? "automatic" : busy ? "stop" : "start"));
        collect.active = menu.hasOutput();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Slot and menu updates can arrive between the last render and this click.
        updateButtons();
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        updateButtons();
        super.render(graphics, mouseX, mouseY, delta);
        renderTooltip(graphics, mouseX, mouseY);
        if (!menu.getCarried().isEmpty()) return;
        Component hint = null;
        if (work.isHovered()) hint = label(menu.automatic() ? "manual_hint" : menu.remaining() > 0 ? "stop_hint" : "start_hint");
        else if (toggle.isHovered()) hint = label(menu.automatic() ? "off_hint" : "on_hint");
        else if (collect.isHovered()) hint = label("collect_hint");
        else if (isHovering(80, 6, 79, 16, mouseX, mouseY)) hint = label("heat_hint");
        else if (isHovering(LEFT, 94, 54, 18, mouseX, mouseY)) hint = label("choice_hint");
        // The cursor starts at the centre of a newly opened menu, above the bar.
        else if (isHovering(64, 124, 86, 8, mouseX, mouseY)) {
            List<Component> lines = new ArrayList<>();
            lines.add(statusText());
            if (menu.count() > 0) lines.add(label("requirements", menu.count(), menu.cost()).copy().withStyle(ChatFormatting.GRAY));
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
        } else if (hoveredSlot != null && !hoveredSlot.hasItem()) {
            int index = hoveredSlot.index;
            if (index >= WHEEL && index <= FUEL) hint = label(SUPPLIES[index - WHEEL] + "_hint");
            else if (index < INPUTS) hint = label("input_hint");
            else if (index >= PREVIEW && index < BAG) hint = label("preview_hint");
            else if (index == OUTPUT + Packing.SPARE) hint = label("spare_hint");
        }
        if (hint != null) graphics.renderTooltip(font, hint, mouseX, mouseY);
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        var tooltip = new ArrayList<>(super.getTooltipFromContainerItem(stack));
        if (hoveredSlot != null) {
            int index = hoveredSlot.index;
            String hint = index < INPUTS ? "select_hint" : index < OUTPUT ? SUPPLIES[index - WHEEL] + "_hint"
                    : index < PREVIEW ? "output_hint" : index < BAG ? "preview_hint" : null;
            if (hint != null) tooltip.add(label(hint).copy().withStyle(ChatFormatting.GRAY));
        }
        return tooltip;
    }

    @Override
    protected void renderBg(GuiGraphics g, float delta, int mouseX, int mouseY) {
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        int w = imageWidth, h = imageHeight;
        g.fill(0, 1, w, h - 1, 0xff17151b);
        g.fill(1, 0, w - 1, h, 0xff17151b);
        g.fill(1, 1, w - 1, h - 1, 0xff59595c);
        g.fill(1, 1, w - 3, h - 3, 0xffffffff);
        g.fill(3, 3, w - 3, h - 3, 0xffc8c8c8);
        g.fill(2, 2, 3, 3, 0xffc8c8c8);
        g.fill(w - 3, h - 3, w - 2, h - 2, 0xffc8c8c8);
        for (int i = 0; i < INPUTS; i++) {
            int x = LEFT + 18 * i;
            if (menu.selected() == i && menu.getSlot(i).hasItem()) {
                g.fill(x, FIRST_Y, x + 18, FIRST_Y + 18, 0xff694423);
                g.fill(x + 1, FIRST_Y + 1, x + 17, FIRST_Y + 17, 0xffffdc81);
                g.fill(x + 2, FIRST_Y + 2, x + 16, FIRST_Y + 16, 0xffa18d6c);
            } else well(g, x, FIRST_Y, false);
            well(g, x, SUPPLY_Y, false);
            if (!menu.getSlot(WHEEL + i).hasItem()) {
                g.blit(SYMBOLS, x + 1, SUPPLY_Y + 1, 16 * i, 0, 16, 16, 64, 16);
            }
        }
        for (int i = 0; i < Packing.SIZE; i++) {
            well(g, gridX(MIDDLE, i), gridY(i), true);
            well(g, gridX(RIGHT, i), gridY(i), false);
        }
        for (int i = 0; i < 36; i++) well(g, BAG_X + i % 9 * 18, i < 27 ? BAG_Y + i / 9 * 18 : HOTBAR_Y, false);
        arrow(g, 66, 64);
        arrow(g, 138, 64);
        g.fill(65, 127, 149, 131, 0xfffcfcfc);
        g.fill(65, 127, 149, 130, 0xff414147);
        g.fill(66, 128, 149, 130, 0xff747479);
        if (menu.duration() > 0 && menu.progress() > 0) {
            int end = 66 + 83 * menu.progress() / menu.duration();
            boolean paused = menu.status() != Status.READY;
            g.fill(66, 128, end, 130, paused ? 0xffa36724 : 0xff44884f);
            g.fill(66, 128, end, 129, paused ? 0xffeeb660 : 0xff96cd75);
        }
        g.pose().popPose();
    }

    private static void well(GuiGraphics g, int x, int y, boolean preview) {
        g.fill(x, y, x + 18, y + 18, preview ? 0xffe4eded : 0xfff9f9f9);
        g.fill(x, y, x + 17, y + 17, preview ? 0xff62706f : 0xff39393b);
        g.fill(x + 1, y + 1, x + 17, y + 17, preview ? 0xffa1acaa : 0xff8b8b8b);
    }

    private static void arrow(GuiGraphics g, int x, int y) {
        g.fill(x, y - 1, x + 6, y + 2, 0xff66676a);
        for (int i = 0; i < 5; i++) g.fill(x + 6 + i, y - 4 + i, x + 7 + i, y + 5 - i, 0xff66676a);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        var heading = title.copy().withStyle(ChatFormatting.BOLD);
        // Reserve the full heat readout even when it currently shows zero.
        center(g, heading, LEFT, 10, Math.min(68, font.width(heading)), INK, false);
        var heat = label("heat", Wheel.seconds(menu.heat()));
        int heatWidth = Math.min(67, font.width(heat));
        int icon = menu.automatic() && menu.remaining() > 0 && menu.status() == Status.READY ? 48 : 56;
        g.blit(SYMBOLS, 147 - heatWidth, 9, icon, 0, 8, 10, 64, 16);
        center(g, heat, 157 - heatWidth, 10, heatWidth, MUTED, false);
        g.drawString(font, label("inputs"), LEFT, 26, INK, false);
        g.drawString(font, label("preview"), MIDDLE, 26, INK, false);
        g.drawString(font, label("outputs"), RIGHT, 26, INK, false);
        for (int i = 0; i < 3; i++) center(g, label(SUPPLIES[i]), LEFT + 1 + 18 * i, 60, 16, INK, false);
        center(g, menu.choices() == 0 ? label("no_choice") : label("choice", menu.choice() + 1, menu.choices()), LEFT + 13, 99, 28, INK, false);
        for (int start : new int[]{MIDDLE, RIGHT}) center(g, label("spare"), start, 99, 33, MUTED, false);
        int color = menu.status() == Status.EMPTY ? MUTED : menu.status() != Status.READY ? 0xff8a3021 : menu.remaining() > 0 ? 0xff245334 : INK;
        center(g, statusText(), 64, 116, 86, color, false);
        g.drawString(font, playerInventoryTitle, BAG_X, 139, INK, false);
        int note = menu.bagNote();
        if (note != 0) {
            var message = note < 0 ? label("bag_full") : label("collected", note);
            int width = Math.min(Math.max(1, 158 - font.width(playerInventoryTitle)), font.width(message));
            center(g, message, BAG_X + 162 - width, 139, width, note < 0 ? 0xff8a3021 : 0xff245334, false);
        }
    }

    private Component statusText() {
        return switch (menu.status()) {
            case READY -> {
                if (menu.automatic()) yield label("auto_working");
                if (menu.remaining() > 1) yield label("batch", menu.remaining());
                if (menu.remaining() == 1) yield label("working");
                yield label(menu.cost() > 0 ? "ready_books" : "ready", menu.cost() > 0 ? menu.cost() : menu.count(), Wheel.seconds(menu.duration()));
            }
            case EMPTY -> label(menu.automatic() ? "waiting" : "empty");
            case PARTIAL -> label("partial", menu.count() - menu.getSlot(menu.selected()).getItem().getCount());
            case NEED_BOOKS -> label("need_books", menu.cost() - menu.getSlot(BOOKS).getItem().getCount());
            default -> Component.translatable(menu.status().key());
        };
    }

    private void center(GuiGraphics g, Component text, int x, int y, int width, int color, boolean shadow) {
        int size = Math.max(1, font.width(text));
        float scale = Math.min(1F, (float)width / size);
        g.pose().pushPose();
        g.pose().translate(x + Math.round((width - size * scale) / 2), y + Math.round(4 * (1 - scale)), 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, text, 0, 0, color, shadow);
        g.pose().popPose();
    }

    private final class PanelButton extends Button {
        private final int action;
        PanelButton(int x, int y, int w, int h, int action, Component name, OnPress press) {
            super(x, y, w, h, name, press, DEFAULT_NARRATION);
            this.action = action;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            boolean green = active && (action == START || (action == TOGGLE && menu.automatic()));
            boolean highlighted = active && isHoveredOrFocused();
            int fill = !active ? 0xffaaaaaa : green ? 0xff49795d : 0xff747578;
            int shadow = !active ? 0xff8d8d8d : green ? 0xff284b3b : 0xff454647;
            int light = !active ? 0xffb8b8b8 : green ? 0xff8db582 : 0xffa6a7a9;
            g.fill(x, y, x + w, y + h, highlighted ? 0xffffffff : active ? 0xff202021 : 0xff686868);
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, shadow);
            g.fill(x + 1, y + 1, x + w - 2, y + h - 2, light);
            g.fill(x + 2, y + 2, x + w - 2, y + h - 2, fill);
            if (highlighted) g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0x25ffffff);
            if (action == NEXT || action == PREVIOUS) {
                for (int i = 0; i < 4; i++) {
                    int px = x + (action == NEXT ? 4 + i : 7 - i);
                    g.fill(px, y + 4 + i, px + 1, y + 11 - i, active ? 0xffffffff : 0xff666666);
                }
                return;
            }
            int pad = action == TOGGLE ? 6 : 0;
            if (action == TOGGLE) {
                int color = !menu.automatic() ? 0xffcac9c7 : menu.status() == Status.READY ? 0xffe3ff92 : 0xffff9f69;
                g.fill(x + 4, y + 6, x + 8, y + 10, 0xff25262b);
                g.fill(x + 4, y + 6, x + 7, y + 9, color);
            }
            center(g, getMessage(), x + 3 + pad, y + 4, w - 6 - pad, active ? 0xffffffff : 0xff626264, active);
        }
    }
}
