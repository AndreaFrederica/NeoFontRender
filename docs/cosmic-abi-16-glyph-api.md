# Cosmic ABI 16：字形级栅格 API 设计（供 compat-cosmic 使用）

> 状态：设计稿，未改代码
> 关联：[原版兼容模式分析](vanilla-compat-mode-analysis.md) · [引擎命名与 compat 形态分析](engine-naming-and-compat-backends-analysis.md)
> 目标：在不改现有 ABI 15 方法语义的前提下，新增「逐码点度量 + 逐码点位图」能力，让 `compat` 可以选择 Cosmic 作为字形栅格器。

---

## 0. 结论摘要

- **ABI 15 → 16 是增量扩展**：旧方法（`measure/render/...`）签名与语义不变，只新增 2 个 JNI 方法 + 1 个版本查询。
- 新增：
  - `glyphAdvances(engine, codepoints[], styleFlags, fontSize)` → `float[]`（每个码点的逻辑 advance；`-1` 表示无字形）。
  - `renderGlyphPage(engine, codepoints[], styleFlags, fontSize, rasterScale)` → `byte[]`（`NFGP` 容器：face 表 + glyph 记录 + A8 像素）。
- **保证度量与位图同源**：两者都走「单字符 shaping → `PhysicalGlyph` → `SwashCache`」，复用 cosmic 自己的 fallback/面解析，不另写一套 `fontdb` 查询。
- **Java 侧只用 PLAIN 样式**（`styleFlags = 0`）：粗体由原版二次绘制，斜体由四边形 shear，不需要 native 合成粗斜体。
- 兼容策略：`abiVersion() != 16` 时 `compat-cosmic` 不可用，自动回退 `compat-awt`；旧 native 与旧 Java 的组合仍按现有逻辑工作。
- 预估：Rust 3–5 人日，Java 2–3 人日，测试 1–2 人日；总计 6–10 人日（与之前的评估一致）。

---

## 1. 现状（ABI 15）

### 1.1 引擎与渲染路径

`native/cosmic-text/src/lib.rs`：

- `Engine { font_system: Mutex<FontSystem>, swash_cache: Mutex<SwashCache>, ... }`（`:49-57`）。
- `with_text()`（`:1349-1387`）：把逻辑字号乘 `raster_scale`，`Metrics::new(scaled, scaled*1.4)`，`Buffer::set_text(..., Shaping::Advanced)` → `shape_until_scroll`，再交给回调。
- `rasterize()`（`:1389+`）：遍历 `layout_runs()` 的 `PhysicalGlyph`，用 `SwashCache::get_image(cache_key)` 取 `SwashImage`（`placement.left/top/width/height` + A8/Color 数据），写成像素矩形。
- 现有 JNI 都是「整串 run」粒度：`measure/render/measureSized/renderSized/...`（`CosmicNative.java:22-64`）。

### 1.2 关键内部结构

- `PhysicalGlyph { cache_key: CacheKey, x: i32, y: i32 }`（`cosmic-text/src/layout.rs:79-88`）。
- `CacheKey { font_id, glyph_id, font_size_bits, x_bin, y_bin, font_weight, flags }`（`cosmic-text/src/glyph_cache.rs:19-34`），可由 `CacheKey::new(...)` 构造，也可从 shaping 结果直接拿。
- `SwashCache::get_image(font_system, cache_key)` / `get_image_uncached(...)`（`cosmic-text/src/swash.rs:155-174`）返回 `SwashImage`：
  - `placement.left/top`：相对笔位/基线的整数偏移；
  - `placement.width/height`；
  - `data`：`Mask` 时是 A8，`Color` 时是 RGBA8，`SubpixelMask` 时是 RGB 子像素。
- `FontSystem::get_font_matches(&Attrs)`（`font/system.rs:359`）返回 primary 匹配；逐字符 fallback 在 shaping 内部完成。**这就是为什么我们不自己写 fontdb 查询，而是走「单字符 shaping」。**

---

## 2. 设计原则

