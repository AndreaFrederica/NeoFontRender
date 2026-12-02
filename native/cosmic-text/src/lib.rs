use cosmic_text::fontdb::{Family as DbFamily, Query, ID};
use cosmic_text::{
    Attrs, Buffer, Color, Fallback, Family, FontSystem, Metrics, PhysicalGlyph, PlatformFallback,
    Renderer, Shaping, Style, SwashCache, SwashContent, UnderlineStyle, Weight,
};
use jni::objects::{JByteArray, JClass, JIntArray, JObjectArray, JString};
use jni::sys::{jboolean, jbyteArray, jfloat, jfloatArray, jint, jintArray, jlong, jstring};
use jni::JNIEnv;
use skrifa::prelude::*;
use skrifa::string::StringId;
use std::collections::{HashMap, VecDeque};
use std::ptr;
use std::sync::Mutex;
use unicode_script::Script;

mod composition;
mod outline;

// ABI 19 exports shaped vector outlines for the GPU glyph atlas.
const ABI_VERSION: jint = 19;
const STYLE_BOLD: jint = 1;
const STYLE_ITALIC: jint = 2;
const STYLE_UNDERLINE: jint = 4;
const STYLE_STRIKETHROUGH: jint = 8;
const RASTER_MAGIC: i32 = 0x434F534D; // "COSM"
const HEADER_SIZE: usize = 36;
const MAX_TEXTURE_DIMENSION: i32 = 8192;
// SDF needs a wider transparent guard than the legacy RGBA path so the distance field can
// reconstruct antialiased edges without clamping against the texture border.
const RASTER_PADDING: i32 = 4;

// Raster color-source flags. They are bit flags because one returned texture can contain
// several glyph sources. Java can therefore conservatively reject any payload containing
// intrinsic gradient/color data while still accepting ordinary masks and flat tintable glyphs.
const RASTER_MODEL_MASK: u32 = 1;
const RASTER_MODEL_FLAT_COLOR: u32 = 2;
const RASTER_MODEL_GRADIENT_COLOR: u32 = 4;
/// The payload alpha channel already contains a normalized SDF generated from
/// vector outlines. Java must not run the legacy mask-to-SDF conversion again.
const RASTER_MODEL_OUTLINE_SDF: u32 = 8;
const RASTER_MODEL_OUTLINE_MSDF: u32 = 16;
/// The payload after the 36-byte header is one byte per pixel (SDF/coverage).
const RASTER_MODEL_PAYLOAD_ALPHA8: u32 = 32;
/// The payload after the 36-byte header is three bytes per pixel (RGB MSDF).
const RASTER_MODEL_PAYLOAD_RGB8: u32 = 64;

struct Engine {
    font_system: Mutex<FontSystem>,
    swash_cache: Mutex<SwashCache>,
    measured_shapes: Mutex<VecDeque<(MeasuredShapeKey, Buffer)>>,
    primary_family: String,
    faces: [ResolvedFace; 4],
    resolution_warnings: String,
    font_size: f32,
    composition_profiles: Mutex<composition::ProfileCache<std::sync::Arc<composition::CharacterProfile>>>,
}

#[derive(Clone, Debug)]
struct ResolvedFace {
    #[cfg_attr(not(test), allow(dead_code))]
    id: ID,
    family: String,
    render_family: String,
    weight: Weight,
    style: Style,
    post_script_name: String,
    synthetic_bold: bool,
}

#[derive(Clone, Debug)]
struct NamedWeight {
    key: String,
    weight: u16,
    ignored_axes: bool,
}

#[derive(Clone, Debug)]
struct FaceRecord {
    id: ID,
    family_keys: Vec<String>,
    face_keys: Vec<String>,
    named_weights: Vec<NamedWeight>,
    weight_range: Option<(u16, u16)>,
}

#[derive(Clone, Copy)]
struct PixelRect {
    x: i32,
    y: i32,
    w: u32,
    h: u32,
    color: Color,
}

struct RasterRenderer<'a, 'b> {
    font_system: &'a mut FontSystem,
    cache: &'b mut SwashCache,
    rects: Vec<PixelRect>,
    model_flags: u32,
}

impl<'a, 'b> RasterRenderer<'a, 'b> {
    fn new(font_system: &'a mut FontSystem, cache: &'b mut SwashCache) -> Self {
        Self {
            font_system,
            cache,
            rects: Vec::new(),
            model_flags: 0,
        }
    }

    fn push_image(&mut self, glyph: PhysicalGlyph, color: Color) {
        let Some(image) = self
            .cache
            .get_image(self.font_system, glyph.cache_key)
            .as_ref()
        else {
            return;
        };
        let origin_x = glyph.x + image.placement.left;
        let origin_y = glyph.y - image.placement.top;
        match image.content {
            SwashContent::Mask => {
                self.model_flags |= RASTER_MODEL_MASK;
                let mut index = 0;
                for y in 0..image.placement.height as i32 {
                    for x in 0..image.placement.width as i32 {
                        let alpha = image.data[index];
                        if alpha != 0 {
                            self.rects.push(PixelRect {
                                x: origin_x + x,
                                y: origin_y + y,
                                w: 1,
                                h: 1,
                                color: Color((u32::from(alpha) << 24) | (color.0 & 0x00FF_FFFF)),
                            });
                        }
                        index += 1;
                    }
                }
            }
            SwashContent::Color => {
                let mut flat_rgb = None;
                let mut flat = true;
                let mut index = 0;
                for _y in 0..image.placement.height as i32 {
                    for _x in 0..image.placement.width as i32 {
                        let alpha = image.data[index + 3];
                        if alpha != 0 {
                            let rgb = (u32::from(image.data[index]) << 16)
                                | (u32::from(image.data[index + 1]) << 8)
                                | u32::from(image.data[index + 2]);
                            if let Some(previous) = flat_rgb {
                                if previous != rgb {
                                    flat = false;
                                }
                            } else {
                                flat_rgb = Some(rgb);
                            }
                        }
                        index += 4;
                    }
                }
                self.model_flags |= if flat {
                    RASTER_MODEL_FLAT_COLOR
                } else {
                    RASTER_MODEL_GRADIENT_COLOR
                };
                let mut index = 0;
                for y in 0..image.placement.height as i32 {
                    for x in 0..image.placement.width as i32 {
                        let alpha = image.data[index + 3];
                        if alpha != 0 {
                            self.rects.push(PixelRect {
                                x: origin_x + x,
                                y: origin_y + y,
                                w: 1,
                                h: 1,
                                color: Color::rgba(
                                    image.data[index],
                                    image.data[index + 1],
                                    image.data[index + 2],
                                    alpha,
                                ),
                            });
                        }
                        index += 4;
                    }
                }
            }
            SwashContent::SubpixelMask => {
                // The current Java ABI has no LCD/subpixel representation. Preserve the glyph as
                // intrinsic color data instead of silently treating its channels as coverage.
                self.model_flags |= RASTER_MODEL_GRADIENT_COLOR;
            }
        }
    }
}

impl<'a, 'b> Renderer for RasterRenderer<'a, 'b> {
    fn rectangle(&mut self, x: i32, y: i32, w: u32, h: u32, color: Color) {
        self.model_flags |= RASTER_MODEL_MASK;
        self.rects.push(PixelRect { x, y, w, h, color });
    }

    fn glyph(&mut self, glyph: PhysicalGlyph, color: Color) {
        self.push_image(glyph, color);
    }
}

#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_abiVersion(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    ABI_VERSION
}

#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_createEngine(
    mut env: JNIEnv,
    _class: JClass,
    fonts: JObjectArray,
    font_aliases: JObjectArray,
    primary_family: JString,
    fallback_families: JObjectArray,
    regular_override: JString,
    bold_override: JString,
    italic_override: JString,
    bold_italic_override: JString,
    variant_overrides_only_switch_font: jboolean,
    variable_weight: jint,
    font_size: jfloat,
    locale: JString,
) -> jlong {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(
        || -> Result<jlong, String> {
            let count = env.get_array_length(&fonts).map_err(|e| e.to_string())?;
            let alias_count = env
                .get_array_length(&font_aliases)
                .map_err(|e| e.to_string())?;
            if alias_count != count {
                return Err(format!(
                    "font data/alias length mismatch: {count} != {alias_count}"
                ));
            }
            let mut font_data = Vec::with_capacity(count as usize);
            for index in 0..count {
                let object = env
                    .get_object_array_element(&fonts, index)
                    .map_err(|e| e.to_string())?;
                let bytes = env
                    .convert_byte_array(JByteArray::from(object))
                    .map_err(|e| e.to_string())?;
                let alias_object = env
                    .get_object_array_element(&font_aliases, index)
                    .map_err(|e| e.to_string())?;
                let alias: String = env
                    .get_string(&JString::from(alias_object))
                    .map_err(|e| e.to_string())?
                    .into();
                if !bytes.is_empty() {
                    font_data.push((alias, bytes));
                }
            }
            let requested_family: String = env
                .get_string(&primary_family)
                .map_err(|e| e.to_string())?
                .into();
            let requested_fallbacks = read_string_array(&mut env, &fallback_families)?;
            let overrides: [String; 4] = [
                env.get_string(&regular_override)
                    .map_err(|e| e.to_string())?
                    .into(),
                env.get_string(&bold_override)
                    .map_err(|e| e.to_string())?
                    .into(),
                env.get_string(&italic_override)
                    .map_err(|e| e.to_string())?
                    .into(),
                env.get_string(&bold_italic_override)
                    .map_err(|e| e.to_string())?
                    .into(),
            ];

            // Load byte-backed resources first so bundled fallbacks retain priority over arbitrary
            // host fallback fonts. We still load system fonts because config values such as
            // "JetBrains Mono" are family names, not readable font paths.
            let mut db = cosmic_text::fontdb::Database::new();
            let mut byte_primary_id = None;
            let mut source_aliases: HashMap<String, Vec<ID>> = HashMap::new();
            for (index, (alias, bytes)) in font_data.into_iter().enumerate() {
                let ids = db.load_font_source(cosmic_text::fontdb::Source::Binary(
                    std::sync::Arc::new(bytes),
                ));
                if index == 0 {
                    byte_primary_id = ids.first().copied();
                }
                source_aliases
                    .entry(normalize_font_name(&alias))
                    .or_default()
                    .extend(ids);
            }
            db.load_system_fonts();

            let catalog = build_face_catalog(&db);
            let mut warnings = Vec::new();
            let requested_key = normalize_font_name(&requested_family);
            let regular_weight = configured_weight(variable_weight, Weight::NORMAL);
            let primary_match = resolve_selector(
                &db,
                &catalog,
                &source_aliases,
                &requested_family,
                regular_weight,
                Style::Normal,
                &mut warnings,
            );
            // A core build deliberately omits the bundled default font. Its persisted config can still
            // point at that resource, so fall back to fontdb's platform sans-serif selection instead of
            // rejecting engine creation. load_system_fonts() also supplies Segoe UI Emoji, Apple Color
            // Emoji, or the installed Linux emoji font without shipping a second copy in the mod.
            let system_sans_id = db.query(&Query {
                families: &[DbFamily::SansSerif],
                ..Query::default()
            });
            let primary_id = primary_match
                .as_ref()
                .map(|face| face.0)
                .or(byte_primary_id)
                .or(system_sans_id);
            let fallback_primary = primary_id.and_then(|id| {
                selection_from_face(&db, &catalog, id, Some((regular_weight.0, Style::Normal)))
            });
            let base_face = primary_match.map(|face| face.1).or(fallback_primary).ok_or_else(|| {
            format!("configured font family '{requested_family}' was not found and no font data was supplied")
        })?;
            if !requested_key.is_empty()
                && resolve_selector_id(&catalog, &source_aliases, &requested_family).is_none()
            {
                warnings.push(format!(
                    "primary selector '{requested_family}' was not found; using '{}'",
                    base_face.post_script_name
                ));
            }
            let primary_family = base_face.family.clone();
            db.set_sans_serif_family(primary_family.clone());
            let configured_fallback = ConfiguredFallback::new(resolve_fallback_names(
                &db,
                &catalog,
                &source_aliases,
                &requested_fallbacks,
                &mut warnings,
            ));
            let automatic = build_automatic_faces(&db, &catalog, &base_face);
            let mut faces = automatic.clone();
            for (index, selector) in overrides.iter().enumerate() {
                if selector.trim().is_empty() {
                    continue;
                }
                let (desired_weight, desired_style) =
                    override_request(&automatic, index, variant_overrides_only_switch_font != 0);
                match resolve_selector(
                    &db,
                    &catalog,
                    &source_aliases,
                    selector,
                    desired_weight,
                    desired_style,
                    &mut warnings,
                ) {
                    Some((_, mut resolved)) => {
                        let requests_bold = index == 1 || index == 3;
                        resolved.synthetic_bold = variant_overrides_only_switch_font == 0
                            && requests_bold
                            && resolved.weight.0 < Weight::SEMIBOLD.0;
                        faces[index] = resolved;
                    }
                    None => warnings.push(format!(
                        "{} override '{}' was not found; using '{}'",
                        style_slot_name(index),
                        selector,
                        automatic[index].post_script_name
                    )),
                }
            }
            for (index, face) in faces.iter().enumerate() {
                if face.synthetic_bold {
                    warnings.push(format!(
                        "{} face for '{}' has no usable bold weight; synthetic bold is enabled",
                        style_slot_name(index),
                        face.family
                    ));
                }
            }
            let locale: String = env.get_string(&locale).map_err(|e| e.to_string())?.into();
            let font_system =
                FontSystem::new_with_locale_and_db_and_fallback(locale, db, configured_fallback);

            let engine = Box::new(Engine {
                font_system: Mutex::new(font_system),
                swash_cache: Mutex::new(SwashCache::new()),
                measured_shapes: Mutex::new(VecDeque::new()),
                composition_profiles: Mutex::new(composition::ProfileCache::new(128)),
                primary_family,
                faces,
                resolution_warnings: warnings.join("\n"),
                font_size: font_size.max(1.0),
            });
            Ok(Box::into_raw(engine) as jlong)
        },
    ));

    match result {
        Ok(Ok(handle)) => handle,
        Ok(Err(message)) => {
            throw(&mut env, &message);
            0
        }
        Err(_) => {
            throw(&mut env, "panic while creating cosmic-text engine");
            0
        }
    }
}

