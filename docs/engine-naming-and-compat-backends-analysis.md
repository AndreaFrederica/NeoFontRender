# 引擎命名与 compat 形态分析（sfr→awt / compat 双栅格器 / Arc3D 评估）

> 状态：分析稿，未改代码
> 关联：[原版兼容模式分析](vanilla-compat-mode-analysis.md)
> 引用：
> - `NFR:` = `src/main/java/neofontrender/`
> - `A3D:` = `Arc3D/`（本地 Arc3D 源码检出，LGPL-3.0）
> - `ARC3D-DEP:` = `gradle/scripts/dependencies.gradle`

---

## 0. 结论摘要

| 问题 | 结论 |
| --- | --- |
| `sfr` 要不要改名 `awt`？ | **要**。但只改「用户可见面 + 规范值」，保留 `sfr` 旧值别名和 `RenderingEngine.SFR` 弃用常量；内部 `sfr$` 前缀不动。工作量 0.5–1 天。 |
| compat 要不要做成两个引擎？ | **不要做成两个 engine id**。`compat` 作为引擎下拉里的**独立选项**（第五个条目），内部用 `compat.rasterBackend = awt \| cosmic` 选择字形栅格器；UI 上可以呈现为「Compat (AWT)」「Compat (Cosmic)」两个条目，但底层是同一套布局/度量/缓存。 |
| compat-cosmic 能做吗？ | **能，而且已确认要做**。ABI 15→16 增量新增 `glyphAdvances` + `renderGlyphPage` 两个 JNI 方法，复用 cosmic 的单字符 shaping/fallback；详见 [Cosmic ABI 16 设计](cosmic-abi-16-glyph-api.md)。Rust+Java+测试 7–11 人日。 |
| Arc3D 比 AWT 强大吗？ | **看维度**。矢量绘制、GPU 合成、图集管理、SDF 强得多；但**字形栅格化不比 AWT 强**——Arc3D 的 JDK 后端就是 AWT（`Typeface_JDK` 包 `java.awt.Font`，`ScalerContext_JDK` 包 Java2D 的 FreeType scaler）。它不是 compat 的合适后端。 |
| 最终形态 | `engine = vanilla \| awt \| cosmic \| compat`；compat 是独立选项，内部只有 `rasterBackend` 一个子选项；Arc3D 继续服务 UIE/矢量 UI，不进入 compat 热路径。 |

---

## 1. 命名现状：`sfr` 到底出现在哪

### 1.1 配置与归一化

- 引擎 getter：`NFR:core/config/NeofontrenderConfig.java:284-298`
  ```java
  public static boolean useSfrEngine()  { return enabled() && "sfr".equals(renderingEngine()); }
  public static boolean useAwtEngine()  { return enabled() && ("sfr".equals(...) || "awt".equals(...)); }
  public static boolean useCosmicEngine(){ return enabled() && "cosmic".equals(...); }
  public static boolean useVanillaEngine(){ return !enabled() || "vanilla".equals(...); }
  ```
- 归一化：`NeofontrenderConfig.java:2126-2150`，`smr` / `sfr` / `awt` 都归一成 **`"sfr"`**（所以用户在配置里写 `awt`，保存后也会变回 `sfr`）。
- 注释：`rendering.engine` 目前写的是 `vanilla, sfr, or cosmic`（`:1505`）。

### 1.2 用户界面 / 诊断

| 位置 | 现状 |
| --- | --- |
| `NFR:client/gui/component/business/NfrSettingsControls.java:140` | 下拉列表写死 `["sfr", "cosmic", "vanilla"]` |
| 同文件 `:318-331` | `sfr` 显示名取 `neofontrender.gui.engine.sfr`；`awt` 被归一成 `sfr` |
| `src/main/resources/assets/neofontrender/lang/en_us.lang`、`zh_cn.lang` | `neofontrender.gui.engine.sfr=SFR` |
| `NFR:mixin/MixinGuiOverlayDebug.java:42-49` | F3 引擎名 `"sfr"`，并据此打印 SFR atlas 统计 |
| `NFR:client/NeofontrenderCommand.java:91,111,203` | `/neofontrender info` 的引擎名与分支 |
| `NFR:client/gui/views/NfrEmojiTestView.java:108` | 显示 `"SFR"` |