1. **复用 shaping 的 fallback**：单字符 `Buffer` + `Shaping::Advanced`，让 cosmic 自己决定用哪个 face；我们从 `PhysicalGlyph.cache_key` 拿到 `font_id/glyph_id`，保证「度量面 == 位图面」。
2. **一次 JNI 一页**：256 个码点一次调用，避免 256 次往返；返回值是自描述二进制，Java 只做解析与页面拼装。
3. **位图与度量同源**：`glyphAdvances` 与 `renderGlyphPage` 都基于同一套 `PhysicalGlyph` 逻辑；Java 不混用 AWT 度量。
4. **只做单色**：compat 不支持彩色 emoji；`SwashContent::Color` 可以返回「present 但无 A8」或直接按覆盖率降级，v1 建议标记为 `COLOR` 并让 Java 跳过（按未覆盖处理），避免把彩色字形硬转灰度。
5. **确定性**：同样的 `(font, size, rasterScale, style, flags)` 产生同样的像素；缓存键包含 ABI 与 rasterBackend。
6. **向后兼容**：旧方法不动；ABI 不匹配时优雅回退。

---

## 3. 新 API（Java 侧）

```java
// CosmicNative.java
static final int ABI_VERSION = 16;

/** 16 when the native library supports glyph-level APIs.
 *  只有 ABI 16 的 native 才导出该符号；ABI 15 会先被 abiVersion() 拦下，不会调用到这里。 */
static native int glyphAbiVersion();

/**
 * Per-codepoint advance at the logical font size.
 * result[i] >= 0 : advance in GUI px
 * result[i] <  0 : codepoint has no glyph in the configured chain
 */
static native float[] glyphAdvances(long engine, int[] codepoints, int styleFlags,
                                    float fontSize);

/**
 * Rasterizes a page of codepoints into an NFGP payload (see §4).
 * Returns null on failure (Java falls back to AWT for this page).
 */
static native byte[] renderGlyphPage(long engine, int[] codepoints, int styleFlags,
                                     float fontSize, float rasterScale);
```

说明：

- `styleFlags` 在 compat 下固定 `0`（plain）；保留参数是为了未来扩展（例如 compat 之外的调用方）。
- `fontSize` 是**逻辑字号**（GUI px），`rasterScale` 是纹素倍率；native 内部按 `fontSize * rasterScale` 做 shaping/raster，返回的 `advance` 再除以 `rasterScale` 还原成 GUI px。
- 返回 `null` 而不是抛异常：compat 的页生成是「可失败、可回退」的路径，异常会让渲染线程处于不确定状态。
- `glyphAbiVersion()` 与 `abiVersion()` 分开：`abiVersion()` 继续保持 15/16 的整体 ABI 语义，`glyphAbiVersion()` 专门用于「这个 native 是否带字形 API」的探测，便于灰度。

---

## 4. NFGP 二进制格式

所有整数小端；字符串/名字不落在 payload 里（用 `nameHash`）。

### 4.1 Header（40 字节）

| 偏移 | 类型 | 字段 | 说明 |
| --- | --- | --- | --- |
| 0 | u32 | magic | `0x4E464750`（`NFGP`） |
| 4 | u16 | version | 16 |
| 6 | u16 | headerSize | 40 |
| 8 | u32 | glyphCount | 记录数 |
| 12 | u32 | faceCount | face 表项数 |
| 16 | u32 | flags | bit0=含彩色字形，bit1=含 hinting 关闭 |
| 20 | f32 | fontSize | 逻辑字号 |
| 24 | f32 | rasterScale | 纹素倍率 |
| 28 | u32 | pixelBytes | 像素 blob 总字节数 |
| 32 | u32 | reserved0 | 0 |
| 36 | u32 | reserved1 | 0 |

### 4.2 Face 表（faceCount × 32 字节）

| 偏移 | 类型 | 字段 | 说明 |
| --- | --- | --- | --- |
| 0 | u32 | faceId | 从 0 开始，稳定顺序 |
| 4 | f32 | ascentPx | 已乘 `rasterScale` |
| 8 | f32 | descentPx | 正值 |
| 12 | f32 | lineGapPx | 可 0 |
| 16 | u32 | flags | bit0=color capable |
| 20 | u32 | nameHash | face 名的 32 位哈希，仅调试 |
| 24 | u32 | reserved0 | 0 |
| 28 | u32 | reserved1 | 0 |

### 4.3 Glyph 记录（glyphCount × 44 字节）

