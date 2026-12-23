package neofontrender.addons.typst;

import com.cleanroommc.modularui.api.widget.IWidget;
import neofontrender.api.client.settings.NfrSettingsPageContext;
import neofontrender.api.client.settings.NfrSettingsSection;
import neofontrender.api.client.settings.NfrSettingsSectionContribution;
import neofontrender.api.client.settings.NfrSettingsSectionRegistry;
import neofontrender.api.client.settings.NfrSettingsSectionSession;
import neofontrender.api.text.StructuredTextApi;
import neofontrender.api.text.route.TextRenderRouteApi;

import java.util.ArrayList;
import java.util.List;

/** Exposes the optional Typst syntax provider in NFR's laboratory settings. */
final class TypstLaboratorySettings {
    private TypstLaboratorySettings() {}

    static void register() {
        NfrSettingsSectionRegistry.register(new NfrSettingsSectionContribution() {
            @Override public String id() { return TypstRendererMod.MOD_ID + ":renderer"; }
            @Override public NfrSettingsSection section() { return NfrSettingsSection.LABORATORY; }
            @Override public int order() { return 1100; }
            @Override public NfrSettingsSectionSession createSession() { return new Session(); }
        });
    }

    private static final class Session implements NfrSettingsSectionSession {
        private final boolean enabled = TypstConfig.enabled();
        private final int memoryCacheEntries = TypstConfig.memoryCacheEntries();
        private final float memoryCacheMegapixels = TypstConfig.memoryCacheMegapixels();
        private final boolean diskCacheEnabled = TypstConfig.diskCacheEnabled();
        private final int diskCacheMaxMegabytes = TypstConfig.diskCacheMaxMegabytes();

        @Override
        public List<IWidget> createControls(NfrSettingsPageContext context) {
            List<IWidget> controls = new ArrayList<>();
            controls.add(context.controls().toggleText(
                    () -> TypstI18n.tr("neofontrender_typst_renderer.gui.laboratory.enabled"),
                    () -> TypstI18n.tr("neofontrender_typst_renderer.tooltip.laboratory.enabled"),
                    TypstConfig::enabled, TypstConfig::setEnabled, TypstLaboratorySettings::invalidate));
            controls.add(context.controls().decimalSlider(
                    () -> TypstI18n.tr("neofontrender_typst_renderer.gui.laboratory.memory_cache_entries"),
                    () -> (float) TypstConfig.memoryCacheEntries(),
                    value -> TypstConfig.setMemoryCacheEntries(Math.round(value)),
                    16.0F, 1024.0F, 16.0F));
            controls.add(context.controls().decimalSlider(
                    () -> TypstI18n.tr("neofontrender_typst_renderer.gui.laboratory.memory_cache_megapixels"),
                    TypstConfig::memoryCacheMegapixels,
                    TypstConfig::setMemoryCacheMegapixels,
                    4.0F, 128.0F, 1.0F));
            controls.add(context.controls().toggleText(
                    () -> TypstI18n.tr("neofontrender_typst_renderer.gui.laboratory.disk_cache_enabled"),
                    () -> TypstI18n.tr("neofontrender_typst_renderer.tooltip.laboratory.disk_cache_enabled"),
                    TypstConfig::diskCacheEnabled, TypstConfig::setDiskCacheEnabled));
            controls.add(context.controls().decimalSlider(
                    () -> TypstI18n.tr("neofontrender_typst_renderer.gui.laboratory.disk_cache_max_mb"),
                    () -> (float) TypstConfig.diskCacheMaxMegabytes(),
                    value -> TypstConfig.setDiskCacheMaxMegabytes(Math.round(value)),
                    8.0F, 1024.0F, 8.0F));
            controls.add(context.controls().action(
                    () -> TypstI18n.tr("neofontrender_typst_renderer.gui.laboratory.clear_cache"),
                    260, 24, TypstMiddleware::clearCache));
            return controls;
        }

        @Override public void preview() { invalidate(); }

        @Override public void apply() {
            TypstConfig.save();
            TypstMiddleware.trimCache();
            invalidate();
        }

        @Override public void cancel() {
            TypstConfig.setEnabled(enabled);
            TypstConfig.setMemoryCacheEntries(memoryCacheEntries);
            TypstConfig.setMemoryCacheMegapixels(memoryCacheMegapixels);
            TypstConfig.setDiskCacheEnabled(diskCacheEnabled);
            TypstConfig.setDiskCacheMaxMegabytes(diskCacheMaxMegabytes);
            invalidate();
        }
    }

    private static void invalidate() {
        StructuredTextApi.invalidate();
        TextRenderRouteApi.invalidate();
    }
}