fn read_string_array(env: &mut JNIEnv, values: &JObjectArray) -> Result<Vec<String>, String> {
    let count = env.get_array_length(values).map_err(|e| e.to_string())?;
    let mut strings = Vec::with_capacity(count as usize);
    for index in 0..count {
        let object = env
            .get_object_array_element(values, index)
            .map_err(|e| e.to_string())?;
        let value: String = env
            .get_string(&JString::from(object))
            .map_err(|e| e.to_string())?
            .into();
        let value = value.trim();
        if !value.is_empty() {
            strings.push(value.to_string());
        }
    }
    Ok(strings)
}

struct ConfiguredFallback {
    configured: Vec<&'static str>,
    common: Vec<&'static str>,
    platform: PlatformFallback,
}

impl ConfiguredFallback {
    fn new(configured: Vec<String>) -> Self {
        let configured: Vec<&'static str> = configured
            .into_iter()
            .map(|name| Box::leak(name.into_boxed_str()) as &'static str)
            .collect();
        let platform = PlatformFallback;
        let mut common = configured.clone();
        common.extend(platform.common_fallback());
        Self {
            configured,
            common,
            platform,
        }
    }
}

impl Fallback for ConfiguredFallback {
    fn common_fallback(&self) -> &[&'static str] {
        &self.common
    }

    fn forbidden_fallback(&self) -> &[&'static str] {
        self.platform.forbidden_fallback()
    }

    fn script_fallback(&self, _script: Script, _locale: &str) -> &[&'static str] {
        &self.configured
    }
}

fn override_request(
    automatic: &[ResolvedFace; 4],
    index: usize,
    variant_overrides_only_switch_font: bool,
) -> (Weight, Style) {
    if variant_overrides_only_switch_font && index != 0 {
        (Weight::NORMAL, Style::Normal)
    } else {
        (automatic[index].weight, automatic[index].style)
    }
}

fn normalize_font_name(value: &str) -> String {
    value
        .chars()
        .filter(|ch| ch.is_alphanumeric())
        .flat_map(char::to_lowercase)
        .collect()
}

fn configured_weight(value: jint, fallback: Weight) -> Weight {
    if value <= 0 {
        fallback
    } else {
        Weight((value as u16).clamp(1, 1000))
    }
}

fn build_face_catalog(db: &cosmic_text::fontdb::Database) -> Vec<FaceRecord> {
    db.faces()
        .map(|face| {
            let family_keys = face
                .families
                .iter()
                .map(|family| normalize_font_name(&family.0))
                .collect::<Vec<_>>();
            let mut face_keys = vec![normalize_font_name(&face.post_script_name)];
            let mut named_weights = Vec::new();
            let mut weight_range = None;
            let _ = db.with_face_data(face.id, |data, index| {
                let Ok(font) = skrifa::FontRef::from_index(data, index) else {
                    return;
                };
                for id in [StringId::FULL_NAME, StringId::POSTSCRIPT_NAME] {
                    for value in font.localized_strings(id) {
                        let key = normalize_font_name(&value.to_string());
                        if !key.is_empty() && !face_keys.contains(&key) {
                            face_keys.push(key);
                        }
                    }
                }
                // Some Windows fonts expose each non-RIBBI weight as a legacy family (name ID 1)
                // while also providing a shared typographic family (name ID 16). Treat only the
                // differing legacy value as a face alias; the shared family must keep CSS-like
                // weight selection semantics.
                for value in font.localized_strings(StringId::FAMILY_NAME) {
                    let key = normalize_font_name(&value.to_string());
                    if !key.is_empty() && !family_keys.contains(&key) && !face_keys.contains(&key) {
                        face_keys.push(key);
                    }
                }
                let typographic_families = font
                    .localized_strings(StringId::TYPOGRAPHIC_FAMILY_NAME)
                    .map(|value| value.to_string())
                    .collect::<Vec<_>>();
                let typographic_subfamilies = font
                    .localized_strings(StringId::TYPOGRAPHIC_SUBFAMILY_NAME)
                    .map(|value| value.to_string())
                    .collect::<Vec<_>>();
                for family in &typographic_families {
                    for subfamily in &typographic_subfamilies {
                        let key = normalize_font_name(&format!("{family} {subfamily}"));
                        if !key.is_empty() && !face_keys.contains(&key) {
                            face_keys.push(key);
                        }
                    }
                }
                let axes = font.axes().iter().collect::<Vec<_>>();
                if let Some(axis) = axes
                    .iter()
                    .find(|axis| axis.tag() == skrifa::Tag::new(b"wght"))
                {
                    weight_range = Some((
                        axis.min_value().round().clamp(1.0, u16::MAX as f32) as u16,
                        axis.max_value().round().clamp(1.0, u16::MAX as f32) as u16,
                    ));
                    for instance in font.named_instances().iter() {
                        let coords = instance.user_coords().collect::<Vec<_>>();
                        let Some(weight_index) = axes
                            .iter()
                            .position(|axis| axis.tag() == skrifa::Tag::new(b"wght"))
                        else {
                            continue;
                        };
                        let Some(weight) = coords.get(weight_index) else {
                            continue;
                        };
                        let ignored_axes = axes.iter().zip(coords.iter()).enumerate().any(
                            |(axis_index, (axis, value))| {
                                axis_index != weight_index
                                    && (*value - axis.default_value()).abs() > f32::EPSILON
                            },
                        );
                        let subfamily = font
                            .localized_strings(instance.subfamily_name_id())
                            .english_or_first()
                            .map(|value| value.to_string());
                        if let Some(subfamily) = subfamily {
                            let family = face
                                .families
                                .first()
                                .map(|family| family.0.as_str())
                                .unwrap_or("");
                            for value in [subfamily.clone(), format!("{family} {subfamily}")] {
                                let key = normalize_font_name(&value);
                                if !key.is_empty() {
                                    named_weights.push(NamedWeight {
                                        key,
                                        weight: weight.round().clamp(1.0, u16::MAX as f32) as u16,
                                        ignored_axes,
                                    });
                                }
                            }
                        }
                        if let Some(postscript_id) = instance.postscript_name_id() {
                            if let Some(value) =
                                font.localized_strings(postscript_id).english_or_first()
                            {
                                named_weights.push(NamedWeight {
                                    key: normalize_font_name(&value.to_string()),
                                    weight: weight.round().clamp(1.0, u16::MAX as f32) as u16,
                                    ignored_axes,
                                });
                            }
                        }
                    }
                }
            });
            FaceRecord {
                id: face.id,
                family_keys,
                face_keys,
                named_weights,
                weight_range,
            }
        })
        .collect()
}

fn resolve_selector_id(
    catalog: &[FaceRecord],
    source_aliases: &HashMap<String, Vec<ID>>,
    selector: &str,
) -> Option<ID> {
    let key = normalize_font_name(selector);
    source_aliases
        .get(&key)
        .and_then(|ids| ids.first().copied())
        .or_else(|| {
            catalog
                .iter()
                .find(|record| {
                    record.face_keys.contains(&key)
                        || record
                            .named_weights
                            .iter()
                            .any(|instance| instance.key == key)
                })
                .map(|record| record.id)
        })
        .or_else(|| {
            catalog
                .iter()
                .find(|record| record.family_keys.contains(&key))
                .map(|record| record.id)
        })
}

fn resolve_selector(
    db: &cosmic_text::fontdb::Database,
    catalog: &[FaceRecord],
    source_aliases: &HashMap<String, Vec<ID>>,
    selector: &str,
    desired_weight: Weight,
    desired_style: Style,
    warnings: &mut Vec<String>,
) -> Option<(ID, ResolvedFace)> {
    let key = normalize_font_name(selector);
    if key.is_empty() {
        return None;
    }
    if let Some(ids) = source_aliases.get(&key) {
        let id = best_id(
            db,
            catalog,
            ids.iter().copied(),
            desired_weight,
            desired_style,
        )?;
        return selection_from_face(db, catalog, id, Some((desired_weight.0, desired_style)))
            .map(|face| (id, face));
    }
    for record in catalog {
        if let Some(instance) = record
            .named_weights
            .iter()
            .find(|instance| instance.key == key)
        {
            if instance.ignored_axes {
                warnings.push(format!(
                    "variable instance '{selector}' uses non-wght axes; only wght={} is applied",
                    instance.weight
                ));
            }
            let face = selection_from_face(
                db,
                catalog,
                record.id,
                Some((instance.weight, desired_style)),
            )?;
            return Some((record.id, face));
        }
    }
    if let Some(family) = catalog
        .iter()
        .find(|record| record.family_keys.contains(&key))
        .and_then(|record| db.face(record.id))
        .and_then(|face| {
            face.families
                .iter()
                .find(|family| normalize_font_name(&family.0) == key)
        })
        .map(|family| family.0.clone())
    {
        return selection_for_family(db, catalog, &family, desired_weight, desired_style)
            .map(|face| (face.0, face.1));
    }
    catalog
        .iter()
        .find(|record| record.face_keys.contains(&key))
        .and_then(|record| {
            selection_from_face(
                db,
                catalog,
                record.id,
                Some((desired_weight.0, desired_style)),
            )
            .map(|face| (record.id, face))
        })
}

fn resolve_fallback_names(
    db: &cosmic_text::fontdb::Database,
    catalog: &[FaceRecord],
    source_aliases: &HashMap<String, Vec<ID>>,
    selectors: &[String],
    warnings: &mut Vec<String>,
) -> Vec<String> {
    let mut names = Vec::new();
    for selector in selectors {
        if selector.trim().is_empty() {
            continue;
        }
        match resolve_selector(
            db,
            catalog,
            source_aliases,
            selector,
            Weight::NORMAL,
            Style::Normal,
            warnings,
        ) {
            Some((_, face)) => {
                if !names.iter().any(|name| name == &face.family) {
                    names.push(face.family);
                }
            }
            None => warnings.push(format!("fallback selector '{selector}' was not found")),
        }
    }
    names
}

fn best_id(
    db: &cosmic_text::fontdb::Database,
    catalog: &[FaceRecord],
    ids: impl Iterator<Item = ID>,
    desired_weight: Weight,
    desired_style: Style,
) -> Option<ID> {
    ids.filter_map(|id| {
        let face = db.face(id)?;
        let record = catalog.iter().find(|record| record.id == id)?;
        let weight_diff = if let Some((min, max)) = record.weight_range {
            desired_weight.0.abs_diff(desired_weight.0.clamp(min, max))
        } else {
            face.weight.0.abs_diff(desired_weight.0)
        };
        let style_diff = if face.style == desired_style { 0 } else { 1 };
        Some(((style_diff, weight_diff), id))
    })
    .min_by_key(|entry| entry.0)
    .map(|entry| entry.1)
}

fn selection_from_face(
    db: &cosmic_text::fontdb::Database,
    catalog: &[FaceRecord],
    id: ID,
    requested: Option<(u16, Style)>,
) -> Option<ResolvedFace> {
    let face = db.face(id)?;
    let record = catalog.iter().find(|record| record.id == id)?;
    let (requested_weight, style) = requested.unwrap_or((face.weight.0, face.style));
    // cosmic-text only accepts a named family as its primary candidate when a static face has an
    // exact weight match. Reporting the requested 400 for a selected Medium/500 file therefore
    // made the shaper skip that very face and silently use a system sans-serif fallback. Variable
    // fonts can render an arbitrary in-range wght coordinate; static fonts must keep metadata.
    let weight = record
        .weight_range
        .map(|(min, max)| requested_weight.clamp(min, max))
        .unwrap_or(face.weight.0);
    let family = face.families.first()?.0.clone();
    let post_script_name = face.post_script_name.clone();
    // cosmic-text's Attrs::family(Family::Name) matches font family metadata, not a
    // PostScript face name. fontdb::Database::query happens to accept some PostScript names, but
    // passing one into Buffer shaping can silently fall back to the platform sans-serif face.
    // Keep the exact face choice in weight/style and always shape against the real family name.
    let render_family = family.clone();
    Some(ResolvedFace {
        id,
        family,
        render_family,
        weight: Weight(weight),
        style,
        post_script_name,
        synthetic_bold: false,
    })
}

fn attrs_for_style<'a>(face: &'a ResolvedFace, style_flags: jint) -> Attrs<'a> {
    let mut attrs = Attrs::new()
        .family(Family::Name(&face.render_family))
        .weight(face.weight)
        .style(face.style);
    if style_flags & STYLE_UNDERLINE != 0 {
        attrs = attrs.underline(UnderlineStyle::Single);
    }
    if style_flags & STYLE_STRIKETHROUGH != 0 {
        attrs = attrs.strikethrough();
    }
    attrs
}