| 偏移 | 类型 | 字段 | 说明 |
| --- | --- | --- | --- |
| 0 | u32 | codepoint | UTF-32 |
| 4 | u32 | glyphId | 调试/缓存用 |
| 8 | u32 | faceId | 指向 face 表 |
| 12 | u32 | flags | bit0=present，bit1=color，bit2=有 A8 位图 |
| 16 | f32 | advanceGui | GUI px（已除以 rasterScale） |
| 20 | i32 | bearingX | 相对笔位的左偏移（raster px） |
| 24 | i32 | bearingY | 相对基线的顶部偏移（raster px，正=向上） |
| 28 | i32 | width | 位图宽（raster px） |
| 32 | i32 | height | 位图高（raster px） |
| 36 | u32 | pixelOffset | 在像素 blob 中的偏移 |
| 40 | u32 | pixelLength | 字节数（A8 为 width*height） |

### 4.4 像素 blob

- 单色：A8，逐行 top-down，长度 `width * height`。
- 彩色（v1 不使用）：RGBA8，长度 `width * height * 4`；Java 看到 `flags.bit1` 时按未覆盖处理，交给原版位图字形。

### 4.5 Java 侧拼页

1. 找该页所有码点的记录；`present && bit2` 才画。
2. `cell` 与 `baseline` 由 `CompatPageLayout` 决定（同 AWT 路径）：`top = cellTop + baselinePx - bearingY`，`left = cellLeft + gutter + bearingX`。
3. 把 A8 复制到页的灰度缓冲；越界部分裁剪（组合记号/负 bearing）。
4. 宽度表用 `advanceGui` 按原版公式量化（§4.3 of 主报告），**不重新测量**。

---

## 5. Rust 实现方案

### 5.1 复用的函数

在 `lib.rs` 新增：

```rust
struct GlyphSample {
    codepoint: u32,
    physical: PhysicalGlyph,   // cache_key 内含 font_id/glyph_id
    advance_gui: f32,          // run.line_w / scale
    face_id: u32,
}
```

核心是一个「单字符 shaping」辅助函数：

```rust
fn sample_glyph(
    engine: &Engine,
    ch: char,
    attrs: &Attrs,
    logical_size: f32,
    scale: f32,
) -> Option<GlyphSample> {
    let scaled = (logical_size * scale).max(1.0);
    let mut fs = engine.font_system.lock().ok()?;
    let metrics = Metrics::new(scaled, scaled * 1.4);
    let mut buffer = Buffer::new(&mut fs, metrics);
    buffer.set_size(None, Some(metrics.line_height * 2.0));
    buffer.set_text(&ch.to_string(), attrs, Shaping::Advanced, None);
    buffer.shape_until_scroll(&mut fs, false);
    let run = buffer.layout_runs().next()?;
    let glyph = run.glyphs.first()?;
    if glyph.glyph_id == 0 { return None; }   // .notdef
    let physical = glyph.physical((0.0, run.line_y), 1.0);
    Some(GlyphSample {
        codepoint: ch as u32,
        physical,
        advance_gui: run.line_w / scale,
        face_id: 0, // 由 cache_key.font_id 映射到 face 表
    })
}
```

- `attrs` 用 `attrs_for_style(&engine.faces[0], 0)`（plain），保证与 Cosmic 常规文本的 face 解析一致。
- `glyph.glyph_id == 0` 视为无字形（fallback 后仍为 .notdef）。
- 单字符 shaping 不会产生 kerning/连字（没有邻居），符合 compat 的「逐码点」语义。
- `run.line_w / scale` 就是逻辑 GUI advance；与 `measureSized` 的单字符结果一致（可用测试校验）。

### 5.2 `glyphAdvances`

```
JNI 入参：int[] codepoints, styleFlags, fontSize
步骤：
  lock font_system 一次（不是每字一次）
  对每个 cp：
    sample_glyph(...)
    有 -> out[i] = advance_gui
    无 -> out[i] = -1
  return jfloatArray
```

注意：`sample_glyph` 内部每次 `Buffer::new` 会借用 `&mut fs`；如果写成「锁一次、循环里复用 Buffer」，可以避免 256 次锁竞争，但 `Buffer` 的 `set_text` 仍会重新 shape。v1 先按「每字一个 Buffer」实现，正确优先；v2 再用「复用 Buffer + `set_text`」优化。

### 5.3 `renderGlyphPage`

