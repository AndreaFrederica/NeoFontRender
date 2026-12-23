package neofontrender.client.gui;

import cc.sirrus.modernconfig.ui.widget.LayerSwitchPill;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.event.InputModifiers;
import com.cleanroommc.modularui.api.layout.ILayoutWidget;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.factory.ClientGUI;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import neofontrender.NeoFontRender;
import neofontrender.api.config.NfrConfigFile;
import neofontrender.client.gui.component.base.NfrSettingsSearch;
import cc.sirrus.modernconfig.ui.widget.SettingsTheme;
import cc.sirrus.modernconfig.ui.widget.SettingsActions;
import net.minecraft.util.ResourceLocation;
import neofontrender.client.gui.component.base.NfrStringValue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import neofontrender.client.gui.component.base.NfrScrollablePane;
import neofontrender.client.NeofontrenderBranding;
import neofontrender.client.gui.component.business.NfrSettingsControls;
import neofontrender.client.gui.component.business.NfrSettingsFooter;
import neofontrender.client.gui.component.business.NfrSettingsTabs;
import neofontrender.client.gui.layouts.NfrSettingsLayout;
import neofontrender.client.gui.model.NfrSettingsDraft;
import neofontrender.client.gui.pages.NfrSettingsPage;
import neofontrender.client.gui.pages.NfrSettingsRoute;
import neofontrender.client.gui.views.NfrAboutSettingsView;
import neofontrender.client.gui.views.NfrAdvancedSettingsView;
import neofontrender.client.gui.views.NfrCacheSettingsView;
import neofontrender.client.gui.views.NfrBenchmarkSettingsView;
import neofontrender.client.gui.views.NfrCompatibilitySettingsView;
import neofontrender.client.gui.views.NfrFixesSettingsView;
import neofontrender.client.gui.views.NfrFontSettingsView;
import neofontrender.client.gui.views.NfrFeaturesView;
import neofontrender.client.gui.views.NfrGeneralSettingsView;
import neofontrender.client.gui.views.NfrGlobalSearchView;
import neofontrender.client.gui.views.NfrLaboratorySettingsView;
import neofontrender.client.gui.views.NfrLicensesSettingsView;
import neofontrender.client.gui.views.NfrPerformanceSettingsView;
import neofontrender.client.gui.views.NfrRenderingSettingsView;
import neofontrender.client.gui.views.NfrShadowSettingsView;
import neofontrender.api.client.settings.NfrFeature;
import neofontrender.api.client.settings.NfrSettingsPageContext;
import neofontrender.api.client.settings.NfrSettingsPageRegistry;
import neofontrender.api.client.settings.NfrSettingsPageSession;
import neofontrender.api.client.settings.NfrSettingsSection;
import neofontrender.api.client.settings.NfrSettingsSectionContribution;
import neofontrender.api.client.settings.NfrSettingsSectionRegistry;
import neofontrender.api.client.settings.NfrSettingsSectionSession;
import neofontrender.core.config.NeofontrenderConfig;
import neofontrender.core.font.FontManager;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

/** Settings entry point and route controller. Page content lives under {@code gui.views}. */
@SideOnly(Side.CLIENT)
public final class NeofontrenderConfigScreen {
    private static GuiScreen returnScreen;

    private NeofontrenderConfigScreen() {}

    public static void open() {
        open(null);
    }

    public static void open(GuiScreen parent) {
        ClientGUI.open(createConfigScreen(parent, Route.builtin(NfrSettingsRoute.FONT)));
    }

    public static GuiScreen createConfigGui(GuiScreen parent, NfrSettingsRoute initialRoute) {
        return new ForgeConfigBridge(parent, createConfigScreen(parent,
                Route.builtin(initialRoute == null ? NfrSettingsRoute.FONT : initialRoute)));
    }

    public static GuiScreen createConfigGui(GuiScreen parent, String extensionPageId) {
        return new ForgeConfigBridge(parent, createConfigScreen(parent, extensionPageId, null));
    }