fn selection_for_family(
    db: &cosmic_text::fontdb::Database,
    catalog: &[FaceRecord],
    family: &str,
    desired_weight: Weight,
    desired_style: Style,
) -> Option<(ID, ResolvedFace)> {
    let family_key = normalize_font_name(family);
    let ids = catalog
        .iter()
        .filter(|record| record.family_keys.contains(&family_key))
        .map(|record| record.id);
    let id = best_id(db, catalog, ids, desired_weight, desired_style)?;
    let mut resolved =
        selection_from_face(db, catalog, id, Some((desired_weight.0, desired_style)))?;
    resolved.family = family.to_string();
    Some((id, resolved))
}

fn build_automatic_faces(
    db: &cosmic_text::fontdb::Database,
    catalog: &[FaceRecord],
    base: &ResolvedFace,
) -> [ResolvedFace; 4] {
    let bold_weight = Weight(base.weight.0.max(Weight::BOLD.0));
    let desired = [
        (base.weight, base.style),
        (bold_weight, base.style),
        (base.weight, Style::Italic),
        (bold_weight, Style::Italic),
    ];
    desired.map(|(weight, style)| {
        let (mut resolved, matched) =
            match selection_for_family(db, catalog, &base.family, weight, style) {
                Some((_, resolved)) => (resolved, true),
                None => {
                    let mut fallback = base.clone();
                    fallback.weight = weight;
                    fallback.style = style;
                    (fallback, false)
                }
            };
        resolved.synthetic_bold = weight.0 >= Weight::BOLD.0
            && if matched {
                resolved.weight.0 < Weight::SEMIBOLD.0
            } else {
                base.weight.0 < Weight::SEMIBOLD.0
            };
        resolved
    })
}

fn style_slot_name(index: usize) -> &'static str {
    ["regular", "bold", "italic", "boldItalic"]
        .get(index)
        .copied()
        .unwrap_or("unknown")
}

#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_destroyEngine(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        unsafe { drop(Box::from_raw(handle as *mut Engine)) };
    }
}