### 1.3 内部符号（不建议动）

| 符号 | 说明 |
| --- | --- |
| `NFR:core/font/awt/` 包 | 已经叫 `awt`，与 `sfr` 无关 |
| `MixinFontRenderer.sfr$*` 方法前缀、`SFR_WRAP_DEPTH` | Mixin 内部名，改名只增加 refmap/审查噪音，没有用户价值 |
| `FontManager.isSfrActive()` | 内部/半公开方法；可加 `isAwtActive()` 并弃用旧名 |
| `NeofontrenderCommand` 里的 `"sfr"` 字符串 | 用户可见面的输出，应改成 `awt` |

### 1.4 公开 API（要兼容，不能硬改）

```java
// NFR:api/RenderingEngine.java:6-29
public enum RenderingEngine {
    SFR("sfr"),
    COSMIC("cosmic"),
    VANILLA("vanilla");
    ...
    static RenderingEngine fromConfig(String value) {
        if ("sfr".equals(normalized) || "awt".equals(normalized)) return SFR;
        ...
    }
}
```

`RenderingEngine.SFR` 是**公开枚举常量**。直接改名会让依赖 NFR 的 addon 编译失败；正确做法是加 `AWT("awt")`，把 `SFR` 标 `@Deprecated` 并让它也映射到 `awt`，`fromConfig("sfr"/"smr"/"awt")` 返回 `AWT`。这样：

- 旧源码 `RenderingEngine.SFR` 仍能编译（只是 deprecated）；
- 新代码用 `AWT`；
- 配置里写 `sfr` 仍能进入 AWT 路径；
- 保存时写规范值 `awt`。

---

## 2. `sfr` → `awt` 迁移方案

### 2.1 规范值与别名

| 旧值 | 新规范值 | 处理 |
| --- | --- | --- |
| `sfr` | `awt` | 接受，归一化为 `awt`，保存时写 `awt` |
| `smr` | `awt` | 同上（历史别名） |
| `awt` | `awt` | 规范值 |
| `cosmic` / `cosmic_text` | `cosmic` | 不变 |
| `vanilla` / `off` / `original` / `default` / `minecraft` | `vanilla` | 不变 |
| `compat` / `compatibility` / `classic` | `compat` | 新增 |

### 2.2 改动清单

| 文件 | 改动 | 风险 |
| --- | --- | --- |
| `NeofontrenderConfig.java` | `useSfrEngine()` 改为 `useAwtEngine()` 的弃用别名；`normalizeRenderingEngine` 返回 `"awt"`；注释更新 | 低 |
| `RenderingEngine.java` | 新增 `AWT("awt")`；`SFR` 标 `@Deprecated`；`fromConfig` 返回 `AWT` | 低（源码兼容） |
| `NfrSettingsControls.java` | 列表改 `["awt", "cosmic", "vanilla"]`；`engineName` 处理 `awt`；`normalizeEngine` 把 `sfr` 映射到 `awt` | 低 |
| `en_us.lang` / `zh_cn.lang` | 新增 `neofontrender.gui.engine.awt=AWT (Java2D)` / `AWT (Java2D)`；旧 `gui.engine.sfr` 保留一版做回退 | 低 |
| `MixinGuiOverlayDebug.java` | 引擎名 `awt`；SFR 统计行改称 AWT | 低 |
| `NeofontrenderCommand.java` | `"sfr"` → `"awt"`；分支名同步 | 低 |
| `NfrEmojiTestView.java` | `"SFR"` → `"AWT"` | 低 |
| `FontManager.isSfrActive()` | 新增 `isAwtActive()`，旧方法 `@Deprecated` 转发 | 低 |
| README / docs / CHANGELOG | 「SFR/AWT」统一为「AWT（Java2D）」；CHANGELOG 记迁移说明 | 低 |
| `MixinFontRenderer.sfr$*` | **不动**（内部符号） | 无 |

### 2.3 迁移行为