    public static GuiScreen createConfigGuiForNamespace(GuiScreen parent, String extensionNamespace) {
        return new ForgeConfigBridge(parent, createConfigScreen(parent, null, extensionNamespace));
    }

    private static ModularScreen createConfigScreen(GuiScreen parent, Route initialRoute) {
        returnScreen = parent;
        ScreenSession session = new ScreenSession(new NfrSettingsDraft());
        return createScreen(session, initialRoute).openParentOnClose(parent != null);
    }

    private static ModularScreen createConfigScreen(GuiScreen parent, String extensionPageId,
                                                     String extensionNamespace) {
        returnScreen = parent;
        ScreenSession session = new ScreenSession(new NfrSettingsDraft());
        return createScreen(session, initialExtensionRoute(session, extensionPageId, extensionNamespace))
                .openParentOnClose(parent != null);
    }

    private static Route initialExtensionRoute(ScreenSession session, String pageId, String namespace) {
        for (neofontrender.api.client.settings.NfrSettingsPage page : session.extensionPages) {
            if (pageId != null && pageId.equals(page.id())) return Route.extension(page);
            if (pageId == null && namespace != null && page.id().startsWith(namespace + ":")) {
                return Route.extension(page);
            }
        }
        return Route.builtin(NfrSettingsRoute.FONT);
    }

    static void openWelcome(GuiScreen parent, Runnable markShown) {
        returnScreen = parent;
        NfrSettingsSearch.query("");
        ScreenSession session = new ScreenSession(new NfrSettingsDraft(), true);
        session.markShown = markShown;
        openRoute(session, Route.builtin(NfrSettingsRoute.FEATURES));
    }

    private static void openRoute(ScreenSession session, Route route) {
        if (route.builtin == NfrSettingsRoute.FEATURES && session.fromFeatures) {
            NfrSettingsSearch.query(session.featureFilter);
            session.fromFeatures = false;
        }
        ClientGUI.open(createScreen(session, route));
    }

    private static NfrFeaturesView featureView(ScreenSession session) {
        var links = session.features.links();
        return new NfrFeaturesView(List.copyOf(links.keySet()), feature -> links.get(feature).title(),
                (feature, scroll) -> {
                    Route target = links.get(feature);
                    session.featureTarget = feature;
                    session.featureScroll = scroll;
                    session.featureFilter = NfrSettingsSearch.query();
                    session.fromFeatures = true;
                    session.features.editDetails();
                    session.collapsed.remove(target.extension == null ? "neofontrender"
                            : target.extension.id().split(":", 2)[0]);
                    NfrSettingsSearch.query("");
                    openRoute(session, target);
                }, session.featureScroll);
    }

    private static void cancel(ScreenSession session) {
        if (!session.features.staged()) {
            session.draft.restoreOriginal();
            session.cancelExtensions();
            reloadFontManager();
        }
        NfrSettingsSearch.query("");
        closeToParent();
    }

    private static void confirm(ScreenSession session) {
        if (session.features.staged()) session.features.saveChoices();
        else apply(session);
        NfrSettingsSearch.query("");
        closeToParent();
    }

    private static ModularPanel buildPanel(ScreenSession session, Route route) {
        boolean welcome = session.welcome && route.builtin == NfrSettingsRoute.FEATURES;
        ModularPanel panel = new ModularPanel(welcome ? "feature_setup" : "font_config_" + route.panelId())
                .relativeToScreen()
                .full();
        if (session.draft.sodiumSettings || Minecraft.getMinecraft().world == null) {
            panel.disableThemeBackground(true);
            panel.disableHoverThemeBackground(true);
        }
        if (welcome) {
            panel.child(new NfrWelcomeLayout(featureView(session), () -> cancel(session), () -> confirm(session))
                    .relativeToParent().full());
        } else {
            panel.child(new NfrSettingsPage(buildLayout(session, route)).relativeToParent().full());
        }
        return panel;
    }