#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_primaryFamily(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    if handle == 0 {
        throw(&mut env, "cosmic-text engine is closed");
        return ptr::null_mut();
    }
    let engine = unsafe { &*(handle as *const Engine) };
    match env.new_string(&engine.primary_family) {
        Ok(value) => value.into_raw(),
        Err(error) => {
            throw(&mut env, &error.to_string());
            ptr::null_mut()
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_resolvedFace(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    style_flags: jint,
) -> jstring {
    if handle == 0 {
        throw(&mut env, "cosmic-text engine is closed");
        return ptr::null_mut();
    }
    let engine = unsafe { &*(handle as *const Engine) };
    let face = &engine.faces[(style_flags & (STYLE_BOLD | STYLE_ITALIC)) as usize];
    let style = match face.style {
        Style::Normal => "normal",
        Style::Italic => "italic",
        Style::Oblique => "oblique",
    };
    let description = format!(
        "{}|{}|{}|{}|{}",
        face.post_script_name,
        face.family,
        face.weight.0,
        style,
        if face.synthetic_bold {
            "synthetic-bold"
        } else {
            "native"
        }
    );
    match env.new_string(description) {
        Ok(value) => value.into_raw(),
        Err(error) => {
            throw(&mut env, &error.to_string());
            ptr::null_mut()
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_resolutionWarnings(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    if handle == 0 {
        throw(&mut env, "cosmic-text engine is closed");
        return ptr::null_mut();
    }
    let engine = unsafe { &*(handle as *const Engine) };
    match env.new_string(&engine.resolution_warnings) {
        Ok(value) => value.into_raw(),
        Err(error) => {
            throw(&mut env, &error.to_string());
            ptr::null_mut()
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_measure(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    text: JString,
    style_flags: jint,
) -> jfloat {
    let font_size = if handle == 0 {
        1.0
    } else {
        unsafe { &*(handle as *const Engine) }.font_size
    };
    match with_text(
        &mut env,
        handle,
        text,
        style_flags,
        font_size,
        1.0,
        |buffer, _, _, _| {
            Ok(buffer
                .layout_runs()
                .map(|run| run.line_w)
                .fold(0.0_f32, f32::max))
        },
    ) {
        Ok(width) => width,
        Err(message) => {
            throw(&mut env, &message);
            0.0
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_render(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    text: JString,
    argb: jint,
    style_flags: jint,
    raster_scale: jfloat,
) -> jbyteArray {
    let font_size = if handle == 0 {
        1.0
    } else {
        unsafe { &*(handle as *const Engine) }.font_size
    };
    let result = with_text(
        &mut env,
        handle,
        text,
        style_flags,
        font_size,
        raster_scale.max(1.0),
        |buffer, engine, scale, _| {
            rasterize(buffer, engine, argb as u32, scale, style_flags, font_size)
        },
    );
    encode_render_result(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_measureSized(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    text: JString,
    style_flags: jint,
    font_size: jfloat,
) -> jfloat {
    match with_text(
        &mut env,
        handle,
        text,
        style_flags,
        font_size.max(1.0),
        1.0,
        |buffer, _, _, _| {
            Ok(buffer
                .layout_runs()
                .map(|run| run.line_w)
                .fold(0.0_f32, f32::max))
        },
    ) {
        Ok(width) => width,
        Err(message) => {
            throw(&mut env, &message);
            0.0
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_measureGeometrySized(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    text: JString,
    style_flags: jint,
    font_size: jfloat,
    raster_scale: jfloat,
) -> jfloatArray {
    let result = with_text_and_shape(&mut env, handle, text, style_flags, font_size, raster_scale,
        ShapeReuse::Remember, |buffer, engine, scale, _| measure_geometry(buffer, engine, style_flags, font_size, scale));
    match result.and_then(|geometry| {
        let values = env.new_float_array(5).map_err(|e| e.to_string())?;
        env.set_float_array_region(&values, 0, &geometry).map_err(|e| e.to_string())?;
        Ok(values.into_raw())
    }) {
        Ok(values) => values,
        Err(message) => {
            throw(&mut env, &message);
            ptr::null_mut()
        }
    }
}

struct InkBounds {
    edges: Option<[i32; 4]>,
}

impl InkBounds {
    fn include(&mut self, left: i32, top: i32, right: i32, bottom: i32) {
        if left >= right || top >= bottom {
            return;
        }
        self.edges = Some(match self.edges {
            Some([l, t, r, b]) => [l.min(left), t.min(top), r.max(right), b.max(bottom)],
            None => [left, top, right, bottom],
        });
    }
}

impl Renderer for InkBounds {
    fn rectangle(&mut self, x: i32, y: i32, w: u32, h: u32, _: Color) {
        self.include(x, y, x + w as i32, y + h as i32);
    }

    fn glyph(&mut self, _: PhysicalGlyph, _: Color) {}
}

fn measure_geometry(
    buffer: &Buffer, engine: &Engine, style_flags: jint, font_size: f32, scale: f32,
) -> Result<[f32; 5], String> {
    // Match the rasterizer's hinting, fallback, color glyph placement and decorations.
    // Only individual glyphs missing from SwashCache need rasterizing.
    let mut cache = engine.swash_cache.lock().map_err(|_| "swash cache lock poisoned".to_string())?;
    let mut font_system = engine.font_system.lock().map_err(|_| "font system lock poisoned".to_string())?;
    let face = &engine.faces[(style_flags & (STYLE_BOLD | STYLE_ITALIC)) as usize];
    let bold_stroke = if face.synthetic_bold {
        (scale * font_size.max(1.0) / engine.font_size.max(1.0)).round().max(1.0) as i32
    } else {
        0
    };
    let mut bounds = InkBounds { edges: None };
    let mut advance: f32 = 0.0;
    let mut baseline = 0.0;
    for (index, run) in buffer.layout_runs().enumerate() {
        if index == 0 {
            baseline = run.line_y;
        }
        advance = advance.max(run.line_w);
        for glyph in run.glyphs {
            let physical = glyph.physical((0.0, run.line_y), 1.0);
            if let Some(image) = cache.get_image(&mut font_system, physical.cache_key) {
                let placement = image.placement;
                if placement.width == 0 || placement.height == 0 || image.content == SwashContent::SubpixelMask {
                    continue;
                }
                let left = physical.x + placement.left;
                let top = physical.y - placement.top;
                let stroke = if image.content == SwashContent::Mask { bold_stroke } else { 0 };
                bounds.include(left, top, left + placement.width as i32 + stroke,
                    top + placement.height as i32);
            }
        }
        cosmic_text::render_decoration(&mut bounds, &run, Color::rgba(255, 255, 255, 255));
    }
    Ok(match bounds.edges {
        Some([left, top, right, bottom]) => [advance / scale, left as f32 / scale,
            (top as f32 - baseline) / scale, right as f32 / scale,
            (bottom as f32 - baseline) / scale],
        None => [advance / scale, 0.0, 0.0, 0.0, 0.0],
    })
}

#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_outlineGeometrySized(
    mut env: JNIEnv, _class: JClass, handle: jlong, text: JString, flags: jint,
    font_size: jfloat, raster_scale: jfloat, distance_range: jint,
) -> jfloatArray {
    let output = with_text(&mut env, handle, text, flags, font_size, raster_scale,
        |buffer, engine, scale, _| export_outline_geometry(buffer, engine, flags, scale, distance_range));
    match output.and_then(|output| {
        let Some(values) = output else { return Ok(ptr::null_mut()); };
        let array = env.new_float_array(values.len() as jint).map_err(|e| e.to_string())?;
        env.set_float_array_region(&array, 0, &values).map_err(|e| e.to_string())?;
        Ok(array.into_raw())
    }) {
        Ok(array) => array,
        Err(message) => {
            throw(&mut env, &message);
            ptr::null_mut()
        }
    }
}

fn export_outline_geometry(
    buffer: &Buffer, engine: &Engine, flags: jint, scale: f32, distance_range: jint,
) -> Result<Option<Vec<f32>>, String> {
    let face = &engine.faces[(flags & (STYLE_BOLD | STYLE_ITALIC)) as usize];
    if face.synthetic_bold || flags & (STYLE_UNDERLINE | STYLE_STRIKETHROUGH) != 0 {
        return Ok(None);
    }
    let mut cache = engine.swash_cache.lock().map_err(|_| "swash cache lock poisoned".to_string())?;
    let mut fonts = engine.font_system.lock().map_err(|_| "font system lock poisoned".to_string())?;
    let mut runs = buffer.layout_runs();
    let Some(run) = runs.next() else { return Ok(Some(vec![0.0; 9])); };
    if runs.next().is_some() {
        return Ok(None);
    }
    let mut path: Option<outline::OutlinePath> = None;
    for glyph in run.glyphs {
        let physical = glyph.physical((0.0, run.line_y), 1.0);
        let key = physical.cache_key;
        let Some(font) = fonts.get_font(key.font_id, key.font_weight) else { return Ok(None); };
        let swash_font = font.as_swash();
        // Keep color and bitmap strikes on Swash's original rendering path.
        if [b"COLR", b"CBDT", b"sbix", b"SVG ", b"EBDT"].iter()
            .any(|tag| swash_font.table(u32::from_be_bytes(**tag)).is_some()) {
            return Ok(None);
        }
        let Some(commands) = cache.get_outline_commands(&mut fonts, key) else {
            return Ok(None);
        };
        if let Some(part) = outline::OutlinePath::from_gpu_commands(
            commands, physical.x as f32, physical.y as f32,
        ) {
            if let Some(merged) = path.as_mut() {
                merged.append(part);
            } else {
                path = Some(part);
            }
        }
    }
    let advance = run.line_w / scale;
    let Some(path) = path else {
        return Ok(Some(vec![0.0, 0.0, 0.0, 0.0, advance, 0.0, 0.0, 0.0, 0.0]));
    };
    let padding = distance_range.clamp(1, 8) + 2;
    let left = path.bounds.min_x.floor() as i32 - padding;
    let bottom = path.bounds.min_y.floor() as i32 - padding;
    let right = path.bounds.max_x.ceil() as i32 + padding;
    let top = path.bounds.max_y.ceil() as i32 + padding;
    let mut output = vec![(right - left) as f32, (top - bottom) as f32,
        left as f32 / scale, outline_screen_offset_y(run.line_y, top) / scale - run.line_y / scale,
        advance, path.bounds.min_x / scale, (run.line_y - path.bounds.max_y) / scale,
        path.bounds.max_x / scale, (run.line_y - path.bounds.min_y) / scale];
    if distance_range > 0 {
        path.append_screen_edges(&mut output, left, top);
    }
    Ok(Some(output))
}

#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_renderSized(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    text: JString,
    argb: jint,
    style_flags: jint,
    font_size: jfloat,
    raster_scale: jfloat,
) -> jbyteArray {
    let result = with_text_and_shape(
        &mut env,
        handle,
        text,
        style_flags,
        font_size.max(1.0),
        raster_scale.max(1.0),
        ShapeReuse::Consume,
        |buffer, engine, scale, _| {
            rasterize(
                buffer,
                engine,
                argb as u32,
                scale,
                style_flags,
                font_size.max(1.0),
            )
        },
    );
    encode_render_result(&mut env, result)
}

/// Rasterizes shaped monochrome glyphs directly from swash outlines. This is deliberately a
/// separate entry point so older callers keep the existing Alpha-mask contract. The returned
/// payload uses the normal COSM header and stores the normalized outline SDF in the alpha byte
/// of each packed pixel, marked with RASTER_MODEL_OUTLINE_SDF.
#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_renderOutlineSdfSized(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    text: JString,
    style_flags: jint,
    font_size: jfloat,
    raster_scale: jfloat,
    distance_range: jint,
) -> jbyteArray {
    let result = with_text_and_shape(
        &mut env,
        handle,
        text,
        style_flags,
        font_size.max(1.0),
        raster_scale.max(1.0),
        ShapeReuse::Consume,
        |buffer, engine, scale, _| {
            outline_sdf_rasterize(
                buffer,
                engine,
                scale,
                style_flags,
                font_size.max(1.0),
                distance_range.max(1) as f32,
            )
        },
    );
    encode_render_result(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_renderMsdfSized(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    text: JString,
    style_flags: jint,
    font_size: jfloat,
    raster_scale: jfloat,
    distance_range: jint,
) -> jbyteArray {
    let result = with_text_and_shape(
        &mut env,
        handle,
        text,
        style_flags,
        font_size.max(1.0),
        raster_scale.max(1.0),
        ShapeReuse::Consume,
        |buffer, engine, scale, _| {
            outline_msdf_rasterize(
                buffer,
                engine,
                scale,
                style_flags,
                distance_range.max(1) as f32,
            )
        },
    );
    encode_render_result(&mut env, result)
}

fn encode_render_result(env: &mut JNIEnv, result: Result<Vec<u8>, String>) -> jbyteArray {
    match result {
        Ok(bytes) => match env.byte_array_from_slice(&bytes) {
            Ok(array) => array.into_raw(),
            Err(error) => {
                throw(env, &error.to_string());
                ptr::null_mut()
            }
        },
        Err(message) => {
            throw(env, &message);
            ptr::null_mut()
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_clusterRangesSized(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    text: JString,
    style_flags: jint,
    font_size: jfloat,
) -> jintArray {
    let result = with_text(
        &mut env,
        handle,
        text,
        style_flags,
        font_size.max(1.0),
        1.0,
        |buffer, _, _, value| {
            let mut ranges = Vec::<(usize, usize)>::new();
            for run in buffer.layout_runs() {
                for glyph in run.glyphs {
                    if glyph.end > glyph.start {
                        ranges.push((glyph.start, glyph.end));
                    }
                }
            }
            ranges.sort_unstable();
            ranges.dedup();
            let mut encoded = Vec::<jint>::with_capacity(ranges.len() * 2);
            for (start, end) in ranges {
                if start <= value.len() && end <= value.len()
                    && value.is_char_boundary(start) && value.is_char_boundary(end)
                {
                    encoded.push(utf16_offset(value, start));
                    encoded.push(utf16_offset(value, end));
                }
            }
            Ok(encoded)
        },
    );
    match result {
        Ok(values) => match env.new_int_array(values.len() as i32) {
            Ok(array) => {
                if let Err(error) = env.set_int_array_region(&array, 0, &values) {
                    throw(&mut env, &error.to_string());
                    ptr::null_mut()
                } else {
                    array.into_raw()
                }
            }
            Err(error) => {
                throw(&mut env, &error.to_string());
                ptr::null_mut()
            }
        },
        Err(message) => {
            throw(&mut env, &message);
            ptr::null_mut()
        }
    }
}

/// Safe fixed-width character split endpoints; empty means preserve the original run. Both logical and
/// raster sizes are checked because shaping can depend on size (e.g. optical-size fonts).
#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_monospaceSplitPointsSized(
    mut env: JNIEnv, _class: JClass, handle: jlong, text: JString,
    style_flags: jint, font_size: jfloat, raster_scale: jfloat,
) -> jintArray {
    let result = with_text(&mut env, handle, text, style_flags, font_size.max(1.0), 1.0,
        |buffer, engine, _, value| {
            let Some(full) = composition::snapshot(buffer) else { return Ok(vec![]); };
            let mut fonts = engine.font_system.lock().map_err(|_| "font system lock poisoned")?;
            let mut profiles = engine.composition_profiles.lock().map_err(|_| "composition lock poisoned")?;
            let face = &engine.faces[(style_flags & (STYLE_BOLD | STYLE_ITALIC)) as usize];
            let attrs = attrs_for_style(face, style_flags);
            let size = font_size.max(1.0);
            // Profiles belong to this engine/face selection and are bounded across sizes/styles.
            let profile = profiles.get_or_insert_with((style_flags, size.to_bits()), ||
                std::sync::Arc::new(composition::CharacterProfile::new(&mut fonts, &attrs, size)));
            let points = profile.boundaries(&mut fonts, &attrs, size, value);
            if points.is_empty() { return Ok(vec![]); }
            let mut points = composition::refine(&mut fonts, &attrs, size, value, &full, &profile, points);
            if points.is_empty() { return Ok(vec![]); }
            let scaled_size = size * raster_scale.max(1.0);
            if scaled_size != size {
                let scaled = profiles.get_or_insert_with((style_flags, scaled_size.to_bits()), ||
                    std::sync::Arc::new(composition::CharacterProfile::new(&mut fonts, &attrs, scaled_size)));
                let allowed = scaled.boundaries(&mut fonts, &attrs, scaled_size, value);
                if !points.iter().all(|p| allowed.contains(p)) { return Ok(vec![]); }
                points = composition::refine_scaled(&mut fonts, &attrs, scaled_size, value, &scaled, points);
                if points.is_empty() || !composition::matches(&mut fonts, &attrs, size, value,
                        &full, &profile, &points) { return Ok(vec![]); }
            }
            // Java substring offsets use UTF-16, including supplementary-plane Han characters.
            Ok(points.into_iter().skip(1).map(|p| utf16_offset(value, p)).collect::<Vec<_>>())
        });
    match result {
        Ok(values) => match env.new_int_array(values.len() as i32) {
            Ok(array) => {
                if let Err(error) = env.set_int_array_region(&array, 0, &values) {
                    throw(&mut env, &error.to_string());
                    ptr::null_mut()
                } else { array.into_raw() }
            }
            Err(error) => { throw(&mut env, &error.to_string()); ptr::null_mut() }
        },
        Err(message) => { throw(&mut env, &message); ptr::null_mut() }
    }
}

/// Returns fixed-width profile flags for the logical and raster sizes. A flag is set only when
/// both sizes prove it, because optical sizing can change shaping decisions.
#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_monospaceProfileFlagsSized(
    mut env: JNIEnv, _class: JClass, handle: jlong, style_flags: jint,
    font_size: jfloat, raster_scale: jfloat,
) -> jint {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if handle == 0 {
            return Err("cosmic-text engine is closed".to_string());
        }
        let engine = unsafe { &*(handle as *const Engine) };
        let mut fonts = engine.font_system.lock().map_err(|_| "font system lock poisoned".to_string())?;
        let mut profiles = engine.composition_profiles.lock().map_err(|_| "composition lock poisoned".to_string())?;
        let face = &engine.faces[(style_flags & (STYLE_BOLD | STYLE_ITALIC)) as usize];
        let attrs = attrs_for_style(face, style_flags);
        let size = font_size.max(1.0);
        let profile = profiles.get_or_insert_with((style_flags, size.to_bits()), ||
            std::sync::Arc::new(composition::CharacterProfile::new(&mut fonts, &attrs, size)));
        let mut flags = profile.flags();
        let scaled_size = size * raster_scale.max(1.0);
        if scaled_size != size {
            let scaled = profiles.get_or_insert_with((style_flags, scaled_size.to_bits()), ||
                std::sync::Arc::new(composition::CharacterProfile::new(&mut fonts, &attrs, scaled_size)));
            flags &= scaled.flags();
        }
        Ok(flags as jint)
    }))
    .map_err(|_| "panic in cosmic-text profile probe".to_string())
    .and_then(|value| value);
    match result {
        Ok(flags) => flags,
        Err(message) => {
            throw(&mut env, &message);
            0
        }
    }
}

fn utf16_offset(value: &str, byte_offset: usize) -> jint {
    value[..byte_offset].encode_utf16().count() as jint
}

#[derive(Clone, Copy)]
enum ShapeReuse {
    None,
    Remember,
    Consume,
}

#[derive(Eq, Hash, PartialEq)]
struct MeasuredShapeKey {
    text: String,
    flags: jint,
    pixel_size: u32,
}

fn take_measured_shape<T>(
    shapes: &mut VecDeque<(MeasuredShapeKey, T)>, key: &MeasuredShapeKey,
) -> Option<T> {
    let index = shapes.iter().position(|(existing, _)| existing == key)?;
    shapes.remove(index).map(|(_, shape)| shape)
}

fn remember_measured_shape<T>(
    shapes: &mut VecDeque<(MeasuredShapeKey, T)>, key: MeasuredShapeKey, shape: T,
) {
    take_measured_shape(shapes, &key);
    if shapes.len() == 128 {
        shapes.pop_front();
    }
    shapes.push_back((key, shape));
}

fn with_text<T, F>(
    env: &mut JNIEnv,
    handle: jlong,
    text: JString,
    style_flags: jint,
    logical_font_size: f32,
    raster_scale: f32,
    operation: F,
) -> Result<T, String>
where
    F: FnOnce(&mut Buffer, &Engine, f32, &str) -> Result<T, String>,
{
    with_text_and_shape(env, handle, text, style_flags, logical_font_size, raster_scale,
                        ShapeReuse::None, operation)
}

fn with_text_and_shape<T, F>(
    env: &mut JNIEnv,
    handle: jlong,
    text: JString,
    style_flags: jint,
    logical_font_size: f32,
    raster_scale: f32,
    reuse: ShapeReuse,
    operation: F,
) -> Result<T, String>
where
    F: FnOnce(&mut Buffer, &Engine, f32, &str) -> Result<T, String>,
{
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if handle == 0 {
            return Err("cosmic-text engine is closed".to_string());
        }
        let value: String = env.get_string(&text).map_err(|e| e.to_string())?.into();
        with_str(handle, &value, style_flags, logical_font_size, raster_scale, reuse, operation)
    }))
    .map_err(|_| "panic in cosmic-text operation".to_string())?
}

/// Shapes and prepares one string on an existing engine. Kept separate from [`with_text`] so the
/// per-glyph ABI entry can reuse the exact same shaping, fallback and style resolution without
/// going through a JNI string.
fn with_str<T, F>(
    handle: jlong,
    value: &str,
    style_flags: jint,
    logical_font_size: f32,
    raster_scale: f32,
    reuse: ShapeReuse,
    operation: F,
) -> Result<T, String>
where
    F: FnOnce(&mut Buffer, &Engine, f32, &str) -> Result<T, String>,
{
    if handle == 0 {
        return Err("cosmic-text engine is closed".to_string());
    }
    let engine = unsafe { &*(handle as *const Engine) };
    let scale = raster_scale.max(1.0);
    let font_size = logical_font_size.max(1.0) * scale;
    // Only retain recent tooltip-sized segments. Consume the buffer once so rendering and
    // subsequent texture-cache hits cannot keep measured layouts alive indefinitely.
    let key = if !matches!(reuse, ShapeReuse::None) && value.len() <= 512 {
        Some(MeasuredShapeKey { text: value.to_owned(), flags: style_flags, pixel_size: font_size.to_bits() })
    } else {
        None
    };
    if let (ShapeReuse::Consume, Some(key)) = (reuse, key.as_ref()) {
        let measured = {
            let mut shapes = engine.measured_shapes.lock()
                .map_err(|_| "measured shapes lock poisoned".to_string())?;
            take_measured_shape(&mut shapes, key)
        };
        if let Some(mut buffer) = measured {
            return operation(&mut buffer, engine, scale, value);
        }
    }
    let metrics = Metrics::new(font_size, font_size * 1.4);
    let mut font_system = engine
        .font_system
        .lock()
        .map_err(|_| "font system lock poisoned".to_string())?;
    let mut buffer = Buffer::new(&mut font_system, metrics);
    buffer.set_size(None, Some(metrics.line_height * 2.0));
    // Each style slot is resolved once at engine creation. Keeping the requested weight here
    // is essential for variable fonts whose OS/2 default weight differs from the desired
    // `wght` coordinate.
    let face = &engine.faces[(style_flags & (STYLE_BOLD | STYLE_ITALIC)) as usize];
    let attrs = attrs_for_style(face, style_flags);
    buffer.set_text(value, &attrs, Shaping::Advanced, None);
    buffer.shape_until_scroll(&mut font_system, false);
    drop(font_system);
    let result = operation(&mut buffer, engine, scale, value)?;
    if let (ShapeReuse::Remember, Some(key)) = (reuse, key) {
        let mut shapes = engine.measured_shapes.lock()
            .map_err(|_| "measured shapes lock poisoned".to_string())?;
        remember_measured_shape(&mut shapes, key, buffer);
    }
    Ok(result)
}

/// ABI 16: rasterizes exactly one code point. This is the entry point the vanilla-layout
/// compatibility provider uses to fill glyph pages; it takes a code point instead of a string so
/// the Java side never has to fabricate a one-character run, and it shares the shaping/fallback
/// path so color fonts (emoji) resolve exactly like the modern renderer.
#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_renderGlyphSized(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    code_point: jint,
    argb: jint,
    style_flags: jint,
    font_size: jfloat,
    raster_scale: jfloat,
) -> jbyteArray {
    let character = match u32::try_from(code_point).ok().and_then(char::from_u32) {
        Some(value) => value,
        None => {
            throw(&mut env, &format!("invalid code point {code_point}"));
            return ptr::null_mut();
        }
    };
    let mut storage = [0u8; 4];
    let text: &str = character.encode_utf8(&mut storage);
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        with_str(handle, text, style_flags, font_size.max(1.0), raster_scale.max(1.0),
                 ShapeReuse::None, |buffer, engine, scale, _| {
                     rasterize(buffer, engine, argb as u32, scale, style_flags, font_size.max(1.0))
                 })
    }))
    .map_err(|_| "panic in cosmic-text operation".to_string())
    .and_then(|value| value);
    encode_render_result(&mut env, result)
}

fn rasterize(
    buffer: &mut Buffer,
    engine: &Engine,
    argb: u32,
    scale: f32,
    style_flags: jint,
    logical_font_size: f32,
) -> Result<Vec<u8>, String> {
    let mut cache = engine
        .swash_cache
        .lock()
        .map_err(|_| "swash cache lock poisoned".to_string())?;
    let mut font_system = engine
        .font_system
        .lock()
        .map_err(|_| "font system lock poisoned".to_string())?;
    rasterize_locked(buffer, engine, &mut font_system, &mut cache, argb, scale, style_flags, logical_font_size)
}

/// Rasterizes with the engine locks already held. The batch entry below reuses one lock
/// acquisition for a whole glyph page, exactly like the AWT page pass.
fn rasterize_locked(
    buffer: &mut Buffer,
    engine: &Engine,
    font_system: &mut FontSystem,
    cache: &mut SwashCache,
    argb: u32,
    scale: f32,
    style_flags: jint,
    logical_font_size: f32,
) -> Result<Vec<u8>, String> {
    let mut advance_px = 0.0_f32;
    let mut baseline_px = 0.0_f32;
    for (index, run) in buffer.layout_runs().enumerate() {
        advance_px = advance_px.max(run.line_w);
        if index == 0 {
            baseline_px = run.line_y;
        }
    }
    let color = Color::rgba(
        ((argb >> 16) & 0xFF) as u8,
        ((argb >> 8) & 0xFF) as u8,
        (argb & 0xFF) as u8,
        ((argb >> 24) & 0xFF) as u8,
    );
    let mut renderer = RasterRenderer::new(font_system, cache);
        for run in buffer.layout_runs() {
            for glyph in run.glyphs {
                let physical = glyph.physical((0.0, run.line_y), 1.0);
                let glyph_color = glyph.color_opt.map_or(color, |some| some);
                renderer.glyph(physical, glyph_color);
            }
            cosmic_text::render_decoration(&mut renderer, &run, color);
        }
        let model_flags = renderer.model_flags;
        let mut rects = renderer.rects;

        if model_flags == 0 || rects.is_empty() {
            return Ok(encode_raster(
                0,
                0,
                0,
                0,
                advance_px / scale,
                baseline_px / scale,
                scale,
                model_flags,
                &[],
            ));
        }

        // Keep the source flags for the complete texture. Synthetic bold below only duplicates
        // caller-colored mask pixels; native color pixels remain untouched.
        let raster_model_flags = model_flags;

        let face = &engine.faces[(style_flags & (STYLE_BOLD | STYLE_ITALIC)) as usize];
        if face.synthetic_bold {
            // Match the legacy/AWT one-GUI-pixel faux-bold stroke while keeping real bold faces and
            // variable `wght` instances untouched. Mask glyphs are tinted with the requested color;
            // decoration rectangles and native color glyphs are not expanded.
            let size_ratio = logical_font_size / engine.font_size.max(1.0);
            let stroke = (scale * size_ratio).round().max(1.0) as i32;
            let original_len = rects.len();
            for index in 0..original_len {
                let rect = rects[index];
                if rect.w != 1
                    || rect.h != 1
                    || rect.color.r() != color.r()
                    || rect.color.g() != color.g()
                    || rect.color.b() != color.b()
                {
                    continue;
                }
                for offset in 1..=stroke {
                    let mut duplicate = rect;
                    duplicate.x = duplicate.x.saturating_add(offset);
                    rects.push(duplicate);
                }
            }
        }

        return encode_rects(rects, advance_px, baseline_px, scale, raster_model_flags);
}

fn outline_sdf_rasterize(
    buffer: &mut Buffer,
    engine: &Engine,
    scale: f32,
    style_flags: jint,
    _logical_font_size: f32,
    distance_range: f32,
) -> Result<Vec<u8>, String> {
    // Underline and strike-through are rectangles rather than glyph outlines. Preserve the
    // existing raster path for those calls instead of silently dropping decorations.
    if style_flags & (STYLE_UNDERLINE | STYLE_STRIKETHROUGH) != 0 {
        return Err("outline SDF does not handle text decorations".to_string());
    }
    let face = &engine.faces[(style_flags & (STYLE_BOLD | STYLE_ITALIC)) as usize];
    if face.synthetic_bold {
        return Err("outline SDF does not synthesize bold strokes".to_string());
    }
    let mut advance_px = 0.0_f32;
    let mut baseline_px = 0.0_f32;
    let mut paths: Option<outline::OutlinePath> = None;
    for (index, run) in buffer.layout_runs().enumerate() {
        advance_px = advance_px.max(run.line_w);
        if index == 0 {
            baseline_px = run.line_y;
        }
    }
    let mut cache = engine
        .swash_cache
        .lock()
        .map_err(|_| "swash cache lock poisoned".to_string())?;
    let mut font_system = engine
        .font_system
        .lock()
        .map_err(|_| "font system lock poisoned".to_string())?;
    for run in buffer.layout_runs() {
        for glyph in run.glyphs {
            let physical = glyph.physical((0.0, run.line_y), 1.0);
            // Color glyphs can expose a geometric color outline through swash, but flattening
            // that outline into a tintable SDF would lose the glyph's intrinsic palette.
            let monochrome = matches!(
                cache.get_image(&mut font_system, physical.cache_key).as_ref().map(|image| image.content),
                Some(SwashContent::Mask)
            );
            if !monochrome {
                return Err("outline SDF requires a monochrome glyph".to_string());
            }
            let Some(commands) = cache.get_outline_commands(&mut font_system, physical.cache_key) else {
                return Err("outline unavailable for shaped glyph".to_string());
            };
            let Some(path) = outline::OutlinePath::from_commands(commands, physical.x as f32, physical.y as f32) else {
                continue;
            };
            if let Some(existing) = paths.as_mut() {
                existing.append(path);
            } else {
                paths = Some(path);
            }
        }
    }
    drop(font_system);
    drop(cache);
    let Some(path) = paths else {
        return Ok(encode_raster_field(
            0, 0, 0, 0, advance_px / scale, baseline_px / scale, scale,
            RASTER_MODEL_OUTLINE_SDF | RASTER_MODEL_PAYLOAD_ALPHA8, &[], 1,
        ));
    };
    let padding = distance_range.ceil() as i32 + 2;
    let min_x = path.bounds.min_x.floor() as i32 - padding;
    let min_y = path.bounds.min_y.floor() as i32 - padding;
    let max_x = path.bounds.max_x.ceil() as i32 + padding;
    let max_y = path.bounds.max_y.ceil() as i32 + padding;
    let width = max_x.saturating_sub(min_x);
    let height = max_y.saturating_sub(min_y);
    if width <= 0 || height <= 0 || width > MAX_TEXTURE_DIMENSION || height > MAX_TEXTURE_DIMENSION {
        return Err(format!("invalid outline SDF raster size {width}x{height}"));
    }
    let mut pixels = path.rasterize_sdf(min_x, min_y, width as usize, height as usize, distance_range);
    // swash outlines use the font Cartesian Y direction while the COSM payload is consumed
    // as a top-to-bottom screen image. Keep the geometric bounds and baseline unchanged, but
    // reverse rows so the uploaded field has the same orientation as the legacy raster path.
    flip_raster_rows(&mut pixels, width as usize, height as usize);
    // Outline commands use a Cartesian Y axis and are translated by the glyph baseline.
    // After row reversal, the image top is the Cartesian max-Y edge.  Encoding min_y here
    // (which is the old bottom-edge value) makes fonts with a large ascender render too low.
    // Convert the top edge back to the same screen-space offset used by encode_rects.
    let screen_offset_y = outline_screen_offset_y(baseline_px, max_y);
    Ok(encode_raster_field(
        width,
        height,
        min_x,
        screen_offset_y as i32,
        advance_px / scale,
        baseline_px / scale,
        scale,
        RASTER_MODEL_MASK | RASTER_MODEL_OUTLINE_SDF | RASTER_MODEL_PAYLOAD_ALPHA8,
        &pixels, 1,
    ))
}

fn outline_msdf_rasterize(
    buffer: &mut Buffer,
    engine: &Engine,
    scale: f32,
    style_flags: jint,
    distance_range: f32,
) -> Result<Vec<u8>, String> {
    if style_flags & (STYLE_UNDERLINE | STYLE_STRIKETHROUGH) != 0 {
        return Err("MSDF does not handle text decorations".to_string());
    }
    let face = &engine.faces[(style_flags & (STYLE_BOLD | STYLE_ITALIC)) as usize];
    if face.synthetic_bold {
        return Err("MSDF does not synthesize bold strokes".to_string());
    }
    let mut advance_px = 0.0_f32;
    let mut baseline_px = 0.0_f32;
    for (index, run) in buffer.layout_runs().enumerate() {
        advance_px = advance_px.max(run.line_w);
        if index == 0 { baseline_px = run.line_y; }
    }
    let mut cache = engine.swash_cache.lock().map_err(|_| "swash cache lock poisoned".to_string())?;
    let mut font_system = engine.font_system.lock().map_err(|_| "font system lock poisoned".to_string())?;
    let mut paths: Option<outline::OutlinePath> = None;
    for run in buffer.layout_runs() {
        for glyph in run.glyphs {
            let physical = glyph.physical((0.0, run.line_y), 1.0);
            let monochrome = matches!(
                cache.get_image(&mut font_system, physical.cache_key).as_ref().map(|image| image.content),
                Some(SwashContent::Mask)
            );
            if !monochrome { return Err("MSDF requires a monochrome glyph".to_string()); }
            let Some(commands) = cache.get_outline_commands(&mut font_system, physical.cache_key) else {
                return Err("outline unavailable for shaped glyph".to_string());
            };
            let Some(path) = outline::OutlinePath::from_commands(commands, physical.x as f32, physical.y as f32) else {
                continue;
            };
            if let Some(existing) = paths.as_mut() { existing.append(path); } else { paths = Some(path); }
        }
    }
    drop(font_system);
    drop(cache);
    let Some(path) = paths else {
        return Ok(encode_raster_field(0, 0, 0, 0, advance_px / scale, baseline_px / scale, scale,
            RASTER_MODEL_OUTLINE_MSDF | RASTER_MODEL_PAYLOAD_RGB8, &[], 3));
    };
    let padding = distance_range.ceil() as i32 + 2;
    let min_x = path.bounds.min_x.floor() as i32 - padding;
    let min_y = path.bounds.min_y.floor() as i32 - padding;
    let max_x = path.bounds.max_x.ceil() as i32 + padding;
    let max_y = path.bounds.max_y.ceil() as i32 + padding;
    let width = max_x.saturating_sub(min_x);
    let height = max_y.saturating_sub(min_y);
    if width <= 0 || height <= 0 || width > MAX_TEXTURE_DIMENSION || height > MAX_TEXTURE_DIMENSION {
        return Err(format!("invalid MSDF raster size {width}x{height}"));
    }
    let mut pixels = path.rasterize_msdf(min_x, min_y, width as usize, height as usize, distance_range);
    flip_raster_rows(&mut pixels, width as usize, height as usize);
    let screen_offset_y = outline_screen_offset_y(baseline_px, max_y);
    Ok(encode_raster_field(width, height, min_x, screen_offset_y as i32,
        advance_px / scale, baseline_px / scale, scale,
        RASTER_MODEL_MASK | RASTER_MODEL_OUTLINE_MSDF | RASTER_MODEL_PAYLOAD_RGB8, &pixels, 3))
}

fn outline_screen_offset_y(baseline_px: f32, padded_max_y: i32) -> f32 {
    // max_y is in the same physical pixel space as baseline_px.  The factor of two removes
    // the baseline translation already present in the outline command coordinates while keeping
    // the transparent SDF padding attached to the glyph image.
    baseline_px * 2.0 - padded_max_y as f32
}

fn flip_raster_rows(pixels: &mut [u32], width: usize, height: usize) {
    if width == 0 || height <= 1 { return; }
    for row in 0..(height / 2) {
        let other = height - 1 - row;
        for column in 0..width {
            pixels.swap(row * width + column, other * width + column);
        }
    }
}

fn encode_rects(
    rects: Vec<PixelRect>,
    advance_px: f32,
    baseline_px: f32,
    scale: f32,
    raster_model_flags: u32,
) -> Result<Vec<u8>, String> {
    if rects.is_empty() {
        return Ok(encode_raster(
            0,
            0,
            0,
            0,
            advance_px / scale,
            baseline_px / scale,
            scale,
            raster_model_flags,
            &[],
        ));
    }
    // Keep transparent texels around the tight glyph bounds. Java draws the complete 0..1 UV
    // range with linear minification; without this guard, edge taps can repeat top-row coverage at
    // the bottom of a line and show up as isolated bright pixels below otherwise normal text.
    let min_x = rects
        .iter()
        .map(|r| r.x)
        .min()
        .unwrap_or(0)
        .saturating_sub(RASTER_PADDING);
    let min_y = rects
        .iter()
        .map(|r| r.y)
        .min()
        .unwrap_or(0)
        .saturating_sub(RASTER_PADDING);
    let max_x = rects
        .iter()
        .map(|r| r.x.saturating_add(r.w as i32))
        .max()
        .unwrap_or(0)
        .saturating_add(RASTER_PADDING);
    let max_y = rects
        .iter()
        .map(|r| r.y.saturating_add(r.h as i32))
        .max()
        .unwrap_or(0)
        .saturating_add(RASTER_PADDING);
    let width = max_x.saturating_sub(min_x);
    let height = max_y.saturating_sub(min_y);
    if width <= 0 || height <= 0 || width > MAX_TEXTURE_DIMENSION || height > MAX_TEXTURE_DIMENSION
    {
        return Err(format!("invalid cosmic-text raster size {width}x{height}"));
    }
    let mut pixels = vec![0_u32; width as usize * height as usize];
    for rect in rects {
        let x0 = (rect.x - min_x).max(0);
        let y0 = (rect.y - min_y).max(0);
        let x1 = (x0 + rect.w as i32).min(width);
        let y1 = (y0 + rect.h as i32).min(height);
        let src = ((rect.color.a() as u32) << 24)
            | ((rect.color.r() as u32) << 16)
            | ((rect.color.g() as u32) << 8)
            | rect.color.b() as u32;
        for y in y0..y1 {
            for x in x0..x1 {
                let index = y as usize * width as usize + x as usize;
                pixels[index] = blend_src_over(pixels[index], src);
            }
        }
    }
    // Keep straight RGBA in the ABI. The Java upload boundary performs the final premultiplication
    // in float for Kirino's RGBA16F path, while the legacy RGBA8 path preserves the old result.
    encode_raster(
        width,
        height,
        min_x,
        min_y,
        advance_px / scale,
        baseline_px / scale,
        scale,
        raster_model_flags,
        &pixels,
    )
    .pipe(Ok)
}

fn blend_src_over(dst: u32, src: u32) -> u32 {
    let sa = (src >> 24) & 0xFF;
    if sa == 255 || dst == 0 {
        return src;
    }
    let da = (dst >> 24) & 0xFF;
    let out_a = sa + da * (255 - sa) / 255;
    if out_a == 0 {
        return 0;
    }
    let blend = |shift: u32| {
        let sc = (src >> shift) & 0xFF;
        let dc = (dst >> shift) & 0xFF;
        (sc * sa + dc * da * (255 - sa) / 255) / out_a
    };
    (out_a << 24) | (blend(16) << 16) | (blend(8) << 8) | blend(0)
}

#[allow(clippy::too_many_arguments)]
fn encode_raster(
    width: i32,
    height: i32,
    offset_x: i32,
    offset_y: i32,
    advance: f32,
    baseline: f32,
    scale: f32,
    model_flags: u32,
    pixels: &[u32],
) -> Vec<u8> {
    let mut bytes = Vec::with_capacity(HEADER_SIZE + pixels.len() * 4);
    bytes.extend_from_slice(&RASTER_MAGIC.to_le_bytes());
    bytes.extend_from_slice(&width.to_le_bytes());
    bytes.extend_from_slice(&height.to_le_bytes());
    bytes.extend_from_slice(&offset_x.to_le_bytes());
    bytes.extend_from_slice(&offset_y.to_le_bytes());
    bytes.extend_from_slice(&advance.to_le_bytes());
    bytes.extend_from_slice(&baseline.to_le_bytes());
    bytes.extend_from_slice(&scale.to_le_bytes());
    bytes.extend_from_slice(&model_flags.to_le_bytes());
    for pixel in pixels {
        bytes.extend_from_slice(&pixel.to_le_bytes());
    }
    bytes
}

/// Encodes outline fields without carrying an unused fourth channel. The native rasterizer
/// internally uses u32 pixels for cheap SIMD writes, then packs the requested channels once at
/// the JNI boundary. Java can consume the compact bytes directly.
#[allow(clippy::too_many_arguments)]
fn encode_raster_field(
    width: i32,
    height: i32,
    offset_x: i32,
    offset_y: i32,
    advance: f32,
    baseline: f32,
    scale: f32,
    model_flags: u32,
    pixels: &[u32],
    channels: usize,
) -> Vec<u8> {
    let channels = channels.clamp(1, 3);
    let mut bytes = Vec::with_capacity(HEADER_SIZE + pixels.len() * channels);
    bytes.extend_from_slice(&RASTER_MAGIC.to_le_bytes());
    bytes.extend_from_slice(&width.to_le_bytes());
    bytes.extend_from_slice(&height.to_le_bytes());
    bytes.extend_from_slice(&offset_x.to_le_bytes());
    bytes.extend_from_slice(&offset_y.to_le_bytes());
    bytes.extend_from_slice(&advance.to_le_bytes());
    bytes.extend_from_slice(&baseline.to_le_bytes());
    bytes.extend_from_slice(&scale.to_le_bytes());
    bytes.extend_from_slice(&model_flags.to_le_bytes());
    for pixel in pixels {
        if channels == 1 {
            bytes.push((pixel >> 24) as u8);
        } else {
            bytes.push(*pixel as u8);
            bytes.push((pixel >> 8) as u8);
            bytes.push((pixel >> 16) as u8);
        }
    }
    bytes
}

fn throw(env: &mut JNIEnv, message: &str) {
    let _ = env.throw_new("java/lang/IllegalStateException", message);
}

trait Pipe: Sized {
    fn pipe<T>(self, f: impl FnOnce(Self) -> T) -> T {
        f(self)
    }
}
impl<T> Pipe for T {}

#[cfg(test)]
mod tests {
    #[test]
    fn retaining_a_new_shape_evicts_only_the_oldest() {
        let key = |index: usize| MeasuredShapeKey {
            text: index.to_string(), flags: 0, pixel_size: 18f32.to_bits(),
        };
        let mut shapes = VecDeque::new();
        for index in 0..128 {
            remember_measured_shape(&mut shapes, key(index), index);
        }
        remember_measured_shape(&mut shapes, key(0), 1000);
        remember_measured_shape(&mut shapes, key(128), 128);
        assert_eq!(shapes.len(), 128);
        assert_eq!(take_measured_shape(&mut shapes, &key(1)), None);
        assert_eq!(take_measured_shape(&mut shapes, &key(0)), Some(1000));
        assert_eq!(take_measured_shape(&mut shapes, &key(127)), Some(127));
        assert_eq!(take_measured_shape(&mut shapes, &key(128)), Some(128));
    }

    #[test]
    fn outline_screen_offset_uses_top_edge_after_row_flip() {
        // A baseline at 10 px and a padded Cartesian top at 18 px maps to the
        // same screen-space top as the regular raster path: 2*10 - 18 = 2.
        assert_eq!(super::outline_screen_offset_y(10.0, 18), 2.0);
    }

    use super::*;
    use std::path::Path;
    use std::sync::Arc;

    fn load_test_font(path: &str) -> Option<(cosmic_text::fontdb::Database, Vec<FaceRecord>)> {
        let bytes = std::fs::read(Path::new(path)).ok()?;
        let mut db = cosmic_text::fontdb::Database::new();
        db.load_font_source(cosmic_text::fontdb::Source::Binary(Arc::new(bytes)));
        let catalog = build_face_catalog(&db);
        Some((db, catalog))
    }

    #[test]
    fn normalizes_face_names_without_style_punctuation() {
        assert_eq!(normalize_font_name("MiSans Demi-Bold"), "misansdemibold");
        assert_eq!(normalize_font_name("  Noto Sans SC  "), "notosanssc");
    }

    #[test]
    fn converts_native_utf8_cluster_offsets_to_java_utf16_indices() {
        let value = "a😀中b";
        assert_eq!(utf16_offset(value, 0), 0);
        assert_eq!(utf16_offset(value, 1), 1);
        assert_eq!(utf16_offset(value, 5), 3);
        assert_eq!(utf16_offset(value, 8), 4);
        assert_eq!(utf16_offset(value, value.len()), 5);
    }

    #[test]
    fn variant_override_can_only_switch_font() {
        let face = |weight, style| ResolvedFace {
            id: ID::dummy(),
            family: "Example".to_string(),
            render_family: "Example".to_string(),
            weight,
            style,
            post_script_name: "Example".to_string(),
            synthetic_bold: false,
        };
        let automatic = [
            face(Weight::NORMAL, Style::Normal),
            face(Weight::BOLD, Style::Normal),
            face(Weight::NORMAL, Style::Italic),
            face(Weight::BOLD, Style::Italic),
        ];

        assert_eq!(
            override_request(&automatic, 0, true),
            (Weight::NORMAL, Style::Normal)
        );
        assert_eq!(
            override_request(&automatic, 1, true),
            (Weight::NORMAL, Style::Normal)
        );
        assert_eq!(
            override_request(&automatic, 2, true),
            (Weight::NORMAL, Style::Normal)
        );
        assert_eq!(
            override_request(&automatic, 3, true),
            (Weight::NORMAL, Style::Normal)
        );
        assert_eq!(
            override_request(&automatic, 3, false),
            (Weight::BOLD, Style::Italic)
        );
    }

    #[test]
    fn style_flags_enable_native_text_decorations() {
        let face = ResolvedFace {
            id: ID::dummy(),
            family: "Example".to_string(),
            render_family: "Example".to_string(),
            weight: Weight::NORMAL,
            style: Style::Normal,
            post_script_name: "Example".to_string(),
            synthetic_bold: false,
        };
        let attrs = attrs_for_style(&face, STYLE_UNDERLINE | STYLE_STRIKETHROUGH);

        assert_eq!(attrs.text_decoration.underline, UnderlineStyle::Single);
        assert!(attrs.text_decoration.strikethrough);
    }

    #[test]
    fn automatic_bold_faces_never_reduce_configured_weight() {
        let db = cosmic_text::fontdb::Database::new();
        let catalog = Vec::new();

        for (base_weight, expected_bold_weight) in [
            (Weight::NORMAL, Weight::BOLD),
            (Weight::BOLD, Weight::BOLD),
            (Weight(800), Weight(800)),
            (Weight::BLACK, Weight::BLACK),
        ] {
            let base = ResolvedFace {
                id: ID::dummy(),
                family: "Example".to_string(),
                render_family: "Example".to_string(),
                weight: base_weight,
                style: Style::Normal,
                post_script_name: "Example".to_string(),
                synthetic_bold: false,
            };

            let faces = build_automatic_faces(&db, &catalog, &base);
            assert_eq!(faces[0].weight, base_weight);
            assert_eq!(faces[0].style, Style::Normal);
            assert_eq!(faces[1].weight, expected_bold_weight);
            assert_eq!(faces[1].style, Style::Normal);
            assert_eq!(faces[1].synthetic_bold, base_weight.0 < Weight::SEMIBOLD.0);
            assert_eq!(faces[2].weight, base_weight);
            assert_eq!(faces[2].style, Style::Italic);
            assert_eq!(faces[3].weight, expected_bold_weight);
            assert_eq!(faces[3].style, Style::Italic);
            assert_eq!(faces[3].synthetic_bold, base_weight.0 < Weight::SEMIBOLD.0);
        }
    }

    #[test]
    fn resolves_misans_typographic_subfamily_when_installed() {
        let Some((db, catalog)) = load_test_font(r"C:\Windows\Fonts\MiSans-Demibold.ttf") else {
            return;
        };
        let mut warnings = Vec::new();
        let resolved = resolve_selector(
            &db,
            &catalog,
            &HashMap::new(),
            "MiSans DemiBold",
            Weight::NORMAL,
            Style::Normal,
            &mut warnings,
        )
        .expect("MiSans Demibold face should resolve")
        .1;
        assert_eq!(resolved.family, "MiSans");
        assert_eq!(resolved.weight, Weight::SEMIBOLD);
        assert_eq!(resolved.style, Style::Normal);
    }

    #[test]
    fn keeps_requested_weight_for_variable_family_when_installed() {
        let Some((db, catalog)) = load_test_font(r"C:\Windows\Fonts\NotoSansSC-VF.ttf") else {
            return;
        };
        let aliases = HashMap::new();
        let mut warnings = Vec::new();
        let regular = resolve_selector(
            &db,
            &catalog,
            &aliases,
            "Noto Sans SC",
            Weight::NORMAL,
            Style::Normal,
            &mut warnings,
        )
        .expect("variable family should resolve")
        .1;
        assert_eq!(regular.weight, Weight::NORMAL);

        let faces = build_automatic_faces(&db, &catalog, &regular);
        assert_eq!(faces[0].weight, Weight::NORMAL);
        assert_eq!(faces[1].weight, Weight::BOLD);
        assert!(!faces[1].synthetic_bold);
        assert!(!faces[3].synthetic_bold);

        let medium = resolve_selector(
            &db,
            &catalog,
            &aliases,
            "Noto Sans SC Medium",
            Weight::NORMAL,
            Style::Normal,
            &mut warnings,
        )
        .expect("variable named instance should resolve")
        .1;
        assert_eq!(medium.weight, Weight::MEDIUM);
    }

    #[test]
    fn configured_weight_selects_variable_wght_when_installed() {
        let Some((db, catalog)) = load_test_font(r"C:\Windows\Fonts\NotoSansSC-VF.ttf") else {
            return;
        };
        let mut warnings = Vec::new();
        let resolved = resolve_selector(
            &db,
            &catalog,
            &HashMap::new(),
            "Noto Sans SC",
            configured_weight(350, Weight::NORMAL),
            Style::Normal,
            &mut warnings,
        )
        .expect("variable family should resolve")
        .1;
        assert_eq!(resolved.weight, Weight(350));
    }

    #[test]
    fn render_family_is_the_real_family_name_when_installed() {
        let Some((db, catalog)) = load_test_font(r"C:\Windows\Fonts\MiSans-Demibold.ttf") else {
            return;
        };
        let mut warnings = Vec::new();
        let resolved = resolve_selector(
            &db,
            &catalog,
            &HashMap::new(),
            "MiSans DemiBold",
            Weight::NORMAL,
            Style::Normal,
            &mut warnings,
        )
        .expect("MiSans Demibold face should resolve")
        .1;
        assert_eq!(resolved.render_family, resolved.family);
    }

    #[test]
    fn buffer_layout_uses_resolved_render_family_when_installed() {
        let Some((db, catalog)) = load_test_font(r"C:\Windows\Fonts\MiSans-Demibold.ttf") else {
            return;
        };
        let mut warnings = Vec::new();
        let resolved = resolve_selector(
            &db,
            &catalog,
            &HashMap::new(),
            "MiSans DemiBold",
            Weight::NORMAL,
            Style::Normal,
            &mut warnings,
        )
        .expect("MiSans Demibold face should resolve")
        .1;
        let mut font_system = FontSystem::new_with_locale_and_db("zh-CN".to_string(), db);
        let metrics = Metrics::new(16.0, 22.0);
        let mut buffer = Buffer::new(&mut font_system, metrics);
        let attrs = Attrs::new()
            .family(Family::Name(&resolved.render_family))
            .weight(resolved.weight)
            .style(resolved.style);
        buffer.set_text("abc", &attrs, Shaping::Advanced, None);
        buffer.shape_until_scroll(&mut font_system, false);

        let used_id = buffer
            .layout_runs()
            .flat_map(|run| run.glyphs.iter())
            .map(|glyph| glyph.font_id)
            .next();
        assert_eq!(used_id, Some(resolved.id));
    }

    #[test]
    fn times_new_roman_layout_uses_resolved_render_family_when_installed() {
        let mut db = cosmic_text::fontdb::Database::new();
        db.load_system_fonts();
        let catalog = build_face_catalog(&db);
        let mut warnings = Vec::new();
        let Some((_, resolved)) = resolve_selector(
            &db,
            &catalog,
            &HashMap::new(),
            "Times New Roman",
            Weight::NORMAL,
            Style::Normal,
            &mut warnings,
        ) else {
            return;
        };
        let mut font_system = FontSystem::new_with_locale_and_db("en-US".to_string(), db);
        let metrics = Metrics::new(16.0, 22.0);
        let mut buffer = Buffer::new(&mut font_system, metrics);
        let attrs = Attrs::new()
            .family(Family::Name(&resolved.render_family))
            .weight(resolved.weight)
            .style(resolved.style);
        buffer.set_text("Times", &attrs, Shaping::Advanced, None);
        buffer.shape_until_scroll(&mut font_system, false);

        let used_id = buffer
            .layout_runs()
            .flat_map(|run| run.glyphs.iter())
            .map(|glyph| glyph.font_id)
            .next();
        assert_eq!(used_id, Some(resolved.id));
    }
}

/// ABI 16 batch entry: rasterizes a whole glyph page in one JNI call. The engine locks, shaping
/// and fallback resolution are paid once per page instead of once per glyph, which is what makes
/// the compatibility provider's cost comparable to the AWT page pass.
#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_renderGlyphBatch(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    code_points: JIntArray,
    argb: jint,
    style_flags: jint,
    font_size: jfloat,
    raster_scale: jfloat,
) -> jbyteArray {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if handle == 0 {
            return Err("cosmic-text engine is closed".to_string());
        }
        let engine = unsafe { &*(handle as *const Engine) };
        let length = env
            .get_array_length(&code_points)
            .map_err(|e| e.to_string())? as usize;
        let mut points = vec![0i32; length];
        env.get_int_array_region(&code_points, 0, &mut points)
            .map_err(|e| e.to_string())?;
        let scale = raster_scale.max(1.0);
        let logical_size = font_size.max(1.0);
        let pixel_size = logical_size * scale;
        let metrics = Metrics::new(pixel_size, pixel_size * 1.4);
        let face = &engine.faces[(style_flags & (STYLE_BOLD | STYLE_ITALIC)) as usize];
        let attrs = attrs_for_style(face, style_flags);
        let mut cache = engine
            .swash_cache
            .lock()
            .map_err(|_| "swash cache lock poisoned".to_string())?;
        let mut font_system = engine
            .font_system
            .lock()
            .map_err(|_| "font system lock poisoned".to_string())?;
        let mut output = Vec::new();
        output.extend_from_slice(&(length as u32).to_le_bytes());
        for point in points {
            let bytes = match u32::try_from(point).ok().and_then(char::from_u32) {
                Some(character) => {
                    let mut storage = [0u8; 4];
                    let text: &str = character.encode_utf8(&mut storage);
                    let mut buffer = Buffer::new(&mut font_system, metrics);
                    buffer.set_size(None, Some(metrics.line_height * 2.0));
                    buffer.set_text(text, &attrs, Shaping::Advanced, None);
                    buffer.shape_until_scroll(&mut font_system, false);
                    rasterize_locked(&mut buffer, engine, &mut font_system, &mut cache,
                        argb as u32, scale, style_flags, logical_size)?
                }
                None => Vec::new(),
            };
            output.extend_from_slice(&(bytes.len() as u32).to_le_bytes());
            output.extend_from_slice(&bytes);
        }
        Ok(output)
    }))
    .map_err(|_| "panic in cosmic-text operation".to_string())
    .and_then(|value| value);
    encode_render_result(&mut env, result)
}
#[no_mangle]
pub extern "system" fn Java_neofontrender_core_font_cosmic_CosmicNative_renderGlyphPage(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    code_points: JIntArray,
    argb: jint,
    style_flags: jint,
    font_size: jfloat,
    raster_scale: jfloat,
) -> jbyteArray {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if handle == 0 {
            return Err("cosmic-text engine is closed".to_string());
        }
        let engine = unsafe { &*(handle as *const Engine) };
        let length = env
            .get_array_length(&code_points)
            .map_err(|e| e.to_string())? as usize;
        let mut points = vec![0i32; length];
        env.get_int_array_region(&code_points, 0, &mut points)
            .map_err(|e| e.to_string())?;
        let scale = raster_scale.max(1.0);
        let logical_size = font_size.max(1.0);
        let pixel_size = logical_size * scale;
        let metrics = Metrics::new(pixel_size, pixel_size * 1.4);

        let mut text = String::new();
        let mut starts: Vec<(usize, usize)> = Vec::with_capacity(length);
        for (index, point) in points.iter().enumerate() {
            let Some(character) = u32::try_from(*point).ok().and_then(char::from_u32) else {
                continue;
            };
            starts.push((text.len(), index));
            text.push(character);
        }
        if text.is_empty() {
            return Ok(Vec::new());
        }
        let face = &engine.faces[(style_flags & (STYLE_BOLD | STYLE_ITALIC)) as usize];
        let attrs = attrs_for_style(face, style_flags);
        let mut font_system = engine
            .font_system
            .lock()
            .map_err(|_| "font system lock poisoned".to_string())?;
        let mut cache = engine
            .swash_cache
            .lock()
            .map_err(|_| "swash cache lock poisoned".to_string())?;
        let mut buffer = Buffer::new(&mut font_system, metrics);
        buffer.set_size(None, Some(metrics.line_height * 2.0));
        buffer.set_text(&text, &attrs, Shaping::Advanced, None);
        buffer.shape_until_scroll(&mut font_system, false);

        let color = Color::rgba(
            ((argb >> 16) & 0xFF) as u8,
            ((argb >> 8) & 0xFF) as u8,
            (argb & 0xFF) as u8,
            ((argb >> 24) & 0xFF) as u8,
        );
        let mut entries: Vec<(usize, Vec<u8>)> = Vec::new();
        for run in buffer.layout_runs() {
            for glyph in run.glyphs {
                let offset = match starts.binary_search_by_key(&glyph.start, |entry| entry.0) {
                    Ok(position) => starts[position].1,
                    Err(position) => {
                        if position >= starts.len() {
                            continue;
                        }
                        starts[position].1
                    }
                };
                let physical = glyph.physical((0.0, run.line_y), 1.0);
                let Some(image) = cache.get_image(&mut font_system, physical.cache_key).as_ref()
                else {
                    continue;
                };
                let width = image.placement.width as usize;
                let height = image.placement.height as usize;
                if width == 0 || height == 0 {
                    continue;
                }
                let advance = glyph.w / scale;
                let blob = match image.content {
                    SwashContent::Mask => {
                        let mut pixels = vec![0u32; width * height];
                        for index in 0..width * height {
                            let alpha = image.data[index];
                            if alpha != 0 {
                                pixels[index] = (u32::from(alpha) << 24) | (color.0 & 0x00FF_FFFF);
                            }
                        }
                        encode_raster_field(
                            width as i32,
                            height as i32,
                            image.placement.left,
                            -image.placement.top,
                            advance,
                            0.0,
                            scale,
                            RASTER_MODEL_MASK | RASTER_MODEL_PAYLOAD_ALPHA8,
                            &pixels,
                            1,
                        )
                    }
                    SwashContent::Color => {
                        let mut flat_rgb = None;
                        let mut flat = true;
                        for index in 0..width * height {
                            let base = index * 4;
                            let alpha = image.data[base + 3];
                            if alpha != 0 {
                                let rgb = (u32::from(image.data[base]) << 16)
                                    | (u32::from(image.data[base + 1]) << 8)
                                    | u32::from(image.data[base + 2]);
                                match flat_rgb {
                                    Some(previous) if previous != rgb => flat = false,
                                    None => flat_rgb = Some(rgb),
                                    _ => {}
                                }
                            }
                        }
                        let flags = if flat {
                            RASTER_MODEL_FLAT_COLOR
                        } else {
                            RASTER_MODEL_GRADIENT_COLOR
                        };
                        let mut pixels = vec![0u32; width * height];
                        for index in 0..width * height {
                            let base = index * 4;
                            let alpha = image.data[base + 3];
                            if alpha != 0 {
                                pixels[index] = (u32::from(alpha) << 24)
                                    | (u32::from(image.data[base]) << 16)
                                    | (u32::from(image.data[base + 1]) << 8)
                                    | u32::from(image.data[base + 2]);
                            }
                        }
                        encode_raster(
                            width as i32,
                            height as i32,
                            image.placement.left,
                            -image.placement.top,
                            advance,
                            0.0,
                            scale,
                            flags,
                            &pixels,
                        )
                    }
                    SwashContent::SubpixelMask => continue,
                };
                entries.push((offset, blob));
            }
        }
        let mut output = Vec::new();
        output.extend_from_slice(&(entries.len() as u32).to_le_bytes());
        for (index, blob) in entries {
            output.extend_from_slice(&(index as u32).to_le_bytes());
            output.extend_from_slice(&(blob.len() as u32).to_le_bytes());
            output.extend_from_slice(&blob);
        }
        Ok(output)
    }))
    .map_err(|_| "panic in cosmic-text operation".to_string())
    .and_then(|value| value);
    encode_render_result(&mut env, result)
}