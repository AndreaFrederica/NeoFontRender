package neofontrender.addons.chat;

import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.event.ClickEvent;
import neofontrender.addons.tooltips.AddonI18n;

import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.event.HoverEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.client.config.GuiUtils;
import java.util.Collections;

/** Shared link identity, double-click state and avatar tooltip for both chat renderers. */
public final class ChatPlayerLinks {
    static final String MARKER = "nfr-ui-player:";
    private static final long DOUBLE_CLICK_MS = 350L;

    private static String lastPlayer = "";
    private static long lastClickAt;
    private static String hoveredAvatar = "";
    private static int hoveredX;
    private static int hoveredY;

    private ChatPlayerLinks() {}

    public static String playerFrom(ITextComponent component) {
        if (component == null) return null;
        ClickEvent click = component.getStyle().getClickEvent();
        if (click == null || click.getAction() != ClickEvent.Action.SUGGEST_COMMAND
                || !click.getValue().startsWith(MARKER)) return null;
        String player = click.getValue().substring(MARKER.length());
        return player.isEmpty() ? null : player;
    }

    public static boolean activate(String player) {
        if (player == null || player.isEmpty()) return false;
        long now = System.currentTimeMillis();
        boolean doubleClick = player.equalsIgnoreCase(lastPlayer) && now - lastClickAt <= DOUBLE_CLICK_MS;
        lastPlayer = player;
        lastClickAt = now;
        if (doubleClick) {
            lastPlayer = "";
            ChatPlayerActions.startPrivateMessage(player);
        }
        return doubleClick;
    }

    static String tooltip(String player) {
        return AddonI18n.tr("neofontrender_ui_enhancements.chat.player.tooltip", player);
    }

    // Clicks remain owned by ChatCopyController: do not trigger double-click handling twice.
    private static HoverEvent lastHover;
    private static ITextComponent avatar;

    public static ITextComponent avatarHover(String player, ITextComponent line) {
        if (player == null || player.isEmpty()) return null;
        for (ITextComponent part : line) {
            if (!player.equalsIgnoreCase(playerFrom(part))) continue;
            HoverEvent hover = part.getStyle().getHoverEvent();
            if (hover == null) continue;
            if (lastHover != hover || !player.equals(avatar.getUnformattedText())) {
                avatar = new TextComponentString(player);
                avatar.getStyle().setHoverEvent(hover);
                lastHover = hover;
            }
            return avatar;
        }
        return avatarHover(player);
    }

    public static ITextComponent avatarHover(String player) {
        if (player == null || player.isEmpty()) return null;
        String label = tooltip(player);
        if (avatar != null && lastHover != null && player.equals(avatar.getUnformattedText())
                && label.equals(lastHover.getValue().getUnformattedText())) return avatar;
        ITextComponent component = new TextComponentString(player);
        lastHover = new HoverEvent(HoverEvent.Action.SHOW_TEXT, new TextComponentString(label));
        component.getStyle().setHoverEvent(lastHover);
        avatar = component;
        return component;
    }

    public static void hoverAvatar(String player, int mouseX, int mouseY) {
        hoveredAvatar = player == null ? "" : player;
        hoveredX = mouseX;
        hoveredY = mouseY;
    }

    public static void drawAvatarTooltip() {
        if (hoveredAvatar.isEmpty()) return;
        Minecraft minecraft = Minecraft.getMinecraft();
        ScaledResolution resolution = new ScaledResolution(minecraft);
        GuiUtils.drawHoveringText(ItemStack.EMPTY, Collections.singletonList(tooltip(hoveredAvatar)),
                hoveredX, hoveredY, resolution.getScaledWidth(), resolution.getScaledHeight(),
                -1, minecraft.fontRenderer);
        hoveredAvatar = "";
    }

}