- 读配置时：`engine = "sfr"` → 归一化 `awt`；内存里 `renderingEngine()` 返回 `awt`。
- 保存配置时：写 `engine = "awt"`（一次性迁移，不回写旧值）。
- 第三方 addon：
  - 调 `NeoFontRenderApi.updateFont().engine(RenderingEngine.SFR)` 仍工作（deprecated）；
  - 读 `getFontState().engine()` 现在可能拿到 `AWT`，如果 addon 用 `== SFR` 比较会失效——这是唯一需要写进 CHANGELOG 的破坏点。缓解：`AWT` 与 `SFR` 都映射到同一路径，并在 `AWT` 的 Javadoc 里说明；如果希望更保守，可让 `fromConfig` 在旧配置下仍返回 `SFR`，只在 UI/默认值用 `AWT`，但这样"规范值"又不统一。建议按「返回 AWT + CHANGELOG」处理。

### 2.4 工作量

- 0.5–1 人日；无渲染逻辑改动，纯命名/迁移/文档。
- 验收：旧配置 `engine="sfr"` 启动后 F3 显示 `awt`；`/neofontrender info` 显示 `awt`；`RenderingEngine.SFR` 仍可编译运行；保存后配置文件写 `awt`。

---

## 3. compat 的两种形态

### 3.1 方案 A：两个 engine id

```
engine = "compat_awt" | "compat_cosmic"
```

- 需要两套 `useXxxEngine()`、两套 `FontManager` 分支、两个 `RenderingEngine` 枚举值、两套 F3/命令/设置文案、两套缓存键前缀。
- 但两者 99% 的逻辑（布局归原版、宽度表、页索引、L1/L2/L3、覆盖/回退、检测）完全一样，只有「256 个格子怎么栅格化」不同。
- 结果：代码重复、配置膨胀、以后加第三种栅格器（比如 FreeType 直连）还要再加一个 id。

### 3.2 方案 B：一个 engine + 一个 enum（推荐）

```toml
[rendering]
engine = "compat"

[compat]
rasterBackend = "awt"    # awt | cosmic（实验）
```

- `engine` 表达「谁拥有布局」：`vanilla` / `awt` / `cosmic` / `compat`。
- `rasterBackend` 表达「谁把码点画成位图」：`awt` / `cosmic`。
- 布局、度量公式、页布局、缓存键结构完全共享；缓存键里加 `rasterBackend` 即可隔离两套位图。
- UI 可以显示五个条目，但映射到两个配置键：

| 下拉显示 | engine | rasterBackend |
| --- | --- | --- |
| Vanilla | `vanilla` | — |
| AWT (Java2D) | `awt` | — |
| Cosmic Text | `cosmic` | — |
| Compat (AWT) | `compat` | `awt` |
| Compat (Cosmic, 实验) | `compat` | `cosmic` |

- 优点：新增栅格器只需加一个 enum + 一个实现类；F3/命令/文档只需描述「engine + raster」；缓存、检测、回退逻辑只写一遍。
- 缺点：设置界面需要把「engine 下拉」和「compat raster 下拉」做联动（选 compat 时才显示后者），实现成本很低。

### 3.3 结论

**`compat` 作为引擎下拉里的独立选项**（不是藏在 awt/cosmic 下的复选框，也不是 `compat_awt` / `compat_cosmic` 两个 engine id）：

- 下拉里它是第五个条目「Compat」；
- 选中后出现一个子下拉「字形栅格器：AWT / Cosmic（实验）」；
- 底层只有 `engine=compat` + `compat.rasterBackend` 两个键。

这样既满足「单独加一个 compat 选择框」，又不会把「谁拥有布局」和「谁栅格化字形」混成两个引擎。

---

## 4. compat-cosmic 可行性

### 4.1 当前 Cosmic JNI 的能力边界

`NFR:core/font/cosmic/CosmicNative.java:3-4` 的注释写得很清楚：

> JNI surface kept deliberately coarse-grained: one call shapes/rasterizes one complete run.

对外方法（`:22-64`）只有：

```
measure / render / measureSized / renderSized
renderOutlineSdfSized / renderMsdfSized
clusterRangesSized / monospaceSplitPointsSized / monospaceProfileFlagsSized
createEngine / destroyEngine / primaryFamily / resolvedFace / resolutionWarnings
```

