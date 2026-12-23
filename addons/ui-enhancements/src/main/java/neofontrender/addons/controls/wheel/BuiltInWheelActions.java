package neofontrender.addons.controls.wheel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiScreenResourcePacks;
import net.minecraft.client.gui.GuiVideoSettings;
import net.minecraft.client.gui.advancements.GuiScreenAdvancements;
import net.minecraft.client.gui.achievement.GuiStats;
import net.minecraft.network.play.client.CPacketPlayerDigging;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.GameType;
import neofontrender.addons.api.wheel.ActionWheelActionRegistry;
import neofontrender.addons.controls.ControlsScreen;
import neofontrender.addons.tooltips.AddonI18n;
import neofontrender.addons.ui.NfrUiEnhancements;
import neofontrender.client.gui.NeofontrenderConfigScreen;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Built-in common gameplay, display, UI, and utility actions for the radial Action Wheel. */
public final class BuiltInWheelActions {
    private static boolean registered;
    private static float savedMasterVolume = 1.0F;

    private BuiltInWheelActions() {}

    public static synchronized void registerAll() {
        if (registered) return;
        registered = true;

        // 1. Hotbar & Items
        String catItems = "neofontrender_ui_enhancements.wheel_action.cat.items";
        for (int slot = 0; slot < 9; slot++) {
            final int index = slot;
            reg("hotbar_" + (slot + 1), catItems,
                    () -> AddonI18n.tr("neofontrender_ui_enhancements.wheel_action.hotbar_slot", index + 1),
                    "minecraft:chest", 0x38BDF8,
                    mc -> {
                        if (mc.player != null) mc.player.inventory.currentItem = index;
                    });
        }
        reg("drop_item", catItems, "neofontrender_ui_enhancements.wheel_action.drop_item",
                "minecraft:dropper", 0xFBBF24,
                mc -> {
                    if (mc.player != null && !mc.player.isSpectator()) mc.player.dropItem(false);
                });
        reg("drop_stack", catItems, "neofontrender_ui_enhancements.wheel_action.drop_stack",
                "minecraft:hopper", 0xF97316,
                mc -> {
                    if (mc.player != null && !mc.player.isSpectator()) mc.player.dropItem(true);
                });
        reg("swap_hands", catItems, "neofontrender_ui_enhancements.wheel_action.swap_hands",
                "minecraft:shield", 0xFB7185,
                mc -> {
                    if (mc.player != null && !mc.player.isSpectator() && mc.getConnection() != null) {
                        mc.getConnection().sendPacket(new CPacketPlayerDigging(
                                CPacketPlayerDigging.Action.SWAP_HELD_ITEMS, BlockPos.ORIGIN, EnumFacing.DOWN));
                    }
                });

        // 2. View & Display
        String catView = "neofontrender_ui_enhancements.wheel_action.cat.view";
        reg("toggle_perspective", catView, "neofontrender_ui_enhancements.wheel_action.toggle_perspective",
                "minecraft:ender_eye", 0xA78BFA,
                mc -> {
                    mc.gameSettings.thirdPersonView = (mc.gameSettings.thirdPersonView + 1) % 3;
                    if (mc.gameSettings.thirdPersonView == 0) {
                        mc.entityRenderer.loadEntityShader(mc.getRenderViewEntity());
                    } else if (mc.gameSettings.thirdPersonView == 1) {
                        mc.entityRenderer.loadEntityShader(null);
                    }
                    mc.renderGlobal.setDisplayListEntitiesDirty();
                });
        reg("toggle_hud", catView, "neofontrender_ui_enhancements.wheel_action.toggle_hud",
                "minecraft:glass_pane", 0x60A5FA,
                mc -> mc.gameSettings.hideGUI = !mc.gameSettings.hideGUI);
        reg("toggle_debug", catView, "neofontrender_ui_enhancements.wheel_action.toggle_debug",
                "minecraft:redstone", 0x34D399,
                mc -> mc.gameSettings.showDebugInfo = !mc.gameSettings.showDebugInfo);
        reg("toggle_chunk_borders", catView, "neofontrender_ui_enhancements.wheel_action.toggle_chunk_borders",
                "minecraft:map", 0x2DD4BF,
                mc -> {
                    boolean enabled = mc.debugRenderer.toggleChunkBorders();
                    notifyPlayer(mc, AddonI18n.tr(enabled
                            ? "neofontrender_ui_enhancements.wheel_action.msg.chunk_borders_on"
                            : "neofontrender_ui_enhancements.wheel_action.msg.chunk_borders_off"));
                });
        reg("toggle_hitboxes", catView, "neofontrender_ui_enhancements.wheel_action.toggle_hitboxes",
                "minecraft:iron_bars", 0xFBBF24,
                mc -> {
                    boolean next = !mc.getRenderManager().isDebugBoundingBox();
                    mc.getRenderManager().setDebugBoundingBox(next);
                    notifyPlayer(mc, AddonI18n.tr(next
                            ? "neofontrender_ui_enhancements.wheel_action.msg.hitboxes_on"
                            : "neofontrender_ui_enhancements.wheel_action.msg.hitboxes_off"));
                });
        reg("toggle_advanced_tooltips", catView, "neofontrender_ui_enhancements.wheel_action.toggle_advanced_tooltips",
                "minecraft:book", 0x38BDF8,
                mc -> {
                    mc.gameSettings.advancedItemTooltips = !mc.gameSettings.advancedItemTooltips;
                    mc.gameSettings.saveOptions();
                    notifyPlayer(mc, AddonI18n.tr(mc.gameSettings.advancedItemTooltips
                            ? "neofontrender_ui_enhancements.wheel_action.msg.tooltips_on"
                            : "neofontrender_ui_enhancements.wheel_action.msg.tooltips_off"));
                });
        reg("toggle_fullscreen", catView, "neofontrender_ui_enhancements.wheel_action.toggle_fullscreen",
                "minecraft:painting", 0xA78BFA,
                Minecraft::toggleFullscreen);
        reg("screenshot", catView, "neofontrender_ui_enhancements.wheel_action.screenshot",
                "minecraft:glowstone_dust", 0xFBBF24,
                mc -> mc.ingameGUI.getChatGUI().printChatMessage(
                        ScreenShotHelper.saveScreenshot(mc.gameDir, mc.displayWidth, mc.displayHeight, mc.getFramebuffer())));
        reg("reload_chunks", catView, "neofontrender_ui_enhancements.wheel_action.reload_chunks",
                "minecraft:clock", 0x34D399,
                mc -> {
                    mc.renderGlobal.loadRenderers();
                    notifyPlayer(mc, AddonI18n.tr("neofontrender_ui_enhancements.wheel_action.msg.chunks_reloaded"));
                });

        // 3. Screens & UI
        String catUi = "neofontrender_ui_enhancements.wheel_action.cat.ui";
        reg("open_nfr_settings", catUi, "neofontrender_ui_enhancements.wheel_action.open_nfr_settings",
                "minecraft:writable_book", 0x38BDF8,
                mc -> NeofontrenderConfigScreen.open(null));
        reg("open_controls", catUi, "neofontrender_ui_enhancements.wheel_action.open_controls",
                "minecraft:lever", 0x2DD4BF,
                mc -> ControlsScreen.open(null, mc.gameSettings, ControlsScreen.Tab.KEYBOARD, true));
        reg("open_video_settings", catUi, "neofontrender_ui_enhancements.wheel_action.open_video_settings",
                "minecraft:beacon", 0x60A5FA,
                mc -> mc.displayGuiScreen(new GuiVideoSettings(null, mc.gameSettings)));
        reg("open_resource_packs", catUi, "neofontrender_ui_enhancements.wheel_action.open_resource_packs",
                "minecraft:item_frame", 0xA78BFA,
                mc -> mc.displayGuiScreen(new GuiScreenResourcePacks(null)));
        reg("open_advancements", catUi, "neofontrender_ui_enhancements.wheel_action.open_advancements",
                "minecraft:nether_star", 0xFBBF24,
                mc -> {
                    if (mc.player != null && mc.player.connection != null) {
                        mc.displayGuiScreen(new GuiScreenAdvancements(mc.player.connection.getAdvancementManager()));
                    }
                });
        reg("open_stats", catUi, "neofontrender_ui_enhancements.wheel_action.open_stats",
                "minecraft:paper", 0x34D399,
                mc -> {
                    if (mc.player != null) {
                        mc.displayGuiScreen(new GuiStats(null, mc.player.getStatFileWriter()));
                    }
                });

        // 4. Audio & Utility
        String catUtil = "neofontrender_ui_enhancements.wheel_action.cat.utility";
        reg("toggle_mute", catUtil, "neofontrender_ui_enhancements.wheel_action.toggle_mute",
                "minecraft:noteblock", 0xFB7185,
                mc -> {
                    float current = mc.gameSettings.getSoundLevel(SoundCategory.MASTER);
                    if (current > 0.001F) {
                        savedMasterVolume = current;
                        mc.gameSettings.setSoundLevel(SoundCategory.MASTER, 0.0F);
                        notifyPlayer(mc, AddonI18n.tr("neofontrender_ui_enhancements.wheel_action.msg.muted"));
                    } else {
                        mc.gameSettings.setSoundLevel(SoundCategory.MASTER,
                                savedMasterVolume > 0.001F ? savedMasterVolume : 1.0F);
                        notifyPlayer(mc, AddonI18n.tr("neofontrender_ui_enhancements.wheel_action.msg.unmuted"));
                    }
                    mc.gameSettings.saveOptions();
                });
        reg("copy_coordinates", catUtil, "neofontrender_ui_enhancements.wheel_action.copy_coordinates",
                "minecraft:compass", 0x38BDF8,
                mc -> {
                    if (mc.player == null) return;
                    String coords = String.format("%d %d %d",
                            (int) Math.floor(mc.player.posX),
                            (int) Math.floor(mc.player.posY),
                            (int) Math.floor(mc.player.posZ));
                    GuiScreen.setClipboardString(coords);
                    notifyPlayer(mc, AddonI18n.tr("neofontrender_ui_enhancements.wheel_action.msg.coords_copied", coords));
                });

        // 5. Game Mode (dispatched via /gamemode command so server permissions apply)
        String catGameMode = "neofontrender_ui_enhancements.wheel_action.cat.gamemode";
        reg("gamemode_survival", catGameMode, "neofontrender_ui_enhancements.wheel_action.gamemode_survival",
                "minecraft:iron_sword", 0x34D399,
                mc -> sendCommand(mc, "/gamemode survival"));
        reg("gamemode_creative", catGameMode, "neofontrender_ui_enhancements.wheel_action.gamemode_creative",
                "minecraft:grass", 0x38BDF8,
                mc -> sendCommand(mc, "/gamemode creative"));
        reg("gamemode_adventure", catGameMode, "neofontrender_ui_enhancements.wheel_action.gamemode_adventure",
                "minecraft:filled_map", 0xFBBF24,
                mc -> sendCommand(mc, "/gamemode adventure"));
        reg("gamemode_spectator", catGameMode, "neofontrender_ui_enhancements.wheel_action.gamemode_spectator",
                "minecraft:ender_eye", 0xA78BFA,
                mc -> sendCommand(mc, "/gamemode spectator"));
        reg("gamemode_cycle", catGameMode, "neofontrender_ui_enhancements.wheel_action.gamemode_cycle",
                "minecraft:command_block", 0x2DD4BF,
                mc -> {
                    GameType current = mc.playerController != null
                            ? mc.playerController.getCurrentGameType()
                            : GameType.SURVIVAL;
                    String next;
                    if (current == GameType.SURVIVAL) {
                        next = "creative";
                    } else if (current == GameType.CREATIVE) {
                        next = "adventure";
                    } else if (current == GameType.ADVENTURE) {
                        next = "spectator";
                    } else {
                        next = "survival";
                    }
                    sendCommand(mc, "/gamemode " + next);
                });
    }

    private static void sendCommand(Minecraft mc, String command) {
        if (mc != null && mc.player != null && command != null && !command.isEmpty()) {
            mc.player.sendChatMessage(command);
        }
    }

    private static void reg(String path, String categoryKey, String nameKey,
                            String iconItem, int color, Consumer<Minecraft> handler) {
        reg(path, categoryKey, () -> AddonI18n.tr(nameKey), iconItem, color, handler);
    }

    private static void reg(String path, String categoryKey, Supplier<String> name,
                            String iconItem, int color, Consumer<Minecraft> handler) {
        ActionWheelActionRegistry.register(
                new ResourceLocation(NfrUiEnhancements.MOD_ID, path),
                () -> AddonI18n.tr(categoryKey),
                name, iconItem, color, handler);
    }

    private static void notifyPlayer(Minecraft mc, String message) {
        if (mc != null && mc.ingameGUI != null) {
            mc.ingameGUI.getChatGUI().printChatMessage(new TextComponentString(message));
        }
    }
}