    private static NfrSettingsLayout buildLayout(ScreenSession session, Route route) {
        NfrSettingsDraft draft = session.draft;
        TextWidget title = new TextWidget(IKey.str(NeofontrenderBranding.displayName()
                + (route.isFont() ? "" : " / " + route.title())))
                .alignment(Alignment.CenterLeft)
                .color(0xFFFFFF);
        NfrSettingsTabs tabs = tabs(session, route);
        NfrScrollablePane tabsPane = new NfrScrollablePane(tabs);
        NfrSettingsControls controls = new NfrSettingsControls(draft, () -> preview(draft),
                id -> reloadAndOpen(session, NfrSettingsRoute.byId(id)));
        controls.revealFeature(session.featureTarget);
        IWidget view = view(session, route, controls);
        session.featureTarget = null;
        IWidget auxiliary = session.fromFeatures
                ? controls.action("neofontrender.gui.category.features", 80, 20,
                        () -> openRoute(session, Route.builtin(NfrSettingsRoute.FEATURES)))
                : route.isFont()
                ? controls.action("neofontrender.gui.button.preview", 90, 20, () -> preview(draft))
                : controls.action("neofontrender.gui.button.back", 80, 20,
                        () -> openRoute(session, Route.builtin(NfrSettingsRoute.FONT)));
        NfrSettingsFooter footer = new NfrSettingsFooter(draft.sodiumSettings, auxiliary,
                controls.action(() -> I18n.format("neofontrender.gui.settings_theme",
                        draft.sodiumSettings ? "Sodium" : "Legacy"), 105, 20, () -> {
                    draft.categoryScroll = tabsPane.getScrollY();
                    draft.sodiumSettings = !draft.sodiumSettings;
                    openRoute(session, route);
                }),
                new SettingsActions(() -> cancel(session), () -> {
                    apply(session);
                    // The next Cancel must restore the newly applied values, including addon snapshots.
                    NfrSettingsDraft next = new NfrSettingsDraft();
                    next.categoryScroll = tabsPane.getScrollY();
                    next.fontTarget = draft.fontTarget;
                    next.fontSource = draft.fontSource;
                    next.search = draft.search;
                    ScreenSession fresh = new ScreenSession(next, session.welcome);
                    fresh.fromFeatures = session.fromFeatures;
                    fresh.featureFilter = session.featureFilter;
                    fresh.featureScroll = session.featureScroll;
                    if (fresh.fromFeatures) fresh.features.editDetails();
                    fresh.collapsed.addAll(session.collapsed);
                    openRoute(fresh, route.extension == null ? route : initialExtensionRoute(fresh, route.extension.id(), null));
                }, () -> confirm(session), draft::hasChanges), null);
        final NfrSettingsLayout[] holder = new NfrSettingsLayout[1];
        TextFieldWidget searchField = new TextFieldWidget()
                .autoUpdateOnChange(route.builtin == NfrSettingsRoute.FEATURES)
                .hintText(draft.sodiumSettings ? tr("neofontrender.gui.filter_hint")
                        : I18n.format("modernconfig.search.hint").equals("modernconfig.search.hint")
                        ? "Search..." : I18n.format("modernconfig.search.hint"))
                .value(new NfrStringValue(
                        NfrSettingsSearch::query,
                        q -> {
                            NfrSettingsSearch.query(q);
                            if (holder[0] != null) relayoutSubtree(holder[0]);
                        }));
        LayerSwitchPill layerSwitch = new LayerSwitchPill(
                NfrConfigFile::activeLayer,
                layer -> {
                    NfrConfigFile.setActiveLayer(layer);
                    openRoute(session, route);
                },
                NfrConfigFile::activePathFor);
        NfrSettingsLayout layout = new NfrSettingsLayout(draft.sodiumSettings ? null : title, searchField, layerSwitch,
                tabsPane, view, footer, tabs::preferredHeight, draft.categoryScroll, tabs::initialScroll);
        holder[0] = layout;
        return layout;
    }