**没有**：

- 单字形 `glyphMetrics(codepoint)`：advance、left/top bearing、ascent/descent；
- 单字形 `renderGlyph(codepoint)`：A8 位图 + bbox；
- 逐码点的 resolved face（fallback 结果）；
- 批量字形栅格（避免 256 次 JNI 往返）。

`resolvedFace(engine, styleFlags)` 只按 style 返回一个面，不告诉你「U+4E00 实际用了哪个 fallback 面」。

### 4.2 如果不动 native，能不能硬做？

可以做一个**脆弱原型**：

1. 对每个码点 `c`，调 `renderSized(engine, String.valueOf(c), 0, fontSize, rasterScale)` 得到一张单字位图；
2. 用 `measureSized(engine, String.valueOf(c), 0, fontSize)` 得到 advance；
3. 扫描位图 alpha 求 bbox，裁出 cell；
4. 基线用 cosmic 返回的位图高度/经验值对齐。

问题：

- **基线不可知**：`renderSized` 返回的是「整段 run 的位图」，没有 baseline/ascent 元数据；只能按像素 bbox 猜，遇到不同 fallback 面（CJK、emoji、组合记号）会漂移。
- **fallback 面不可知**：cosmic 内部按字体链选面；Java 侧拿不到「这个码点用了哪个面」，因此度量和位图可能来自不同面（如果你同时用 AWT 量 advance），出现「宽度和字形对不上」。
- **JNI 往返 ×256/页**：每页 256 次 `renderSized` + 256 次 `measureSized`，比 Java2D 一次 `Graphics2D` 画 256 个字形慢，且每次都要过 shaping 管线。
- **子像素定位/ hinting 差异**：cosmic 的位图是按 run 布局的，单字 run 的对齐点和 AWT 的 cell 对齐不一定一致，需要额外校准。
- **不是「无 native 也能跑」**：compat 的一个卖点是 Cosmos 加载失败时仍可用；compat-cosmic 必须依赖 native，失败要自动回退 AWT。

结论：硬做能出图，但会引入一堆「看起来能用、边缘字符漂移」的问题，不适合作为正式后端。

### 4.3 正确的做法：扩 native ABI

需要的 native 接口（ABI 15 → 16，完整格式见 [Cosmic ABI 16 设计](cosmic-abi-16-glyph-api.md)）：

```rust
// 版本探测
#[no_mangle]
pub extern "system" fn Java_..._glyphAbiVersion(_env: JNIEnv, _class: JClass) -> jint; // 16

// 逐码点 advance（批量，不栅格化）
#[no_mangle]
pub extern "system" fn Java_..._glyphAdvances(
    env: JNIEnv, _class: JClass, engine: jlong,
    codepoints: jintArray, style_flags: jint, font_size: jfloat
) -> jfloatArray;  // 每个码点一个 float：>=0 advance，<0 无字形

// 一页 256 个码点的位图（批量，一次 JNI）
#[no_mangle]
pub extern "system" fn Java_..._renderGlyphPage(
    env: JNIEnv, _class: JClass, engine: jlong,
    codepoints: jintArray, style_flags: jint,
    font_size: jfloat, raster_scale: jfloat
) -> jbyteArray;   // NFGP：header + face 表 + glyph 记录 + A8 像素
```

实现要点：

- 两者都走「单字符 shaping → `PhysicalGlyph` → `SwashCache`」，复用 cosmic 自己的 fallback/面解析；
- `advance` 用 `run.line_w / rasterScale` 还原成逻辑 GUI 宽度；位图用 `placement.left/top` 作为 bearing；
- face 的 ascent/descent 从 `Font::as_swash().metrics()` 取，用于统一基线；
- 保证度量与位图来自同一个 `PhysicalGlyph.cache_key`；
- ABI 版本号、空字形（notdef）语义、错误返回（`null` → Java 回退 AWT）；
- 与现有 `createEngine` 的字体链/样式覆盖保持一致（compat 固定 plain 样式）。

### 4.4 收益评估