```
JNI 入参：int[] codepoints, styleFlags, fontSize, rasterScale
步骤：
  lock font_system + swash_cache
  faces: HashMap<fontdb::ID, u32>
  records/pixels 缓冲
  对每个 cp：
    sample_glyph(...)
    无 -> record.present = 0
    有 -> cache.get_image(font_system, physical.cache_key)
          Mask -> 复制 A8，填 placement
          Color -> record.flags |= COLOR（v1 不复制）
          SubpixelMask -> 按 Mask 的 alpha 通道近似，或标记 COLOR
  每个新 face：
    font_system.get_font(id, weight)            // system.rs:302
      -> Font::as_swash()                       // font/mod.rs:111
      -> .metrics(&[]).scale(scaled)            // ascent/descent/leading
  组装 NFGP
```

- `placement.top` 即「位图顶部相对基线」的正向距离，直接写 `bearingY`。
- `placement.left` 写 `bearingX`。
- `width/height` 为 0 的字形（空格/零宽）仍返回 record（present，无位图），Java 用它推进 advance。
- 像素数据逐字拷贝，不共享 `SwashImage` 的借用（JNI 返回后失效）。

### 5.4 线程与锁

- 现有 `Engine` 用 `Mutex<FontSystem>` / `Mutex<SwashCache>`；字形 API 同样加锁。
- 页生成是单线程的（compat 的 `CompatPageRasterizer` 单线程池），不会与 Cosmic 前台渲染并发到同一引擎——但如果用户同时开 Cosmic 引擎和 compat？不可能，引擎互斥；scoped API 的 Cosmic 引擎是独立实例。仍建议在文档里写明「同一 engine handle 不要跨线程并发调用字形 API」。

---

## 6. Java 侧集成

### 6.1 类

```
core/font/compat/
├── CompatGlyphRasterizer        // 接口：advances(page) + rasterPage(page)
├── AwtGlyphRasterizer           // 现有 AWT 实现
└── CosmicGlyphRasterizer        // 新实现，内部持有 cosmic engine handle
```

`CosmicGlyphRasterizer`：

- 复用 `CosmicRuntimeSupport.ensureLoaded()` + `CosmicNative.createEngine(...)`，字体参数与当前 `font.*` 配置一致；
- 启动时检查 `CosmicNative.glyphAbiVersion() >= 16`，否则标记 unavailable；
- `advances(int[] cps)` → `CosmicNative.glyphAdvances`；
- `rasterPage(int[] cps, ...)` → `CosmicNative.renderGlyphPage`，解析 NFGP；
- 失败（null / 解析错误 / native 异常）→ 该页标记失败，Java 用 AWT 重试一次，并记一次性日志。

### 6.2 缓存键

在现有 compat 指纹里增加：

```
rasterBackend = "cosmic"
cosmicAbi     = 16
cosmicFaceHash = createEngine 后 resolvedFace(0) 的哈希（可选）
```

这样 AWT 页与 Cosmic 页不会互相污染；升级 ABI 后旧页自动失效。

### 6.3 回退链

```
compat.rasterBackend = cosmic
  → CosmicRuntimeSupport 不可用 / glyphAbiVersion < 16
      → 全局回退 awt（记日志，F3 显示 compat/awt-fallback）
  → 单页 renderGlyphPage 失败
      → 该页用 AWT 重试；连续 N 页失败 → 全局回退 awt
```

### 6.4 与现有 Cosmic 引擎的关系

- `compat-cosmic` **不创建** `CosmicTextRenderer`，只创建 `CosmicNative` engine handle（字体 + swash）。
- 不经过 `TextRenderBackend` / `TextRenderResult`，不产生整串纹理缓存。
- 因此不会和 `engine=cosmic` 的缓存、SDF、async 队列混在一起。

---

## 7. 版本与兼容

| 组合 | 行为 |
| --- | --- |
| Java ABI 16 + native ABI 16 | 正常，`glyphAbiVersion=16` |
| Java ABI 16 + native ABI 15 | `CosmicRuntimeSupport` 现有检查直接判定不兼容（`abi != ABI_VERSION`），整个 Cosmic 不可用；compat-cosmic 回退 AWT |
| Java ABI 15 + native ABI 16 | 旧 Java 不调用新方法；`abiVersion()` 返回 16 会触发旧检查的 mismatch → Cosmic 不可用。**发布时必须成对升级** |
| Java ABI 16 + native ABI 16 但 `glyphAbiVersion=0` | 视为「无字形 API」，compat-cosmic 不可用，其余 Cosmic 功能正常 |

