package mnm.mods.tabbychat.core;

import neofontrender.addons.chat.ChatTrace;
import com.google.common.collect.Sets;
import com.google.common.eventbus.EventBus;
import com.google.common.util.concurrent.Runnables;
import mnm.mods.tabbychat.ChatChannel;
import mnm.mods.tabbychat.ChatManager;
import mnm.mods.tabbychat.TabbyChat;
import mnm.mods.tabbychat.api.Channel;
import mnm.mods.tabbychat.api.ChannelStatus;
import mnm.mods.tabbychat.api.events.ChatMessageEvent.ChatReceivedEvent;
import mnm.mods.tabbychat.api.gui.ChatScreen;
import mnm.mods.tabbychat.gui.ChatBox;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.client.gui.ScaledResolution;
import neofontrender.addons.chat.ChatHistoryManager;
import neofontrender.addons.chat.ChatAnimationController;
import neofontrender.addons.chat.ChatMessageMetadataRegistry;
import neofontrender.addons.chat.ChatSourceChannels;
import neofontrender.addons.chat.ChatHudWindowController;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.text.ITextComponent;
import net.minecraftforge.common.MinecraftForge;
import org.lwjgl.input.Mouse;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nonnull;

public class GuiNewChatTC extends GuiNewChat implements ChatScreen {

    private static GuiNewChatTC instance;

    private Minecraft mc;

    private TabbyChat tc = TabbyChat.getInstance();
    private ChatManager chat;
    private EventBus bus;

    private int prevScreenWidth;
    private int prevScreenHeight;

    public GuiNewChatTC(Minecraft minecraft, ChatManager manager) {
        super(minecraft);
        mc = minecraft;
        chat = manager;
        bus = new EventBus();
        instance = this;

        this.prevScreenHeight = mc.displayHeight;
    }

    public static GuiNewChat getInstance() {
        return instance;
    }

    @Override
    public void refreshChat() {
        chat.getChatBox().updateComponent();
    }

    @Override
    public void clearChatMessages(boolean sent) {
        checkThread(() -> {
            chat.clearMessages();
            if (sent) {
                this.getSentMessages().clear();
            }
        }).run();
    }

    @Override
    public void drawChat(int i) {
        ChatHudWindowController.INSTANCE.queue(this, i);
    }

    public void nfrUi$drawChatSurface(int i) {
        if (prevScreenHeight != mc.displayHeight || prevScreenWidth != mc.displayWidth) {

            chat.getChatBox().onScreenHeightResize(prevScreenWidth, prevScreenHeight, mc.displayWidth, mc.displayHeight);

            prevScreenWidth = mc.displayWidth;
            prevScreenHeight = mc.displayHeight;
        }

//        if (getChatOpen())
//            return;

        ChatBox chatbox = chat.getChatBox();
        // This also detects GUI/chat scale changes and settles resolution profiles without disk IO per frame.
        neofontrender.addons.chat.ChatLayoutMemoryController.frame(chatbox);
        float scale = chatbox.getScale();

        GlStateManager.pushMatrix();
        try {
            GlStateManager.scale(scale, scale, 1.0F);
            GlStateManager.translate(chatbox.getBounds().x, chatbox.getBounds().y, 0.0F);

            // getEventX/Y only describes the last queued mouse event and becomes stale while the
            // pointer is stationary. Hover rendering needs the current cursor converted from
            // display pixels into this scaled ChatBox's local coordinate system every frame.
            ScaledResolution resolution = new ScaledResolution(mc);
            int screenMouseX = Mouse.getX() * resolution.getScaledWidth() / mc.displayWidth;
            int screenMouseY = resolution.getScaledHeight()
                    - Mouse.getY() * resolution.getScaledHeight() / mc.displayHeight - 1;
            mnm.mods.util.ILocation actual = chatbox.getActualLocation();
            float actualScale = Math.max(0.01F, chatbox.getScale());
            int mouseX = Math.round((screenMouseX - actual.getXPos()) / actualScale);
            int mouseY = Math.round((screenMouseY - actual.getYPos()) / actualScale);
            chatbox.drawComponent(mouseX, mouseY);
        } finally {
            GlStateManager.popMatrix();
        }
    }

    @Override
    public void printChatMessageWithOptionalDeletion(ITextComponent ichat, int id) {
        checkThread(() -> this.addMessage(ichat, id)).run();
    }