    private static void relayoutSubtree(IWidget widget) {
        if (widget == null) return;
        if (widget instanceof ILayoutWidget) {
            ((ILayoutWidget) widget).layoutWidgets();
        }
        for (IWidget child : widget.getChildren()) {
            relayoutSubtree(child);
        }
    }

    private static IWidget view(ScreenSession screen, Route selected, NfrSettingsControls controls) {
        NfrSettingsDraft draft = screen.draft;
        if (selected.extension != null) {
            NfrSettingsPageSession session = screen.extensionSessions.get(selected.extension.id());
            NfrSettingsControls extensionControls = new NfrSettingsControls(draft, session::preview,
                    id -> reloadAndOpen(screen, NfrSettingsRoute.byId(id))).trackExtension(selected.extension.id());
            extensionControls.revealFeature(screen.featureTarget);
            return session.createView(new NfrSettingsPageContext(extensionControls,
                    () -> openRoute(screen, selected)));
        }
        NfrSettingsRoute route = selected.builtin;
        switch (route) {
            case FEATURES:
                return featureView(screen);
            case SEARCH:
                return buildGlobalSearchView(screen, controls);
            case FONT:
                return new NfrFontSettingsView(draft, controls, () -> preview(draft),
                        () -> reloadAndOpen(screen, NfrSettingsRoute.FONT),
                        NeofontrenderConfigScreen::openFontFolder);
            case GENERAL:
                return new NfrGeneralSettingsView(draft, controls, route.id);
            case RENDERING:
                return new NfrRenderingSettingsView(draft, controls);
            case PERFORMANCE:
                return new NfrPerformanceSettingsView(draft, controls);
            case ADVANCED:
                return new NfrAdvancedSettingsView(draft, controls);
            case CACHE:
                return new NfrCacheSettingsView(draft, controls);
            case BENCHMARK:
                return new NfrBenchmarkSettingsView(draft, controls);
            case SHADOW:
                return new NfrShadowSettingsView(controls);
            case FIXES:
                return new NfrFixesSettingsView(draft, controls,
                        screen.sectionControls(NfrSettingsSection.FIXES, selected));
            case COMPATIBILITY:
                return new NfrCompatibilitySettingsView(draft, controls);
            case LABORATORY:
                return new NfrLaboratorySettingsView(draft, controls,
                        screen.sectionControls(NfrSettingsSection.LABORATORY, selected));
            case ABOUT:
                return new NfrAboutSettingsView(draft);
            case LICENSES:
                return new NfrLicensesSettingsView();
            default:
                throw new IllegalArgumentException("Unsupported settings route: " + route);
        }
    }

    private static IWidget buildGlobalSearchView(ScreenSession screen, NfrSettingsControls controls) {
        List<NfrGlobalSearchView.PageSource> sources = new ArrayList<>();
        for (NfrSettingsRoute route : NfrSettingsRoute.values()) {
            if (route == NfrSettingsRoute.FEATURES || route == NfrSettingsRoute.SEARCH || route == NfrSettingsRoute.FONT
                    || route == NfrSettingsRoute.BENCHMARK || route == NfrSettingsRoute.ABOUT
                    || route == NfrSettingsRoute.LICENSES) {
                continue;
            }
            sources.add(new NfrGlobalSearchView.PageSource(
                    tr(route.titleKey), view(screen, Route.builtin(route), controls)));
        }
        for (neofontrender.api.client.settings.NfrSettingsPage page : screen.extensionPages) {
            try {
                sources.add(new NfrGlobalSearchView.PageSource(
                        page.title(), view(screen, Route.extension(page), controls)));
            } catch (Throwable error) {
                NeoFontRender.LOGGER.warn("Global search skipped extension page '{}'", page.id(), error);
            }
        }
        return new NfrGlobalSearchView(sources, screen.draft.sodiumSettings);
    }