| 维度 | compat-awt | compat-cosmic |
| --- | --- | --- |
| 字形质量 | Java2D FreeType，灰度 AA，fractional metrics 可调 | swash，灰度 AA，子像素定位选项更多 |
| 小字号（8.5px） | 成熟、可预期 | 差异不大，可能因 hinting 不同而略锐/略糊 |
| 复杂 fallback | NFR 自己的字体链 + AWT `canDisplay` | cosmic 内部 fallback，更接近 Cosmic 引擎 |
| 性能（页生成） | 一次 Graphics2D 画 256 字 | 需批量 JNI，原型慢；优化后才能接近 |
| 依赖 | 纯 Java | native（ABI 16+），加载失败需回退 |
| 缓存 | 页 PNG，跨平台可复用 | 需要把 rasterBackend 加进指纹，跨平台位图可能不同 |
| 维护成本 | 低 | 高（Rust + JNI + ABI + 平台） |

**收益主要是「fallback 行为与 Cosmic 引擎一致」和「少一套字体解析」；对 8.5px 的原版网格文本，画质提升并不明显。** 成本却包括 native 开发、ABI 维护、失败回退、缓存分裂。

### 4.5 建议（ABI 16 已确认）

既然允许改 Cosmic ABI，建议按下面的顺序做，而不是「先做两个后端再补 ABI」：

1. **先落 compat 骨架 + AWT 栅格器**（P0/P1）：`CompatGlyphRasterizer` 接口、页/度量/缓存、`engine=compat` 与设置项。此时 `rasterBackend` 只有 `awt`，但 seam 已经就位。
2. **再做 ABI 16**：`glyphAbiVersion` + `glyphAdvances` + `renderGlyphPage`（详见 [Cosmic ABI 16 设计](cosmic-abi-16-glyph-api.md)）。ABI 15 的旧方法完全不动。
3. **最后接 `CosmicGlyphRasterizer`**：实现 `CompatGlyphRasterizer`，默认实验、失败自动回退 AWT，F3 明确显示 `compat/cosmic` 或 `compat/awt-fallback`。
4. 不要为了「两个后端」而复制一套 compat 引擎；栅格器是可替换件，不是新引擎。

---

## 5. Arc3D 评估：它比 AWT 强大吗？

### 5.1 Arc3D 在本项目里是什么

- 依赖：`dev.icyllis:arc3d-core:2026.2.0`，`api` + `contain`（`ARC3D-DEP:17-21`），随主 mod 分发，包名保持 `icyllis.arc3d.*`。
- 许可：LGPL-3.0（`NOTICE-Arc3D.md:3-10`，`LICENSE-Arc3D.txt`）。主 mod 目前只在 `Arc3DApi` 和 Cosmic 缓存 Overlay 里用了少量 API，UIE 大量使用；把 Arc3D 放进 compat 热路径会加深 LGPL 耦合。
- 能力：GPU 2D/3D 图形库——`Canvas` / `Paint` / `Path` / `Image` / `Shader` / `BlendMode`，以及 GPU 图集（`DrawAtlas`、`GlyphAtlasManager`）、`TextBlob`/`GlyphRun`、SDF 生成（`AnalyticSDFGenerator`）。

### 5.2 关键事实：Arc3D 的字形栅格化就是 AWT

- `A3D:sketch/.../j2d/Typeface_JDK.java:30-46`：
  > `Wraps a JDK Font2D.`，内部持有 `java.awt.Font`。
- `A3D:sketch/.../j2d/ScalerContext_JDK.java:40-43`：
  > `Wraps Java2D's freetype scaler.`，用 `java.awt.font.FontRenderContext` + `GlyphVector`（`:69-80`），甚至用 `BufferedImage` 取 mask。
- `A3D:sketch/.../Glyph.java:124-128`：`kMaxAtlasDimension = 256`、`kMaxTextSizeForMask = 162`；更大的字走路径（`Font.java:194-205`，`kCanonicalTextSizeForPaths = 64`）。
- `A3D:granite/.../GlyphAtlasManager.java:35-44`：GPU 图集最大 4096×4096，用 `DrawAtlas` 的 plot 分配。
- `A3D:sketch/.../TextBlob.java:51,89,144`：`TextBlob` 只接收**已经定位好的 glyph id + positions**；`Canvas.drawTextBlob`（`Canvas.java:1565`）只负责画。
- Arc3D 的 `sketch` 包里**没有** `measureText` / 文本布局 / shaping；`AnalyticSDFGenerator` 接收的是 `java.awt.Shape`（`AnalyticSDFGenerator.java:695-708`）。