    public void addMessage(ITextComponent ichat, int id) {
        ChatTrace.stage(ichat, "embedded-receive");
        ITextComponent received = ichat;
        // chat listeners
        ChatReceivedEvent chatevent = new ChatReceivedEvent(ichat, id);
        chatevent.channels.add(ChatChannel.DEFAULT_CHANNEL);
        MinecraftForge.EVENT_BUS.post(chatevent);
        // chat filters
        ichat = chatevent.text;
        ChatMessageMetadataRegistry.copy(received, ichat);
        ChatSourceChannels.route(chatevent, ichat);
        id = chatevent.id;
        if (ichat == null || ichat.getUnformattedText().isEmpty()) {
            ChatTrace.stage(received, "filtered-or-empty");
        } else {
            ChatAnimationController.messageAdded();
            // GuiNewChatTC overrides the vanilla method targeted by NFR's base mixin. Record the
            // post-filter component here; replay is suppressed by ChatHistoryManager itself.
            ChatHistoryManager.INSTANCE.recordReceived(ichat, id);
            if (id != 0) {
                // send removable msg to current channel
                chatevent.channels.clear();
                chatevent.channels.add(this.chat.getActiveChannel());
            }
            if (chatevent.channels.contains(ChatChannel.DEFAULT_CHANNEL) && chatevent.channels.size() > 1
                    && !tc.serverSettings.general.useDefaultTab.get()) {
                chatevent.channels.remove(ChatChannel.DEFAULT_CHANNEL);
            }
            boolean msg = !chatevent.channels.contains(this.chat.getActiveChannel());
            final Set<String> ignored = Sets.newHashSet(this.tc.serverSettings.general.ignoredChannels.get());
            Set<Channel> channels = chatevent.channels.stream()
                    .filter(it -> !ignored.contains(it.getName()))
                    .collect(Collectors.toSet());
            if (ChatTrace.ENABLED) ChatTrace.stage(ichat, "routed count=" + channels.size()
                    + " active=" + channels.contains(chat.getActiveChannel()));
            for (Channel channel : channels) {
                channel.addMessage(ichat, id);
                if (msg) {
                    channel.setStatus(ChannelStatus.UNREAD);
                }
            }
            TabbyChat.getLogger().info("[CHAT] " + ichat.getUnformattedText());
            this.chat.getChatBox().updateComponent();
        }
    }

    /** Restores persisted history without replaying receive events, filters, alerts or animation. */
    public void nfrUi$restoreMessage(ITextComponent ichat, int id, boolean logMessage) {
        ChatReceivedEvent route = new ChatReceivedEvent(ichat, id);
        route.channels.add(ChatChannel.DEFAULT_CHANNEL);
        ChatSourceChannels.route(route, ichat);
        if (route.channels.contains(ChatChannel.DEFAULT_CHANNEL) && route.channels.size() > 1
                && !tc.serverSettings.general.useDefaultTab.get()) {
            route.channels.remove(ChatChannel.DEFAULT_CHANNEL);
        }
        final Set<String> ignored = Sets.newHashSet(this.tc.serverSettings.general.ignoredChannels.get());
        for (Channel channel : route.channels) {
            if (ignored.contains(channel.getName()) || !(channel instanceof ChatChannel)) continue;
            if (!chat.getChannels().contains(channel)) chat.addChannel(channel);
            ((ChatChannel) channel).restoreMessage(ichat, id);
        }
        if (logMessage) {
            String text = ichat.getUnformattedText().replace("\r", "\\r").replace("\n", "\\n");
            TabbyChat.getLogger().info("[CHAT] " + text);
            tc.logRestoredMessage(ichat);
        }
    }

    @Override
    public void deleteChatLine(int id) {
        checkThread(() -> chat.removeMessages(id)).run();
    }

    private Runnable checkThread(Runnable runnable) {
        if (!mc.isCallingFromMinecraftThread()) {
            mc.addScheduledTask(runnable);
            TabbyChat.getLogger().warn("Tried to modify chat from thread {}. To prevent a crash, it has been scheduled on the main thread.", Thread.currentThread().getName(), new Exception());
            return Runnables.doNothing();
        }
        return runnable;
    }

    @Override
    public void resetScroll() {
        chat.getChatBox().getChatArea().resetScroll();
        super.resetScroll();
    }

    @Nonnull
    @Override
    public List<String> getSentMessages() {
        return super.getSentMessages();
    }

    public ChatManager getChatManager() {
        return chat;
    }

    public String nfrUi$avatarAtScreen(int x, int y) {
        return chat.getChatBox().getChatArea().nfrUi$avatarAtScreen(x, y);
    }

    @Override
    public ITextComponent getChatComponent(int clickX, int clickY) {
        return chat.getChatBox().getChatArea().getChatComponent(clickX, clickY);
    }

    @Override
    public int getChatHeight() {
        return chat.getChatBox().getChatArea().getBounds().height;
    }

    @Override
    public int getChatWidth() {
        return chat.getChatBox().getChatArea().getBounds().width;
    }

    @Override
    public EventBus getBus() {
        return bus;
    }

}
