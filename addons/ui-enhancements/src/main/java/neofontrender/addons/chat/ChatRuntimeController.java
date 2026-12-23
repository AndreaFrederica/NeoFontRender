package neofontrender.addons.chat;

import mnm.mods.tabbychat.TabbyChat;
import mnm.mods.tabbychat.core.GuiNewChatTC;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiNewChat;
import neofontrender.addons.mixin.tabbychat.IGuiIngame;

import java.util.ArrayList;
import java.util.List;

/** Applies the enhanced-chat master switch to the live GuiIngame instance. */
public final class ChatRuntimeController {
    private ChatRuntimeController() {}

    public static boolean embeddedActive() { return activeEmbeddedBackend() != null; }

    static GuiNewChatTC activeEmbeddedBackend() {
        if (!connected || !EnhancedChatConfigAccess.tabbedChatEnabled()) return null;
        Minecraft mc = Minecraft.getMinecraft();
        GuiNewChatTC managed = TabbyChat.getInstance().getChatGui();
        return mc.ingameGUI != null && mc.ingameGUI.getChatGUI() == managed ? managed : null;
    }

    private static GuiNewChat observed;
    private static boolean connected;

    public static void onJoin() {
        connected = true;
        observed = null;
        // Join history is already scheduled by ChatHistoryManager.connected().
        reconcile(false);
    }

    public static void onQuit() {
        connected = false;
        observed = null;
        ChatHudWindowController.INSTANCE.clearQueue();
        ChatTrace.clear();
    }

    // Observe identity transitions, not repeated installation attempts every frame.
    static void checkBackend(Minecraft mc) {
        if (!connected || mc.world == null || mc.ingameGUI == null) return;
        GuiNewChat current = mc.ingameGUI.getChatGUI();
        if (current == observed) return;
        reconcile(true);
    }
    static void sync() { reconcile(true); }

    private static void reconcile(boolean restore) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!mc.isCallingFromMinecraftThread()) {
            mc.addScheduledTask(() -> reconcile(restore));
            return;
        }
        if (ExternalChatCompat.tabbyChatLoaded() || mc.ingameGUI == null) return;
        GuiNewChat current = mc.ingameGUI.getChatGUI();
        GuiNewChatTC managed = TabbyChat.getInstance().getChatGui();
        if (current == null || managed == null) return;
        boolean wantTabbed = EnhancedChatConfigAccess.tabbedChatEnabled(false);
        ChatBackendPolicy.Action action = ChatBackendPolicy.choose(wantTabbed, current == managed,
                current.getClass() == GuiNewChat.class, current.getClass() == GuiNewChatTC.class);
        if (ChatTrace.ENABLED) TabbyChat.getLogger().info(
                "[ChatTrace] enabled={} tabbed={} installed={} managed={} action={}",
                EnhancedChatConfig.enabled, wantTabbed, ChatTrace.identity(current), ChatTrace.identity(managed), action);
        observed = current;
        if (action == ChatBackendPolicy.Action.KEEP || action == ChatBackendPolicy.Action.EXTERNAL) return;
        GuiNewChat replacement = wantTabbed ? managed : new GuiNewChat(mc);
        // Never import another server's sent history during login.
        if (restore) {
            List<String> sent = new ArrayList<>(current.getSentMessages());
            replacement.getSentMessages().clear();
            replacement.getSentMessages().addAll(sent);
        }
        ((IGuiIngame) mc.ingameGUI).setPersistantChatGUI(replacement);
        // If another mod immediately restores the displaced object, do not fight it.
        ChatHudWindowController.INSTANCE.clearQueue();
        if (restore) {
            if (wantTabbed) ChatSourceChannels.sync();
            ChatHistoryManager.INSTANCE.scheduleRestore();
        }
    }

    static void refreshLayout() {
        if (ExternalChatCompat.tabbyChatLoaded()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.ingameGUI == null) return;
        GuiNewChat current = mc.ingameGUI.getChatGUI();
        if (current instanceof GuiNewChatTC) {
            ((GuiNewChatTC) current).getChatManager().getChatBox().getChatArea().markDirty();
        } else {
            current.refreshChat();
        }
    }
}