一句话：**Arc3D 在 JDK 平台上的「字形来源」就是 AWT，它强的是「拿到字形之后怎么画/怎么放图集」，不是「怎么从 TTF 得到字形」。**

### 5.3 与 AWT 的能力对比

| 维度 | AWT 直接用 | Arc3D | 谁更强 |
| --- | --- | --- | --- |
| TTF/OTF 解析、`GlyphVector`、度量 | 原生支持 | 通过 `Typeface_JDK`/`ScalerContext_JDK` 转调 AWT | 平手（Arc3D 没有自己的字体解析） |
| 灰度/抗锯齿 | FreeType via JDK | 同上，另有 mask format/子像素选项 | 平手（选项略多） |
| 大字号字形 | `GlyphVector.getOutline()` | 路径渲染 + 规范尺寸 64 | Arc3D（矢量路径） |
| SDF | 无 | `AnalyticSDFGenerator`（输入 AWT `Shape`） | Arc3D |
| GPU 图集/批次 | 需自己写 | `DrawAtlas` 4096²、plot 分配、evict/purge | Arc3D |
| 矢量图形/渐变/混合/Shader | Java2D CPU | GPU Canvas/Paint/Path/Shader | Arc3D |
| 文本布局/shaping/测量 | 逐字 `GlyphVector`，无 shaping | **无**（要外部 shaper） | AWT（勉强）/Cosmic（真正） |
| 与 MC 1.12.2 固定管线共存 | 输出 CPU 位图，随便上传 | 自己的 `Engine`/`RecordingContext`/GL 状态 | AWT |
| 页级磁盘缓存 | 可自建（PNG/bin） | 无（图集只在 GPU） | AWT/自建 |
| 依赖/许可 | JDK | LGPL-3.0，已随主 mod 分发 | AWT 更轻 |

### 5.4 为什么 Arc3D 不适合 compat

1. **兼容模式的底线是「原版固定管线 + 当前 GL 颜色 + 立即模式/Tessellator」**。Arc3D 有自己的 `Engine`/`RecordingContext`/GL 纹理与 shader 状态；把它插进 `FontRenderer.renderDefaultChar` 里，等于在 vanilla 的 GL 状态机里再开一套管线，和 compat 的目标直接冲突。
2. **compat 需要「逐码点可缓存的位图 + 原版宽度」**。Arc3D 的图集是 GPU-only、最大 4096×4096，没有「一页一文件、跨启动复用」的概念；要接就得自己再做一层 CPU 页缓存，等于绕过 Arc3D 的图集，只剩它的栅格器——而栅格器又是 AWT。
3. **Arc3D 的强项正是 compat 明确不做的东西**：矢量、渐变、混合、SDF、GPU 批次。用不上。
4. **质量没有增量**：既然 JDK 后端的栅格化就是 AWT，换 Arc3D 不会让 8.5px 的字更清楚；只会在「大字号路径/SDF」上有区别，而那不是 compat 的场景。
5. **依赖与许可**：主 mod 虽已 contain Arc3D，但 compat 的设计目标之一是「无 native、无额外 GPU 管线也能工作」；把 Arc3D 变成必需件会削弱这个卖点。

### 5.5 Arc3D 什么时候值得用

- **UIE / 矢量 UI**：HUD、tooltip、圆角、阴影、渐变、自定义控件——Arc3D 的主场。
- **Cosmic / SFR 的 GPU 图集或 SDF 实验**：如果未来要在高级渲染器里做共享图集、SDF、GPU 批次，Arc3D 的 `DrawAtlas`/`AnalyticSDFGenerator` 值得评估。
- **不适合**：compat 的字形供给、原版 `FontRenderer` 的逐字绘制。

---

## 6. 推荐的最终形态