    private static NfrSettingsTabs tabs(ScreenSession session, Route selected) {
        List<NfrSettingsTabs.Tab> items = new ArrayList<>();
        for (NfrSettingsRoute route : NfrSettingsRoute.values()) {
            if (route != NfrSettingsRoute.ABOUT && route != NfrSettingsRoute.LICENSES) {
                addBuiltinTab(items, session, selected, route);
            }
        }
        boolean grouped = session.draft.sodiumSettings;
        if (grouped) {
            addBuiltinTab(items, session, selected, NfrSettingsRoute.ABOUT);
            addBuiltinTab(items, session, selected, NfrSettingsRoute.LICENSES);
        }
        Map<String, List<NfrSettingsTabs.Tab>> extensions = new LinkedHashMap<>();
        for (neofontrender.api.client.settings.NfrSettingsPage page : session.extensionPages) {
            String namespace = page.id().split(":", 2)[0];
            NfrSettingsTabs.Tab tab = new NfrSettingsTabs.Tab(page::title, selected.extension == page,
                    () -> openRoute(session, Route.extension(page)));
            if (grouped) extensions.computeIfAbsent(namespace, key -> new ArrayList<>()).add(tab);
            else items.add(tab);
        }
        if (grouped) {
            items.get(0).group("neofontrender", "NeoFontRender", new ResourceLocation("neofontrender", "logo.png"));
            extensions.forEach((namespace, pages) -> {
                boolean uie = "neofontrender_ui_enhancements".equals(namespace);
                pages.get(0).group(namespace, uie ? "UI Enhancements" : null,
                        uie ? new ResourceLocation(namespace, "logo.png") : null);
                items.addAll(pages);
            });
        } else {
            addBuiltinTab(items, session, selected, NfrSettingsRoute.ABOUT);
            addBuiltinTab(items, session, selected, NfrSettingsRoute.LICENSES);
        }
        return new NfrSettingsTabs(items, scroll -> session.draft.categoryScroll = scroll, session.collapsed);
    }

    private static void addBuiltinTab(List<NfrSettingsTabs.Tab> items, ScreenSession session, Route selected,
                                      NfrSettingsRoute route) {
        items.add(new NfrSettingsTabs.Tab(() -> tr(route.titleKey), selected.builtin == route,
                () -> openRoute(session, Route.builtin(route))));
    }

    private static ModularScreen createScreen(ScreenSession session, Route route) {
        return new ParentBackgroundScreen(buildPanel(session, route), session)
                .useTheme(session.draft.sodiumSettings ? SettingsTheme.SODIUM : SettingsTheme.LEGACY)
                .pausesGame(true);
    }

    private static void reloadAndOpen(ScreenSession session, NfrSettingsRoute route) {
        session.draft.writePreviewToConfig();
        reloadFontManager();
        openRoute(session, Route.builtin(route));
    }

    private static void preview(NfrSettingsDraft draft) {
        if (!draft.enabled || "vanilla".equals(NfrSettingsControls.normalizeEngine(draft.engine))) return;
        draft.writePreviewToConfig();
        reloadFontManager();
    }

    private static void apply(ScreenSession session) {
        session.draft.writeToConfig(true);
        session.applyExtensions();
        reloadFontManager();
    }

    static void applyPage(NfrSettingsPageSession page) {
        try {
            page.apply();
        } catch (RuntimeException | LinkageError error) {
            NeoFontRender.LOGGER.error("Settings page failed to apply, keeping the remaining pages", error);
        }
    }

    private static final class ScreenSession {
        private final java.util.Set<String> collapsed = new java.util.HashSet<>();
        private final NfrSettingsDraft draft;
        private final NfrFeatures features;
        private final boolean welcome;
        private Runnable markShown;
        private boolean fromFeatures;
        private String featureFilter = "";
        private int featureScroll;
        private NfrFeature featureTarget;
        private final List<neofontrender.api.client.settings.NfrSettingsPage> extensionPages;
        private final Map<String, NfrSettingsPageSession> extensionSessions = new LinkedHashMap<>();
        private final List<NfrSettingsSectionContribution> sectionContributions;
        private final Map<String, NfrSettingsSectionSession> sectionSessions = new LinkedHashMap<>();