- `CosmicRuntimeSupport` 的临时解压目录已按库文件 SHA-256 命名（`CosmicRuntimeSupport.java:39-45`），新 native 不会复用旧 DLL。
- 建议 `ABI_VERSION` 与 `glyphAbiVersion` 同源生成（Rust 侧常量），避免 Java/Rust 各写一份。

---

## 8. 测试计划

### 8.1 单元/契约测试

- NFGP 解析：空页、全 notdef、空格/零宽、组合记号、负 bearing、彩色字形。
- `glyphAdvances` 与 `renderGlyphPage.advanceGui` 对同一码点必须一致。
- `faceId` 稳定：同一页两次调用、不同页之间同一 face 的 id 一致（在单次调用内至少自洽）。
- 边界：`fontSize=1`、`rasterScale=1/3/4`、`codepoints` 含 0/代理项/控制符。

### 8.2 Golden 测试

- 对 ASCII/Latin-1/CJK 各 1000 个码点，比较 `glyphAdvances` 与 `measureSized(String.valueOf(ch))`（应接近；差异记录分布）。
- 比较 Cosmic 页位图与 AWT 页位图的 bbox/advance（允许 ±1 px；记录差异，作为选择依据）。
- 页面 PNG 哈希在相同输入下稳定（跨进程）。

### 8.3 兼容/回退测试

- native 缺失、ABI 15、`glyphAbiVersion=0`、页调用返回 null、解析失败。
- 与 `engine=cosmic` 同时存在 scoped API 时，两套 engine handle 不互相影响。

### 8.4 性能

- 256 码点页生成：Cosmic vs AWT（冷/热），目标不超过 AWT 的 2×。
- `glyphAdvances` 1000 码点耗时；是否值得做批量 native 缓存。

---

## 9. 实施顺序与工作量

| 步骤 | 内容 | 预估 |
| --- | --- | --- |
| 1 | Rust：`glyphAbiVersion` + `glyphAdvances`（单字符 shaping） | 1–2 d |
| 2 | Rust：`renderGlyphPage` + NFGP 编码 + face 表 | 2–3 d |
| 3 | Java：`CosmicNative` 声明、`CosmicGlyphRasterizer`、NFGP 解析 | 2–3 d |
| 4 | Java：缓存键、回退链、F3/日志 | 1 d |
| 5 | 测试/基准/跨平台验证 | 1–2 d |
| **合计** | | **7–11 d** |

---

## 10. 风险

| 风险 | 说明 | 缓解 |
| --- | --- | --- |
| 单字符 shaping 的 fallback 与整串不同 | 某些脚本在上下文中会选择不同面 | compat 本来就是逐码点语义；用 `measureSized` 单字符做 golden 校验 |
| 基线/ bearing 与 AWT 不一致 | 两个栅格器的 `placement.top` 基准不同 | 以 face 的 ascent/descent 统一基线；页面拼装用 bearing，不猜 |
| 彩色 emoji | compat 不支持彩色 | v1 标记 COLOR 并按未覆盖处理；文档说明 |
| 性能 | 每字一次 `Buffer::new` + shaping | v1 正确优先；v2 复用 Buffer / 直接 swash + 自建 fallback |
| ABI 维护 | 16 之后还要演进 | 版本号 + `glyphAbiVersion` 双探测；native 与 Java 成对发布 |
| 字体链不一致 | Cosmic 的 fallback 与 compat 的 AWT 字体链可能不同 | compat-cosmic 的覆盖判断以 native 的 `advance < 0` 为准；不要混用 AWT 的 `canDisplay` |

---

## 11. 一句话总结

ABI 16 不需要重写 Cosmic，只需要在现有 `Engine` + `SwashCache` 之上加两个「单字符」入口：`glyphAdvances` 负责原版宽度表，`renderGlyphPage` 负责页位图。两者都复用 cosmic 的 shaping/fallback，保证度量和位图同源；Java 侧把它当成 `CompatGlyphRasterizer` 的一个实现，失败就回退 AWT。这样 `compat` 就可以在设置里提供 `rasterBackend = awt | cosmic`，而不影响 ABI 15 的现有调用方。
