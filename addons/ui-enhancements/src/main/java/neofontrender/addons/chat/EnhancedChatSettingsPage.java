package neofontrender.addons.chat;

import com.cleanroommc.modularui.api.widget.IWidget;
import neofontrender.addons.tooltips.AddonI18n;
import neofontrender.addons.ui.NfrUiEnhancements;
import neofontrender.addons.ui.UiFeatures;
import neofontrender.api.client.settings.NfrFeature;
import neofontrender.api.client.settings.NfrSettingsPage;
import neofontrender.api.client.settings.NfrSettingsPageContext;
import neofontrender.api.client.settings.NfrSettingsPageSession;
import neofontrender.client.gui.component.base.NfrOptionsGrid;
import neofontrender.client.gui.component.business.NfrSettingsControls;
import neofontrender.client.gui.views.NfrContentView;

import java.util.Arrays;

/** General chat behavior. Rules and visual options live on their own focused pages. */
final class EnhancedChatSettingsPage implements NfrSettingsPage {
    @Override public String id() { return NfrUiEnhancements.MOD_ID + ":enhanced_chat"; }
    @Override public String titleKey() { return "neofontrender_ui_enhancements.gui.chat.category"; }
    @Override public String title() { return AddonI18n.tr(titleKey()); }
    @Override public int order() { return 1040; }
    @Override public NfrSettingsPageSession createSession() { return new Session(); }

    private static final class Session implements NfrSettingsPageSession {
        private final boolean enabled = EnhancedChatConfig.enabled;
        private final boolean tabbed = EnhancedChatConfig.tabbedChat;
        private final boolean extended = EnhancedChatConfig.extendedHistory;
        private final int limit = EnhancedChatConfig.maxMessages;
        private final boolean persistence = EnhancedChatConfig.persistence;
        private final boolean received = EnhancedChatConfig.persistReceived;
        private final boolean sent = EnhancedChatConfig.persistSent;
        private final boolean logRestored = EnhancedChatConfig.logRestoredHistory;
        private final boolean search = EnhancedChatConfig.messageSearch;
        private final boolean commandCompletion = EnhancedChatConfig.commandCompletion;
        private final String completionEngine = EnhancedChatConfig.completionEngine;
        private final String completionDisplay = EnhancedChatConfig.completionDisplay;
        private final boolean privateCommandBlock = EnhancedChatConfig.privateCommandBlock;
        private final boolean copySelection = EnhancedChatConfig.copySelection;
        private final boolean copyFormattingCodes = EnhancedChatConfig.copyFormattingCodes;
        private final boolean ampersandFormatting = EnhancedChatConfig.ampersandFormatting;
        private final boolean allowSectionSignInput = EnhancedChatConfig.allowSectionSignInput;
        private final boolean sourcePreview = EnhancedChatConfig.sourcePreview;
        private final boolean forceServerTranslations = EnhancedChatConfig.salutationForceServerTranslations;
        private final boolean disableSalutationOverride = EnhancedChatConfig.salutationDisableOverride;

        @Override public java.util.List<NfrFeature> features() {
            return java.util.List.of(
                    UiFeatures.toggle(NfrFeature.Group.CHAT, "gui.chat.category", "tooltip.chat.enabled",
                            () -> EnhancedChatConfig.enabled, value -> EnhancedChatConfig.enabled = value),
                    UiFeatures.toggle(NfrFeature.Group.CHAT, "gui.tabby.category", "tooltip.chat.tabbed",
                            () -> EnhancedChatConfig.tabbedChat, value -> EnhancedChatConfig.tabbedChat = value)
                            .withDetailsPage(NfrUiEnhancements.MOD_ID + ":tabbed_chat"),
                    UiFeatures.toggle(NfrFeature.Group.CHAT, "gui.chat.search", "tooltip.chat.search",
                            () -> EnhancedChatConfig.messageSearch, value -> EnhancedChatConfig.messageSearch = value),
                    UiFeatures.toggle(NfrFeature.Group.CHAT, "gui.chat.command_completion", "tooltip.chat.command_completion",
                            () -> EnhancedChatConfig.commandCompletion, value -> EnhancedChatConfig.commandCompletion = value));
        }