        private ScreenSession(NfrSettingsDraft draft) {
            this(draft, false);
        }

        private ScreenSession(NfrSettingsDraft draft, boolean welcome) {
            this.draft = draft;
            this.welcome = welcome;
            this.features = new NfrFeatures(draft, welcome);
            this.extensionPages = new ArrayList<>();
            Map<String, Route> routes = new LinkedHashMap<>();
            for (var page : NfrSettingsPageRegistry.snapshot()) {
                try {
                    var session = java.util.Objects.requireNonNull(page.createSession());
                    extensionSessions.put(page.id(), session);
                    extensionPages.add(page);
                    routes.put(page.id(), Route.extension(page));
                } catch (RuntimeException | LinkageError error) {
                    NeoFontRender.LOGGER.warn("Could not load settings page '{}'", page.id(), error);
                }
            }
            for (var page : extensionPages) {
                try {
                    features.addPage(draft, page, extensionSessions.get(page.id()), routes);
                } catch (RuntimeException | LinkageError error) {
                    NeoFontRender.LOGGER.warn("Could not load feature switches for '{}'", page.id(), error);
                }
            }
            this.sectionContributions = new ArrayList<>();
            for (NfrSettingsSection section : NfrSettingsSection.values()) {
                this.sectionContributions.addAll(NfrSettingsSectionRegistry.snapshot(section));
            }
            for (NfrSettingsSectionContribution contribution : sectionContributions) {
                NfrSettingsSectionSession session = contribution.createSession();
                if (session == null) {
                    throw new IllegalStateException(
                            "Settings section contribution returned a null session: "
                                    + contribution.id());
                }
                sectionSessions.put(contribution.id(), session);
            }
        }

        private List<IWidget> sectionControls(NfrSettingsSection section, Route route) {
            List<IWidget> controls = new ArrayList<>();
            for (NfrSettingsSectionContribution contribution : sectionContributions) {
                if (contribution.section() != section) continue;
                NfrSettingsSectionSession session = sectionSessions.get(contribution.id());
                NfrSettingsControls sectionControls = new NfrSettingsControls(draft, session::preview,
                        id -> reloadAndOpen(this, NfrSettingsRoute.byId(id))).trackExtension(contribution.id());
                List<IWidget> created = session.createControls(new NfrSettingsPageContext(
                        sectionControls, () -> openRoute(this, route)));
                if (created != null) controls.addAll(created);
            }
            return controls;
        }

        private void applyExtensions() {
            extensionSessions.values().forEach(NeofontrenderConfigScreen::applyPage);
            for (NfrSettingsSectionSession session : sectionSessions.values()) {
                try {
                    session.apply();
                } catch (RuntimeException | LinkageError error) {
                    neofontrender.NeoFontRender.LOGGER.error(
                            "Settings section failed to apply; keeping the remaining sections", error);
                }
            }
        }
        private void cancelExtensions() {
            for (NfrSettingsPageSession session : extensionSessions.values()) {
                try {
                    session.cancel();
                } catch (RuntimeException | LinkageError error) {
                    neofontrender.NeoFontRender.LOGGER.error("Settings page failed to cancel", error);
                }
            }
            for (NfrSettingsSectionSession session : sectionSessions.values()) {
                try {
                    session.cancel();
                } catch (RuntimeException | LinkageError error) {
                    neofontrender.NeoFontRender.LOGGER.error("Settings section failed to cancel", error);
                }
            }
        }
    }