### 6.1 引擎与配置

```toml
[rendering]
engine = "awt"        # vanilla | awt | cosmic | compat

[compat]
rasterBackend = "awt" # awt | cosmic（实验）
```

### 6.2 设置界面

- **引擎下拉（4 项）**：`Vanilla` / `AWT (Java2D)` / `Cosmic Text` / `Compat`。
- **选中 `Compat` 后**，下方出现子下拉：`字形栅格器` = `AWT (Java2D)` / `Cosmic（实验）`；其余引擎隐藏该子下拉。
- 选 `Compat` 时把 modern-only 选项置灰（SDF、advancedStringMode、modern shadow、async、monospace cache、CJK 换行等）。
- F3/命令显示 `engine=compat raster=awt|cosmic`，回退时显示 `raster=awt-fallback`。

### 6.3 公开 API

```java
public enum RenderingEngine {
    AWT("awt"),
    COSMIC("cosmic"),
    VANILLA("vanilla"),
    COMPAT("compat"),
    @Deprecated SFR("awt");   // 仅源码兼容
}
```

- `fromConfig("sfr"/"smr"/"awt")` → `AWT`；
- `fromConfig("compat")` → `COMPAT`；
- `compat.rasterBackend` 不进 API 枚举（它是 compat 的内部选项），需要时通过 `NeoFontRenderApi.getFontState()` 暴露只读值。

### 6.4 迁移对照

| 旧配置 | 新配置 |
| --- | --- |
| `engine = "sfr"` | `engine = "awt"`（自动归一化） |
| `engine = "awt"` | `engine = "awt"` |
| `engine = "smr"` | `engine = "awt"` |
| `engine = "vanilla"` | 不变 |
| `engine = "cosmic"` | 不变 |
| `RenderingEngine.SFR` | `RenderingEngine.AWT`（旧常量 deprecated） |
| — | `engine = "compat"` + `compat.rasterBackend` |

### 6.5 不建议做的事

- 不做 `compat_awt` / `compat_cosmic` 两个 engine id；
- 不把 Arc3D 接进 compat 的绘制或栅格化热路径；
- 不重命名 `core/font/awt` 包、`sfr$` mixin 前缀（内部符号，收益为零）；
- 不让 `compat-cosmic` 阻塞 `compat-awt`：先交付 AWT 路径，再按 ABI 16 设计接 Cosmic。

---

## 7. 工作量与风险

| 项 | 内容 | 预估 | 风险 |
| --- | --- | --- | --- |
| `sfr` → `awt` 命名迁移 | 配置归一化、UI、i18n、F3/命令、API 弃用别名、文档 | 0.5–1 d | 低；唯一破坏点是 addon 用 `== RenderingEngine.SFR` 比较 |
| compat 单引擎 + `rasterBackend` seam | 枚举、配置键、GUI 联动、缓存键 | 0.5 d | 低 |
| `compat-cosmic` native 扩展 | ABI 16、`glyphAdvances` + `renderGlyphPage`、Java 适配、回退 | 7–11 d | 中；见 [ABI 16 设计](cosmic-abi-16-glyph-api.md) |
| Arc3D 接入 compat | 不推荐；若做需处理 GL 上下文/状态、图集、页缓存、许可 | 3–4 周 | 高；与兼容目标冲突 |

---

## 8. 一句话总结

- **`sfr` 改名 `awt` 值得做**：用户可见面统一、保留旧别名、内部符号不动。
- **compat 是独立引擎条目**：引擎下拉 4 项，选中 Compat 后再选字形栅格器（AWT/Cosmic）；不做两个 engine id。
- **compat-cosmic 已确认要做**：ABI 16 增量新增 `glyphAdvances` + `renderGlyphPage`，复用 cosmic 的单字符 shaping/fallback；先 AWT 骨架，再 ABI，再接 Cosmic。
- **Arc3D 不是「更强的 AWT」**：它的 JDK 字形栅格化就是 AWT，强的是 GPU 图集/矢量/SDF；这些对 compat 要么无关，要么与「原版固定管线」冲突。Arc3D 继续服务 UIE 和未来的高级渲染器实验。