        @Override public IWidget createView(NfrSettingsPageContext context) {
            NfrSettingsControls c = context.controls();
            NfrOptionsGrid core = c.grid()
                    .add(c.toggleText(() -> tr("gui.chat.enabled"), () -> tr("tooltip.chat.enabled"),
                            () -> EnhancedChatConfig.enabled, value -> EnhancedChatConfig.enabled = value))
                    .add(c.toggleText(() -> tr("gui.chat.tabbed"), () -> tr("tooltip.chat.tabbed"),
                            () -> EnhancedChatConfig.tabbedChat, value -> EnhancedChatConfig.tabbedChat = value))
                    .add(c.toggleText(() -> tr("gui.chat.search"), () -> tr("tooltip.chat.search"),
                            () -> EnhancedChatConfig.messageSearch, value -> EnhancedChatConfig.messageSearch = value))
                    .add(c.toggleText(() -> tr("gui.chat.command_completion"),
                            () -> tr("tooltip.chat.command_completion"),
                            () -> EnhancedChatConfig.commandCompletion,
                            value -> EnhancedChatConfig.commandCompletion = value))
                    .add(c.dropdownText("chat_completion_engine", () -> tr("gui.chat.completion_engine"),
                            CommandCompletionOptions::engine, value -> EnhancedChatConfig.completionEngine = value,
                            CommandCompletionOptions.engines(), value -> tr("gui.chat.completion_option." + value)).size(260, 24))
                    .add(c.dropdownText("chat_completion_display", () -> tr("gui.chat.completion_display"),
                            CommandCompletionOptions::display, value -> EnhancedChatConfig.completionDisplay = value,
                            CommandCompletionOptions.displays(), value -> tr("gui.chat.completion_option." + value)).size(260, 24))
                    .add(c.toggleText(() -> tr("gui.chat.private_command_block"),
                            () -> tr("tooltip.chat.private_command_block"),
                            () -> EnhancedChatConfig.privateCommandBlock,
                            value -> EnhancedChatConfig.privateCommandBlock = value))
                    .add(c.toggleText(() -> tr("gui.chat.salutation_force_server_translations"),
                            () -> tr("tooltip.chat.salutation_force_server_translations"),
                            () -> EnhancedChatConfig.salutationForceServerTranslations,
                            value -> EnhancedChatConfig.salutationForceServerTranslations = value))
                    .add(c.toggleText(() -> tr("gui.chat.salutation_disable_override"),
                            () -> tr("tooltip.chat.salutation_disable_override"),
                            () -> EnhancedChatConfig.salutationDisableOverride,
                            value -> EnhancedChatConfig.salutationDisableOverride = value))
                    .add(c.toggleText(() -> tr("gui.chat.allow_section_sign"),
                            () -> tr("tooltip.chat.allow_section_sign"),
                            () -> EnhancedChatConfig.allowSectionSignInput,
                            value -> EnhancedChatConfig.allowSectionSignInput = value))
                    .add(c.toggleText(() -> tr("gui.chat.source_preview"),
                            () -> tr("tooltip.chat.source_preview"),
                            () -> EnhancedChatConfig.sourcePreview,
                            value -> EnhancedChatConfig.sourcePreview = value));
            NfrOptionsGrid history = c.grid()
                    .add(c.toggleText(() -> tr("gui.chat.extended_history"), () -> tr("tooltip.chat.extended_history"),
                            () -> EnhancedChatConfig.extendedHistory, value -> EnhancedChatConfig.extendedHistory = value))
                    .add(c.dropdownText("chat_history_limit", () -> tr("gui.chat.history_limit"),
                            () -> Integer.toString(EnhancedChatConfig.maxMessages),
                            value -> EnhancedChatConfig.maxMessages = Integer.parseInt(value),
                            Arrays.asList("100", "500", "1000", "4096", "8192", "16384", "32767"), value -> value)
                            .size(260, 24))
                    .add(c.toggleText(() -> tr("gui.chat.persistence"), () -> tr("tooltip.chat.persistence"),
                            () -> EnhancedChatConfig.persistence, value -> EnhancedChatConfig.persistence = value))
                    .add(c.toggleText(() -> tr("gui.chat.persist_received"), () -> tr("tooltip.chat.persist_received"),
                            () -> EnhancedChatConfig.persistReceived, value -> EnhancedChatConfig.persistReceived = value))
                    .add(c.toggleText(() -> tr("gui.chat.persist_sent"), () -> tr("tooltip.chat.persist_sent"),
                            () -> EnhancedChatConfig.persistSent, value -> EnhancedChatConfig.persistSent = value))
                    .add(c.toggleText(() -> tr("gui.chat.log_restored_history"),
                            () -> tr("tooltip.chat.log_restored_history"),
                            () -> EnhancedChatConfig.logRestoredHistory,
                            value -> EnhancedChatConfig.logRestoredHistory = value));
            NfrOptionsGrid copying = c.grid()
                    .add(c.toggleText(() -> tr("gui.chat.copy_selection"), () -> tr("tooltip.chat.copy_selection"),
                            () -> EnhancedChatConfig.copySelection, value -> EnhancedChatConfig.copySelection = value))
                    .add(c.toggleText(() -> tr("gui.chat.copy_formatting"), () -> tr("tooltip.chat.copy_formatting"),
                            () -> EnhancedChatConfig.copyFormattingCodes,
                            value -> EnhancedChatConfig.copyFormattingCodes = value))
                    .add(c.toggleText(() -> tr("gui.chat.copy_ampersand"), () -> tr("tooltip.chat.copy_ampersand"),
                            () -> EnhancedChatConfig.ampersandFormatting,
                            value -> EnhancedChatConfig.ampersandFormatting = value));
            return new PageView(core, history, copying);
        }