    static final class Route {
        private final NfrSettingsRoute builtin;
        private final neofontrender.api.client.settings.NfrSettingsPage extension;
        private Route(NfrSettingsRoute builtin, neofontrender.api.client.settings.NfrSettingsPage extension) {
            this.builtin = builtin; this.extension = extension;
        }
        static Route builtin(NfrSettingsRoute route) { return new Route(route, null); }
        private static Route extension(neofontrender.api.client.settings.NfrSettingsPage page) { return new Route(null, page); }
        private boolean isFont() { return builtin == NfrSettingsRoute.FONT; }
        private String title() { return extension != null ? extension.title() : tr(builtin.titleKey); }
        private String panelId() { return extension != null ? extension.id().replace(':', '_') : builtin.name().toLowerCase(); }
    }

    static void reloadFontManager() {
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft.getResourceManager() != null) {
            FontManager.INSTANCE.reload(minecraft.getResourceManager());
        }
    }

    private static void openFontFolder() {
        File directory = NeofontrenderConfig.ensureFontDirectory();
        try {
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(directory);
        } catch (IOException | RuntimeException exception) {
            neofontrender.NeoFontRender.LOGGER.error("Failed to open font folder '{}'", directory, exception);
        }
    }

    private static void closeToParent() {
        Minecraft minecraft = Minecraft.getMinecraft();
        if (returnScreen != null) minecraft.displayGuiScreen(returnScreen);
        else ClientGUI.close();
    }

    private static String tr(String key) {
        return I18n.format(key);
    }

    private static final class ParentBackgroundScreen extends ModularScreen {
        private final ScreenSession session;

        private ParentBackgroundScreen(ModularPanel panel, ScreenSession session) {
            super("neofontrender", panel);
            this.session = session;
        }

        @Override public void onOpen() {
            if (session.markShown != null) {
                session.markShown.run();
                session.markShown = null;
                NeoFontRender.LOGGER.info("Opened first-run feature setup with {} switches", session.features.links().size());
            }
        }

        @Override public boolean onKeyPressed(char typedChar, int keyCode, InputModifiers modifiers) {
            if (super.onKeyPressed(typedChar, keyCode, modifiers)) return true;
            if (getPanelManager().getOpenPanels().size() != 1 || getContext().hasDraggable()) return false;
            if (keyCode != org.lwjgl.input.Keyboard.KEY_ESCAPE
                    && !Minecraft.getMinecraft().gameSettings.keyBindInventory.isActiveAndMatches(keyCode)) return false;
            if (session.fromFeatures) {
                openRoute(session, Route.builtin(NfrSettingsRoute.FEATURES));
                return true;
            }
            if (session.welcome) {
                cancel(session);
                return true;
            }
            return false;
        }

        @Override
        public void drawScreen() {
            Minecraft minecraft = Minecraft.getMinecraft();
            if (minecraft.world == null && returnScreen != null) {
                syncParentBackgroundSize(minecraft);
                returnScreen.drawDefaultBackground();
            }
            super.drawScreen();
        }

        @Override
        public void onResize(int width, int height) {
            super.onResize(width, height);
            syncParentBackgroundSize(Minecraft.getMinecraft());
        }

        private static void syncParentBackgroundSize(Minecraft minecraft) {
            if (returnScreen == null || minecraft.world != null) return;
            ScaledResolution resolution = new ScaledResolution(minecraft);
            int width = resolution.getScaledWidth();
            int height = resolution.getScaledHeight();
            if (returnScreen.width != width || returnScreen.height != height) {
                returnScreen.setWorldAndResolution(minecraft, width, height);
            }
        }
    }

    /** Forge requires a vanilla GuiScreen even though ModularUI owns the real settings screen. */
    private static final class ForgeConfigBridge extends GuiScreen {
        private final GuiScreen parent;
        private final ModularScreen target;
        private boolean opened;

        private ForgeConfigBridge(GuiScreen parent, ModularScreen target) {
            this.parent = parent;
            this.target = target;
        }

        @Override
        public void initGui() {
            if (opened) {
                mc.displayGuiScreen(parent);
                return;
            }
            opened = true;
            ClientGUI.open(target);
        }

        @Override
        public boolean doesGuiPauseGame() {
            return target.doesPauseGame();
        }
    }
}