        @Override public void apply() { EnhancedChatConfig.save(); }

        @Override public void cancel() {
            EnhancedChatConfig.enabled = enabled;
            EnhancedChatConfig.tabbedChat = tabbed;
            EnhancedChatConfig.extendedHistory = extended;
            EnhancedChatConfig.maxMessages = limit;
            EnhancedChatConfig.persistence = persistence;
            EnhancedChatConfig.persistReceived = received;
            EnhancedChatConfig.persistSent = sent;
            EnhancedChatConfig.logRestoredHistory = logRestored;
            EnhancedChatConfig.messageSearch = search;
            EnhancedChatConfig.commandCompletion = commandCompletion;
            EnhancedChatConfig.completionEngine = completionEngine;
            EnhancedChatConfig.completionDisplay = completionDisplay;
            EnhancedChatConfig.privateCommandBlock = privateCommandBlock;
            EnhancedChatConfig.copySelection = copySelection;
            EnhancedChatConfig.copyFormattingCodes = copyFormattingCodes;
            EnhancedChatConfig.ampersandFormatting = ampersandFormatting;
            EnhancedChatConfig.allowSectionSignInput = allowSectionSignInput;
            EnhancedChatConfig.sourcePreview = sourcePreview;
            EnhancedChatConfig.salutationForceServerTranslations = forceServerTranslations;
            EnhancedChatConfig.salutationDisableOverride = disableSalutationOverride;
        }
    }

    private static String tr(String key) { return AddonI18n.tr("neofontrender_ui_enhancements." + key); }

    private static final class PageView extends NfrContentView<PageView> {
        private PageView(NfrOptionsGrid core, NfrOptionsGrid history, NfrOptionsGrid copying) {
            super(section(core, core::preferredHeight), section(history, history::preferredHeight),
                    section(copying, copying::preferredHeight));
        }
    }
}
