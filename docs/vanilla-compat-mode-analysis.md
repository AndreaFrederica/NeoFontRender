# NFR 原版兼容模式（SmoothFont 式「只提供字符集」）分析与设计报告

> 状态：分析 / 设计稿，未改动任何代码
>
> 对象：Neo Font Render（MC 1.12.2 / Cleanroom）主 mod
>
> 参照：SmoothFont 2.1.4 反编译源码（`smoothfont_src/bre/smoothfont/`）+ 本地反编译原版 `FontRenderer`
>
> 引用前缀约定（下文只写短名）：
>
> - `NFR:` = `src/main/java/neofontrender/`
> - `SF:` = `smoothfont_src/bre/smoothfont/`
> - `VANILLA:` = `.venv-img/vanilla-src/FontRenderer.java`（本仓库内的 Cleanroom 补丁版反编译参考）

---

## 0. 结论摘要

**可行，且与 NFR 现有架构冲突很小。** 建议实现为第四个渲染引擎 `rendering.engine = "compat"`，其语义是：

> NFR 不再是「文本渲染器」，而退化成一个**字符集 / 字形供给器**：只决定「某个码点有没有字形、字形长什么样、前进宽度是多少」，把字符串遍历、`§` 格式码、换行、测量、粗体、斜体、阴影、下划线/删除线、`§k` 随机化**全部留给原版 `FontRenderer`**。

这条路线与 SmoothFont 的机制同构，但可以做得更好：SmoothFont 在启用 OS 字体并换字体时**一次性栅格化 257 页（约 6.6 万字形）**、无磁盘缓存、内存无淘汰；NFR 可以做到**按页懒生成 + 三层缓存 + 有界内存**。

| 决策项 | 结论 |
| --- | --- |
| 引擎形态 | 新增 `compat` 引擎（不是复用 `vanilla`，也不是给 `sfr` 加开关） |
| 核心 hook | 只拦`renderDefaultChar` / `renderUnicodeChar` 两个叶子方法；`getCharWidth` 只做「按需补表」不 cancel |
| 度量来源 | 复用 NFR 的 AWT 字体链，但按**原版公式**量化成 `charWidth[256]` / `glyphWidth[65536]` |
| 覆盖策略 | 只覆盖 NFR 字体链能显示的码点；未覆盖字符继续走原版位图字形 |
| 现代特性 | 全部关闭：shaping/连字/字距/BiDi/emoji ZWJ/SDF/现代阴影/内联/结构化/异步 |
| 缓存 | L1 页位图（灰度+可选 gzip，LRU 按字节） → L2 GPU 页纹理（LRU） → L3 磁盘页缓存（指纹目录 + 容量上限 + GC）+ 度量表 |
| 首启成本 | 0 页；首屏出现 Basic Latin 时才栅格化 1 页 |
| 预估工作量 | 新增约 1.6–1.9k 行、改动约 350–450 行；单人 **10–14 人日**（P0 可玩版 3–4 天） |
| 最大风险 | 第三方 `FontRenderer` 子类整体重写 `renderDefaultChar` / `renderUnicodeChar`（Tinkers、IndustrialWires 等）会绕过叶子 hook；必须做替换检测 + 逐实例退让 |
| 与 SmoothFont 的关系 | 只做**行为参照**；不复制其反编译代码（遵守 `PLAN.md` 的 clean-room 原则），实现依据原版 `FontRenderer` 语义 |

---

## 1. 需求还原

用户的原话是「原版兼容模式，只提供字符集，不做复杂的现代特性，支持缓存机制」。这句需求可以拆成四条硬约束：

1. **语义兼容优先于观感**：文本的排版、测量、格式码状态机必须还是原版那一套。mod 用 `fontRenderer.getStringWidth()` 量出来的数、`trimStringToWidth()` 截出来的边界、`drawString()` 返回的 X，都应与原版算法一致。
2. **只提供字符集**：NFR 负责「码点 → 字形位图 + 前进宽度」；不负责布局，也不引入原版没有的概念（inline 对象、结构化 span、hex 渐变、动画标签）。
3. **不做现代特性**：明确排除 shaping、连字、kerning、BiDi、emoji ZWJ、彩色 emoji、SDF/MSDF、模糊阴影、异步渲染、CJK 重排等。
4. **缓存机制**：字形/页的生成结果要能被复用，既包括运行期内存缓存，也包括跨启动的磁盘缓存；且必须有上限和失效策略。

需要区分三个容易混淆的既有概念：

| 概念 | 含义 | 与本需求的关系 |
| --- | --- | --- |
| `rendering.engine = "vanilla"` | 完全不用 NFR，原版位图字体 | 不是本需求：它不提供任何自定义字符集 |
| 现有 `vanilla_compatibility` 路由 | 结构化文本里「仍需用 FontRenderer 画」的适配器 | 不是本需求：它仍会解析结构化语法、仍接管 `drawString` |
| 本报告的 `compat` 引擎 | 用 NFR 的 TTF 字符集，但布局/绘制语义 100% 原版 | 本需求 |

---

## 2. SmoothFont 2.1.4 机制解剖（参照实现）

SmoothFont 是纯 LaunchWrapper ASM 实现（无 Mixin），但它的**分层思想**正是本需求要复刻的：布局归原版，字形归自己。

### 2.1 挂载方式

- `SF:asm/CorePlugin.java:24-30` 注册 `Transformer`；`SF:asm/Transformer.java:70-96` 的白名单只有 5 个类：`FontRenderer`、`ScaledResolution`、`TextureManager`、`GuiIngameForge`、`GlStateManager`。
- 它在 `FontRenderer` 类里**新增一个实例字段** `public FontRendererHook fontRendererHook`（`SF:asm/CustomAdapter.java:890`），并在构造器 `super()` 之后 `new FontRendererHook(this)`（`CustomAdapter.java:760-788`）。因为所有子类构造器都会调 `super()`，所以每个 `new FontRenderer(...)`（含 mod 子类）自动获得 hook；hook 再注册进弱引用列表 `FontRendererHookList`（`SF:FontRendererHook.java:125`、`FontRendererHookList.java:44-47`）。
- 主要改写点（`CustomAdapter.java:573-788`）：

| vanilla 方法 | SmoothFont 的处理 |
| --- | --- |
| `renderChar(char,boolean)` | 只做空格/NBSP 短路（`SF:FontRendererHook.java:246-252`），其余继续 vanilla 分派 |
| `renderDefaultChar(int,boolean)` | **整段替换**为 `renderDefaultCharHook`（`FontRendererHook.java:261-329`） |
| `renderUnicodeChar(char,boolean)` | **整段替换**为 `renderUnicodeCharHook`（`FontRendererHook.java:331-410`） |
| `readFontTexture()` / `readGlyphSizes()` | 出口回填 `charWidth[]` / `glyphWidth[]`（`:617-715`） |
| `getStringWidth` / `getCharWidth` / `trimStringToWidth` / `sizeStringToWidth` | 入口替换为 float 版本（`:844-992`） |
| `renderStringAtPos` | 只做 enter/exit 状态建立与拆除（`:501-594`），**布局循环仍是原版** |
| `drawString` / `renderString` / `renderStringAligned` / `doDraw` | 外层包裹（`:467-499`、`:788-842`、`:1000-1036`） |

关键点：**SmoothFont 没有自己的布局循环**。逐字符遍历、`§` 颜色/样式解析、粗体二次绘制、下划线/删除线、`§k` 随机选字，全部还是原版 `renderStringAtPos` 的代码；SmoothFont 只替换了「画一个字」这个叶子动作，并通过回填宽度数组让原版测量代码读到它的度量。

### 2.2 页图集与度量

- **257 页**：`MAX_PAGES = 257`、`DEFAULT_FONT = 256`（`SF:FontTextureManager.java:46-47`），`glyphImageCache = new GlyphImage[257]`（`FontRasterizer.java:50`）。页 0–255 是 Unicode 的 `page = ch / 256`，页 256 是按原版 `ascii.png` 布局排列的 ASCII 页。
- **16×16 网格**：每页 256 格；`cell = chImageBoxSize`，`pitch = cell + 2 * border`，页边长 `(cell + 2*border) * 16`（`SF:GlyphImage.java:184-198`，`FontTexture.java:187-217`）。`border` 至少 2 px，作用是在双线性采样时提供 gutter，防邻格渗色。
- **分辨率**：`fontRes` 为每 em 像素数，可选 8/10/12/16/24/32/48/64，默认 16（`SF:FontUtils.java:123-151`，`CommonConfig.java:282`）。GUI 单位换算：**每 em = 8 GUI px**，即 `width_gui = advance_px * 8 / fontRes`（`GlyphImage.java:318-321`）。
- **多套宽度并存**：
  - `charWidthFloat[256]`：ASCII 页高精度（float，GUI 单位）；
  - `charWidthInt[256]`：`round-half-up`；
  - `glyphWidthFloat8[65536]`：Unicode 高精度；
  - `glyphWidthByte[65536]`：把宽度量化进原版 `glyphWidth` 字节，高 4 位是左列、低 4 位是右列（`GlyphImage.java:324-334`）。

  运行期用哪套由 `precisionMode` 决定：0 = 高精度 float，1 = normal（银行家舍入），2 = 原版整型语义（`SF:FontRendererHook.java:744-786`）。这是 SmoothFont 与原版宽度函数产生细微差异的根源。
- **基线**：页级 `baseline` 取该页所有字形 bbox 的最大 ascent，再对齐到原版 7 GUI px 基线（`GlyphImage.java:161-168`、`FontRasterizer.java:428-436`）；渲染时 `posY += baselineGap + sizeAdjPosY`（`FontRendererHook.java:301-307`）。

### 2.3 绘制

- **立即模式，无 batching**：每字形一次 `glBegin(GL_TRIANGLE_STRIP)` + 4 顶点 + `glEnd`（`SF:FontRendererHook.java:441-465`），不使用 Tessellator/VBO。这一点很重要：原版字体绘制本身就是立即模式（`VANILLA:231-240`），在别人的 Tessellator batch 中间调用 `FontRenderer` 是合法场景，若换成 Tessellator 会破坏调用方的 buffer。
- **UV 与 gutter**：`texX = (ch%16)*boxSize + border + leftPx`，`texY = ((ch&0xFF)/16)*boxSize + border`，四边形四边再各外扩 1 texel（`FontRendererHook.java:412-454`）。
- **斜体**：顶点 x 按 `±1` 错位（上边 `+it`、下边 `-it`，`it = italic ? 1 : 0`，`:421, :457-463`）。
- **粗体**：由原版 `renderStringAtPos` 自己画两遍（`VANILLA:459-479`）；SmoothFont 只在 `roundedFontScale >= 3` 时额外画一遍 `x - 0.25` 的副本（`FontRendererHook.java:429-434`）。
- **阴影**：仍由原版 `drawString` 两趟 `renderString` 完成；hook 只加 `shadowAdjustVal = (shadowLength - 5) / 10`（`FontUtils.java:474-476`），默认 0。
- **下划线/删除线/`§k`**：完全交给原版（`VANILLA:485-522`，`doDraw`），SmoothFont 不参与。
- **shader**：GLSL 110 固定管线内建变量 + `colorBias` uniform（`SF:FontShader.java:77-80, 198-254`），用于亮度/alpha 补偿；这是 SmoothFont 的「现代特性」之一，本需求不需要。

### 2.4 纹理与缓存

- `FontTextureManager` 维护**私有** `Map<ResourceLocation, ITextureObject>`（`SF:FontTextureManager.java:44`），**不注册进原版 TextureManager**；`bindTexture()` 自己懒加载并 `glBindTexture`（`:57-68`）。
- 页图 `GlyphImage` 在内存里；`saveMemory = 1`（默认）时强制**灰度 + gzip**（`SF:FontRasterizer.java:101-109`），上传纹理时再解压（`GlyphImage.java:97-108`）；`GlyphImage[257]` **无淘汰**，只在换字体时整体清空（`FontRasterizer.java:160-166`）。
- **没有磁盘字形缓存**（全代码仅配置/字体文件/调试 dump 落盘）。
- 首次成本：启用 OS 字体时（`runMode == 0 && useOSFont`），`createFontCacheAll()` 一次性生成 257 页、约 65,792 个字形（`FontRasterizer.java:168-267`），默认走线程池（`GlobalConfig.multiThread = 2`）、带进度条、10 分钟超时（`:220-247`）。这也是 SmoothFont 启动慢、内存高的原因。

### 2.5 退化与禁用

SmoothFont 的工程价值有一半在「知道自己什么时候该退让」：

- `disableFeatures` 默认 true，`runMode == 0` 才启用（`FontRendererHook.java:77, :156-158`）；任何异常、方法被替换、GL 状态不可信都会 `disableFeatures(reason)` 并 `reloadResources()` 把宽度数组还原（`:1111-1116`）。
- `RenderCharReplacedChecker`：如果已经量到过非零宽度、却从未进入 `renderDefaultChar/renderUnicodeChar`，判定叶子方法被别的 mod 替换，直接禁用（`:507-510`、`RenderCharReplacedChecker.java:16-30`）。
- `unaffectedClasses` 黑名单（默认含 `malte0811.industrialWires...RawModelFontRenderer`）、Splash/SimpleModelFontRenderer 排除、`ascii_sga.png` 排除（`:138-162`）。
- 有 OptiFine 且没开 OS 字体时，宽度/裁剪类 hook 全部让位给 OptiFine（`:1197-1203`）。

### 2.6 可借鉴 / 不应照搬

| 维度 | 借鉴 | 不照搬 |
| --- | --- | --- |
| 分层 | 布局归原版、只换叶子绘制 | 每个 FontRenderer 塞一个超大 hook 对象 |
| 页图集 | 16×16、cell+gutter、页内码点连续 | 257 页全量 eager 生成 |
| 度量 | 回填原版数组，让原版测量代码原样运行 | 三套宽度 + precisionMode 的复杂补偿（先只做原版语义） |
| 绘制 | 立即模式、gutter、斜体 ±1、颜色走 GL 当前色 | 自研 shader / 亮度补偿 / 各向异性 / LOD bias |
| 缓存 | 灰度 + gzip、按页懒加载 | 无淘汰的 `GlyphImage[257]`、无磁盘缓存 |
| 退化 | 方法替换检测、黑名单、逐实例禁用 | 全局 disable 后需要手动 reload 的笨重流程 |

---

## 3. NFR 现状对照

### 3.1 引擎与选择

- 目前三个值：`vanilla` / `sfr`（AWT，内部也接受 `awt`）/ `cosmic`（默认）（`NFR:core/config/NeofontrenderConfig.java:284-298, 343-345, 1767, 1890`）。
- `FontManager.reloadSync()` 先判 `useVanillaEngine()` 直接关停（`NFR:core/font/FontManager.java:204-210`）；否则尝试 Cosmic，失败回退 AWT（`:212-244`）；AWT 由 `prepareAwtBackend()` 建 `FontSet + FontTexture`（`:267-333`）。
- 引擎字符串在设置界面写死为 `["sfr", "cosmic", "vanilla"]`（`NFR:client/gui/component/business/NfrSettingsControls.java:140`），归一化在 `:318-331`；配置归一化在 `NeofontrenderConfig.java:2126-2150`。

值得注意的是，现有 `sfr` 引擎已经做了「逐字符位图 + 每字形 LRU」，是三条路径里与 SmoothFont 最接近的；但它仍然接管 `renderStringAtPos` / `getStringWidth`，用后端度量替代原版算术，图集是 shelf 打包、没有页级磁盘缓存。compat 相对 `sfr` 的增量不是「再做一个 AWT 渲染器」，而是「把布局与格式码状态机全部还回原版，只保留字形供给」。

### 3.2 当前对 `FontRenderer` 的拦截面

`MixinFontRenderer` 是唯一直接 `@Mixin(FontRenderer.class)` 的类（`NFR:mixin/MixinFontRenderer.java:36-37`）。现有注入点：

| 方法 | 注入 | 作用 |
| --- | --- | --- |
| `drawString(String,float,float,int,boolean)` | HEAD，cancellable（`:72-98`） | route 命中则整串自己画 |
| `renderStringAtPos(String,boolean)` | HEAD，cancellable（`:101-118`） | **取消原版逐字符循环**，整段交给后端 |
| `getCharWidth(char)` | HEAD，cancellable（`:124-174`） | 返回后端度量 |
| `getStringWidth(String)` | HEAD，cancellable（`:176-184`） | 返回 route advance |
| `trimStringToWidth` / `sizeStringToWidth` | HEAD，cancellable（`:186-212`） | 用 route 边界替换 |
| `wrapFormattedStringToWidth` | HEAD，cancellable（`:214-225`） | hex/Tinkers 换行保色 |
| `drawSplitString` | HEAD，cancellable（`:227-241`） | CJK paragraph 重排 |
| `renderString` | HEAD（`:65-70`） | 只记录颜色，供统计 |

也就是说：NFR 现在**绕过了原版的整个逐字符循环**，`renderDefaultChar` / `renderUnicodeChar` / `readFontTexture` / `readGlyphSizes` 完全没有被碰过。这正是 compat 模式要反过来的地方。

### 3.3 可复用资产

| 资产 | 位置 | 复用方式 |
| --- | --- | --- |
| 字体加载 / 回退链（系统字体、本地 TTF、bundled、`MissingGlyphProvider`） | `FontManager.prepareAwtBackend`（`:267-333`）、`AwtTtfGlyphProvider.load` | 直接复用，compat 只取字体文件与 `Font` 对象 |
| AWT 光栅参数（抗锯齿模式、fractional metrics、baseline、oversample） | `AwtTtfGlyphProvider.java:99-180, 556-651`；`FontRenderTuning` | 复用同一套配置，保证与 `sfr` 引擎观感一致 |
| 字体度量 | `AwtTtfGlyphProvider.AwtGlyphInfo`（`:556-651`） | 取 `GlyphMetrics.advance` / `visualBounds`，再按原版公式量化 |
| 纹理页 | `FontTexture`（`:21-200`） | 不复用其 shelf packer；compat 需要「码点 → 固定格」的页索引 |
| 配置 / 迁移 / 热重载 / i18n | `NeofontrenderConfig`、`NfrSettingsControls` | 增加 engine 值与 `[compat]` 段 |
| 诊断 | `FontRenderDiagnostics`、F3 mixin、命令 | 增加 compat 行 |
| 页面生命周期 | `ClientTextureDisposal`、`FontManager` generation | 复用重载/关闭模式 |

### 3.4 现有缓存与缺口

按渲染路径统计（只列与 compat 相关的）：

| 缓存 | 位置 | 默认上限 | 对 compat 的意义 |
| --- | --- | --- | --- |
| `FontSet.glyphInfos` / `bakedGlyphs` | `NFR:core/font/awt/FontSet.java:59-70` | 4096 + 4096 条 | 逐字形 LRU，没有页概念，无法做页级磁盘缓存 |
| `FontTexture.pages` | `NFR:core/font/awt/FontTexture.java:23-29, 66-71` | **无页数上限** | shelf 打包，页大小 1024²，内容与码点无固定对应 |
| `AwtTtf.layoutCache` | `AwtTtfGlyphProvider.java:63-80` | 4096/provider | 整串布局缓存，compat 不需要 |
| Cosmic 文本/度量/字符/atlas/field | `CosmicTextRenderer.java:98-123`、`CosmicGlyphAtlas.java`、`CosmicFieldCache.java` | 2048 / 4096 / 16384 / 无 / 16MiB×2 | compat 不创建 Cosmic，直接规避 |
| 路由布局缓存 | `NFR:api/text/route/TextRenderRouteApi.java:28, 327-336` | 512/FontRenderer | compat 应完全绕过 route |
| 结构化解析缓存 | `StructuredTextRuntime.java:43-49` | 512 | compat 应完全不解析 |
| 磁盘缓存 | 仅 Cosmic glyph/field | 无总容量上限 | compat 需要一套自己的、有上限的磁盘页缓存 |

结论：**NFR 现有缓存都不适合直接拿来做 compat 的页缓存**。`FontSet`/`FontTexture` 是「按字形打包」，而 SmoothFont 式兼容模式需要「按 256 码点分页」——只有分页才能做到「一页一次栅格化、一页一次磁盘读写、一页一次淘汰」。

### 3.5 一个必须正视的现状：当前没有真正的「原版直通」

`VanillaCompatibilityTextRoute.supports()` 的判断是 `requiresStructuredRendering() || fixCjkLineBreak()`（`NFR:core/font/route/VanillaCompatibilityTextRoute.java:17-19`），而 `fix.cjkLineBreak` 默认 **true**（`NeofontrenderConfig.java:568-570, 1720, 1834`）。因此即使 `rendering.engine = "vanilla"`：

- `drawString` / `getStringWidth` 仍会进入 route，被 `VanillaCompatibilityRouteLayout` 在 `ScopedFontRenderBypass` 内用原版 `drawString` 重画（`VanillaCompatibilityRouteLayout.java:51-72`）；
- 视觉上接近原版，但调度不是原版，且每个字符串都要付出 `StructuredText` 解析 + route layout 的成本。

所以 compat 不能建立在 `vanilla` 引擎上，必须在 `TextRenderRouteApi.layout()` 入口做**无条件直通**（见 §5.3）。

---

## 4. 目标模式规格

### 4.1 行为契约

| 能力 | 归属 | 说明 |
| --- | --- | --- |
| 字符串遍历、`§` 颜色/样式解析 | 原版 | `renderStringAtPos` 原样执行 |
| 换行、`listFormattedStringToWidth`、`sizeStringToWidth`、`trimStringToWidth` | 原版 | 只读宽度数组 |
| `getStringWidth` / `getCharWidth` | 原版 | compat 只保证「用之前表已填好」，算术完全走原版 |
| 粗体二次绘制、斜体 shear、阴影双趟、下划线/删除线、`§k` | 原版 | compat 不复制这些逻辑 |
| 逐字绘制 | 原版调用 compat 的叶子 hook | 只覆盖 NFR 字体能显示的码点 |
| 字形位图 / 页图集 | NFR | 16×16 页、码点连续 |
| 前进宽度 / 字符宽度表 | NFR | 回填 `charWidth[256]` / `glyphWidth[65536]` |
| shaping / 连字 / kerning / BiDi / emoji ZWJ / 彩色 emoji | 无 | 逐 UTF-16 `char` 处理，仅 BMP |
| SDF / 模糊阴影 / 亮度补偿 / 增强管线 | 无 | 固定管线、GL 当前色 |
| 内联对象 / 结构化文本 / hex 渐变 / 动画标签 | 无 | 语法按字面字符处理（可选 strip PUA 标记） |
| 异步渲染 / 字符探测 / 分段缓存 | 无 | compat 是纯同步的 |

### 4.2 覆盖语义（covered / uncovered）

这是「只提供字符集」的核心：

- `covered(cp)` = 配置字体链中至少一个字体 `canDisplay(cp)`，且不是空格/NBSP/`§`/控制符。
- 覆盖的码点：宽度表由 NFR 填写，`renderDefaultChar` / `renderUnicodeChar` 由 NFR 绘制。
- 未覆盖的码点：**不写宽度表、不 cancel**，原版继续用 `ascii.png` / `unicode_page_*.png` 的字形与宽度。这样既保留了资源包/原版对生僻字的兜底，也让「NFR 只提供它有的字符」这句话在行为上成立。
- 空位宽度为 0 的字符（组合记号）单独处理：返回 0 前进，但允许绘制（见 §4.4）。

### 4.3 度量规格（关键）

compat 的宽度必须**用原版公式**表达，而不是把 AWT 的 float advance 直接塞给游戏。原因是原版 `getCharWidth` / `renderUnicodeChar` 有自己的量化规则，`doDraw` 还有 `posX += (int) f` 的截断（`VANILLA:519`）。

**(a) ASCII 页（`renderDefaultChar(int index)`）**

原版用一张固定的 256 项索引表把 `char` 映射到 `ascii.png` 的格子（`VANILLA:216`、`:631`）。compat 需要同一张表（只作为数据常量）：

```
charWidth[index] = clamp(round(advance_gui), 1, 32)
renderDefaultChar 返回 charWidth[index]
```

**(b) Unicode（`renderUnicodeChar(char ch)`）**

原版字节编码：

```
byte = (left << 4) | right
getCharWidth     = (right + 1 - left) / 2 + 1     // 整数除法
renderUnicodeChar 返回 = (right + 1 - left) / 2.0 + 1
四边形宽度       = (right + 1 - left) / 2.0
```

给定 AWT 的前进宽度 `a`（GUI px）。**左 bearing 不写进 nibble**（上 4 位固定 0，与 SmoothFont 的 OS 字体路径一致，`SF:FontRendererHook.java:355, 395`），而是烘焙进页图：页内绘制时把字形按 bearing 偏移，四边形仍从 `posX` 起画：

```
left  = 0
right = clamp(round(2 * (a - 1)) - 1, 0, 15)
```

校验：`a = 8.5` → `right = 14` → 四边形 7.5、前进 8.5；`a = 9` → `right = 15` → 四边形 8、前进 9；`a = 4` → `right = 5` → 四边形 3、前进 4；`a = 10`（宽 emoji）→ clamp 到 15，前进 9（**量化上限 9 px，这是原版字节格式的硬限制**）。

> 把 bearing 烘焙进页图而不是写进 nibble，是因为 `left > 0` 会吃掉可用宽度：例如 `a = 8.5, left = 2` 时 `right` 需要 16 才能表达 8.5，而字节最大只有 15。SmoothFont 对 OS 字体也选择了 `left = 0`，只对 vanilla 贴图路径保留左列。

> 这也意味着：全角 CJK 在 8.5 px 字号下前进 8.5，在 9 px 字号下会被压到 9，超过 9 px 的宽字形一律按 9 处理。`compat.metricMode = "font"`（可选）会额外接管 `getCharWidth` 的返回值并返回 float 宽度，绕过这个限制，但会偏离原版语义，默认关闭。

**(c) 一致性**

- `charWidth` 与 `glyphWidth` 对同一个字符必须给出同样的前进语义；`unicodeFlag` 为 true 时原版走 `glyphWidth`，为 false 时 ASCII 走 `charWidth`——所以**两套表都要填**。
- `compat` 默认**不改写** `getCharWidth` 的返回值：只在既有 `sfr$onGetCharWidth` 钩子的最前面调用 `engine.ensureMetricsFor(ch)` 把该页的表填好，然后让原版方法体继续执行。这样「测量」与「布局」都经过同一段原版代码，不存在两套算法漂移。
- 可选的 `metricMode = "font"` 才让 `getCharWidth` 返回 float 量化后的值；仅建议给「不在乎与原版逐像素一致、但要更精确间距」的用户。

### 4.4 绘制规格

- **页与格**：页 `p = cp >> 8`，格 `i = cp & 0xFF`，16×16 排列；页边长 `16 * (cell + 2 * gutter)`；`cell` 由该页字形的最大 `ascent + descent` 决定（按页计算，避免全局最大 bbox 浪费）。
- **四边形宽度 = 前进 - 1**：这是原版两条路径共同的规律——ASCII 的 `renderDefaultChar` 用 `f = charWidth - 0.01` 且四边形画到 `posX + f - 1`（`VANILLA:229-239`），Unicode 的四边形是 `(right+1-left)/2` 而返回值再加 1（`VANILLA:279-291`）。compat 沿用这个「1 px 余量」，让字形墨迹与下一字之间留出原版同样的空隙。
- **四边形**：与 SmoothFont 同构——横向从 `posX` 画到 `posX + quadWidth`；纵向按**基线对齐**：`top = posY + referenceBaseline - ascent / R`，高度 `cell / R`（`R` = rasterScale，1 texel = `1/R` GUI px；`referenceBaseline` 复用 NFR 的 `font.referenceBaseline`，默认 7.0）。z = 0；斜体上边 `+1`、下边 `-1`；gutter 外扩 1 texel 防渗色。
- **颜色 / 状态**：不在顶点里写颜色，沿用 GL 当前颜色；不改 blend / alpha test / texenv；只 `bindTexture` + 设置过滤参数。这样原版的阴影变暗、alpha、`GlStateManager.color` 语义全部保留。
- **立即模式**：使用 `GlStateManager.glBegin(GL_TRIANGLE_STRIP)` + `glTexCoord2f` + `glVertex3f` + `glEnd`（与 `VANILLA:231-240`、`SF:FontRendererHook.java:455-464` 一致），**不用 Tessellator**，避免破坏调用方可能已打开的 `BufferBuilder`。
- **组合记号**：`advance = 0` 的字符（Unicode 类别 6/7/8）只绘制不前进；允许负 bearing，页生成时把 bbox 外扩到 cell 内。
- **空格 / NBSP**：原版 `renderChar` 在进入叶子方法前就返回 4.0（`VANILLA:207-213`），compat 默认不改；如需自定义空格宽度，需额外 hook `renderChar`（可选，默认关闭）。
- **尺度**：`font.size` 仍决定逻辑 em 与度量基准（取基础值，忽略 `font.adaptiveSize`——否则同一字符串的宽度会随 GUI scale 变化，直接破坏原版度量语义），`compat.rasterScale` 只决定页的纹素密度（清晰度），不改变布局；`rendering.adaptiveRasterScale` 在 compat 下强制关闭——自适应倍率会让同一字符在不同 GUI 缩放下产生多套页，直接击穿页缓存。

### 4.5 明确不做

- 不做 shaping / 连字 / kerning / BiDi / emoji ZWJ / 彩色 emoji；
- 不做 SDF/MSDF、模糊阴影、亮度补偿、增强/着色器管线；
- 不做内联对象、结构化语法、hex 渐变、TextAnimator/Brilliant；
- 不做 CJK 重排、异步渲染、字符探测、分段缓存；
- 不支持增补平面（astral）：原版按 UTF-16 `char` 遍历，代理对天然无法处理（与 SmoothFont 相同）。

对 TinkersAntique 的 PUA 颜色标记（`\uE700-\uE7FF`）建议提供 `compat.legacyMarkers = strip | literal | tinkers`：默认 `strip`，在进入原版循环前由 compat 做一次零成本过滤；`tinkers` 需要结构化解析，超出本模式范围，默认不启用。

### 4.6 与 cosmic / sfr 的正交性：compat 不是「后端选项」

结论先说：**compat 是第四个互斥引擎，不是「engine=cosmic/awt + compat=true」的组合开关。** 它没有「文本后端」可选，因为「文本后端」在定义上已经被原版 `FontRenderer` 占用了。

需要区分三层，混在一起就会产生「兼容模式能不能选 cosmic」的疑问：

| 层 | 职责 | compat 的选择 | 能否更换 |
| --- | --- | --- | --- |
| 文本后端（谁遍历、测量、布局、画阴影/粗体/下划线） | `renderStringAtPos` 的所有权 | **原版 `FontRenderer`** | **否**，这是 compat 的定义 |
| 字形栅格器（谁把码点画成位图、给 advance） | 256 码点/页的位图生成 | **AWT / Java2D** 或 **Cosmic（ABI 16，实验）** | 可选；v1 先 AWT |
| 字体来源（用哪个 TTF、回退链） | `font.name` / `font.fallbacks` / 本地文件 | NFR 现有字体链 | **是**，与 `sfr`/`cosmic` 共用同一套配置 |
| 度量 | 前进宽度量化成 `charWidth` / `glyphWidth` | AWT metrics → 原版公式 | 否（必须与原版算术同构） |
| 阴影 / 粗体 / 斜体 / 删除线 / `§k` | 样式状态机 | 原版 | 否 |

为什么不能把 `cosmic` 或 `sfr` 当 compat 的「文本后端」：

1. **布局所有权冲突**：`sfr` 和 `cosmic` 都是整串渲染器——`ModernStructuredRouteLayout` 命中后直接 `draw` 整段（`NFR:core/font/route/ModernStructuredRouteLayout.java:83-105`），`renderStringAtPos` 会被 cancel。compat 的整个价值就是「不 cancel、让原版循环跑」。两者不可能同时成立。
2. **Cosmic 的 JNI 是「按 run」而不是「按字形」**：`CosmicNative` 的注释写明 “one call shapes/rasterizes one complete run”（`NFR:core/font/cosmic/CosmicNative.java:3-4`），对外只有 `measure/render/measureSized/renderSized/...`（`:32-46`），没有「单字形 bbox / bearing / 逐码点 advance」的接口。要用它生成 16×16 页，得逐字调 `renderSized`、再从整串位图里裁出 cell、自己猜 bearing——既慢又引入 native 依赖，与「简单模式、无现代特性」直接矛盾。
3. **shaping 语义冲突**：Cosmic 的 advance 是 shaping 之后的 run 级结果；compat 要的是「单码点、无 kerning、无连字」的确定性宽度。用 Cosmic 测 `String.valueOf(ch)` 虽然也能得到数，但它和 Cosmic 正常的上下文 shaping 不是同一套语义，等于用一个复杂引擎模拟一个简单引擎。
4. **失败隔离**：compat 的目标之一是「没有 native 也能工作」（这也是它作为排障/兼容模式的价值）。把 Cosmic 设为必需后端会把这个优势丢掉。
5. **`sfr` 也不行**：复用 `sfr` 的 `FontSet`/`BakedGlyph` 意味着继续走它的整串绘制与 `ceil(advance)` 度量，回到「接管布局」的老路；它只能作为「字形栅格与页生成」的实现细节被借鉴，不能作为 compat 的文本后端。

如果未来确实想给 compat 提供第二种栅格器，正确的形态是：

```toml
[compat]
rasterBackend = "awt"    # awt | cosmic（实验，ABI 16）
```

- 它只影响「页位图怎么生成」，不影响布局、度量公式、缓存键结构（缓存键里加 `rasterBackend` 即可）。
- 需要 native 侧新增「单字形栅格 + bbox/bearing/advance」接口；在现有 run-oriented ABI 上硬做，收益（略好的 hinting/fallback 一致性）远小于成本（JNI 调用、裁剪对齐、平台差异、缓存失效）。
- 实现顺序：先交付 `awt` 路径，再按 [Cosmic ABI 16 设计](cosmic-abi-16-glyph-api.md) 增量扩展 native（`glyphAdvances` + `renderGlyphPage`），最后接 `CosmicGlyphRasterizer`；失败自动回退 AWT。

compat 下**仍然可以配置**的东西：字体家族/回退链/字重/字号（逻辑 em）、`rasterScale`（清晰度）、`gutter`、过滤模式、缓存预算、PUA 标记处理、`unaffectedClasses`。**不能配置**的东西：`rendering.advancedStringMode`、`rendering.sdf`/`msdf`、`shadow.modern`、`performance.asyncFontRendering`、`performance.monospaceCharacterCache`、`fix.cjkLineBreak`、内联/结构化相关项——它们要么被强制关闭，要么在设置界面里置灰。

`sfr → awt` 命名迁移、`compat` 双栅格器的形态选择，以及 Arc3D 是否可用的进一步分析，见 [引擎命名与 compat 形态分析](engine-naming-and-compat-backends-analysis.md)。

---

## 5. 架构设计

### 5.1 组件与包结构

新增 `NFR:core/font/compat/`：

```
core/font/compat/
├── CompatFontEngine        // 生命周期、当前字体、全局开关、revision
├── CompatFontFace          // 字体链（primary/fallbacks/system）+ AWT Font + 度量
├── CompatGlyphPages        // 页索引、覆盖位图、charWidth/glyphWidth 表
├── CompatPageRasterizer    // 256 码点 → 页位图（AWT 一次画 16×16）
├── CompatPageCache         // L1：页位图 LRU（灰度 byte[]，可选 gzip）
├── CompatPageTextures      // L2：GPU 页纹理（DynamicTexture 或 1B/px 自定义纹理）
├── CompatDiskCache         // L3：磁盘页缓存（指纹目录、PNG、GC）
├── CompatMetrics           // 度量计算与量化（§4.3 的公式）
└── CompatDiagnostics       // F3 / 命令 / 日志
```

可选：`NFR:api/text/CompatCharsetApi.java`，暴露 `hasGlyph(cp)`、`coveredRanges()`、`pageCount()`，方便其他 mod 查询「NFR 提供了哪些字符」。

### 5.2 Mixin 改动

#### 新增 4 个注入 + 复用 1 个既有钩子（全部在 `MixinFontRenderer`）

```java
// 0) 测量前补表：复用已有的 sfr$onGetCharWidth（:124），在它最前面加一行；
//    不 cancel，让原版算术原样跑
//    CompatFontEngine.activeOrNull() != null 时 engine.ensureMetricsFor(character);

// 1) ASCII 叶子
@Inject(method = "renderDefaultChar(IZ)F", at = @At("HEAD"), cancellable = true)
private void nfr$renderDefaultChar(int index, boolean italic,
                                   CallbackInfoReturnable<Float> cir) {
    CompatFontEngine engine = CompatFontEngine.activeOrNull();
    if (engine == null) return;
    Float width = engine.drawAsciiIndex((FontRenderer) (Object) this, index, italic);
    if (width != null) cir.setReturnValue(width);      // null => 原版继续画
}

// 2) Unicode 叶子
@Inject(method = "renderUnicodeChar(CZ)F", at = @At("HEAD"), cancellable = true)
private void nfr$renderUnicodeChar(char ch, boolean italic,
                                   CallbackInfoReturnable<Float> cir) { ... }

// 3/4) 原版加载完宽度表后，用 NFR 的值覆盖「已覆盖」的条目
@Inject(method = "readFontTexture", at = @At("RETURN"))
private void nfr$afterReadFontTexture(CallbackInfo ci) { ... }

@Inject(method = "readGlyphSizes", at = @At("RETURN"))
private void nfr$afterReadGlyphSizes(CallbackInfo ci) { ... }
```

要点：

- `renderDefaultChar(int,boolean)` / `renderUnicodeChar(char,boolean)` 在 vanilla 里是 `protected`（`VANILLA:223, 261`），Mixin 直接注入即可，**不需要 AT**；`neofontrender_at.cfg:38-41` 现有注释也明确「保留 protected 让 Forge 子类 override」。
- 用 `@Unique` 字段记录每个 `FontRenderer` 实例的 `compatRevision`，字体 reload 后 revision 变化，首次使用时重新回填宽度表；避免维护实例列表。
- 现有 9 个注入在 compat 下短路：
  - 其中 5 个经 `sfr$shouldHook()` 统一挡住（`drawString` / `renderStringAtPos` / `getStringWidth` / `trimStringToWidth` / `sizeStringToWidth`），只需在 `sfr$shouldHook()` 增加 `!NeofontrenderConfig.useCompatEngine()`（`MixinFontRenderer.java:261-266`）；
  - `getCharWidth` 的 `sfr$isAnyActive()` 依赖 `isSfrActive()/isTextBackendActive()`（`:257-259`），compat 下二者均为 false，天然不命中（但仍要在它最前面补 `ensureMetricsFor`）；
  - `wrapFormattedStringToWidth` 的 `sfr$wrapExtendedColors`（`:214-225`）**没有 `shouldHook` 检查**，虽然默认只在 hex/Tinkers 标记下返回非 null，compat 仍应显式 return；
  - `drawSplitString` 的 `sfr$drawCjkParagraph`（`:227-241`）同样**没有 `shouldHook` 检查**，只要 `fix.cjkLineBreak()` 为 true 且注册了 paragraph provider 就会接管，compat 下必须显式 return；
  - `renderString` 的 `sfr$captureRenderPassColor`（`:65-70`）只记录颜色，无副作用；
  - `sfr$onDrawString` 的 `enableAlpha + GL_ALPHA_TEST`（`:79-80`）保留也无害，但为了 100% 原版语义，建议在 compat 下也跳过。
- 叶子 hook 的 cancel 条件：`covered(ch) && pageReady(ch)`；否则返回 `null`，让原版方法体执行（画原版位图、用原版宽度）。

#### 页面绘制（伪代码）

```java
Float drawAsciiIndex(FontRenderer font, int index, boolean italic) {
    char ch = VanillaAsciiSheet.CHARS[index];
    return draw(font, ch, italic, index);
}

Float draw(FontRenderer font, char ch, boolean italic, int asciiIndex) {
    if (!pages.isCovered(ch)) return null;
    CompatPage page = pages.pageFor(ch);          // 可能触发栅格化 + 上传
    if (page == null || !page.hasGlyph(ch)) return null;
    bindPage(page);                                // TextureManager.bindTexture + 过滤参数
    float quad = page.quadWidth(ch);               // (right+1-left)/2
    drawQuad(font.posX, font.posY, page.uv(ch), quad, italic); // 立即模式
    return asciiIndex >= 0 ? font.charWidth[asciiIndex] : page.advance(ch);
}
```

注意 `TextRenderRouteApi.layout()` 在 compat 下直接返回 passthrough，因此 `drawString` / `renderStringAtPos` 不会被 cancel，控制流一定回到原版循环。

### 5.3 路由与功能门控

compat 必须保证「没有任何 NFR 现代路径插手」：

| 位置 | 改动 |
| --- | --- |
| `TextRenderRouteApi.layout()`（`NFR:api/text/route/TextRenderRouteApi.java:56`） | 顶部加 `if (NeofontrenderConfig.useCompatEngine()) return TextRenderRoutes.passthrough(...)`，不解析、不缓存 |
| `VanillaCompatibilityTextRoute.supports()` | 加 `!useCompatEngine()`（同时修掉 §3.5 的 vanilla 引擎漏洞） |
| `ModernStructuredTextRoute.supports()` | 已由 `useVanillaEngine()` 挡住时无碍，但 compat 不是 vanilla，需再加 `!useCompatEngine()` |
| `MixinTextureManager`（`:21-43`） | compat 下只对原版字体页恢复 `setBlurMipmap(false,false)`，不要按 `rendering.*` 全局改 |
| `MixinGuiEnchantment` / `MixinReagenchantGuiReagentTable` | compat 下关闭附魔名替换（走原版） |
| `MixinTileEntitySignRenderer` / `MixinTileEntityRendererDispatcher` | 告示牌 LOD/遮挡剔除是独立性能特性，可保留，但需在文档里声明「非纯原版」 |
| `MixinForgeGuiUtils` / `MixinModularTextRenderer` | tooltip 宽度改 visual bounds 在 compat 下关闭，回原版测量 |
| `MixinGuiUtilRenderComponents` + `CjkComponentLineWrapper` | compat 下关闭 CJK 换行 |
| `MixinGuiOverlayDebug` / `NeofontrenderCommand` | 引擎名增加 `compat`，F3 增加 compat 缓存行 |
| `NfrSettingsControls`（`:140, :318-331`） | 引擎下拉增加 `compat`，补 i18n |
| `NeofontrenderConfig.normalizeRenderingEngine`（`:2126-2150`） | 接受 `compat` / `compatibility` / `classic`，统一写 `compat` |
| `rendering.engine` 注释（`:1505`） | 改为 `vanilla, sfr, cosmic, or compat` |

### 5.4 生命周期

```
MixinMinecraft.init (NFR:mixin/MixinMinecraft.java:19-37)
  -> FontManager.init(textureManager)
  -> FontManager.reload(resourceManager)
       若 useCompatEngine():
         CompatFontEngine.reload(resourceManager)      // 建字体链、指纹、清 L1/L2
         compat 不创建任何 TextRenderBackend
```

- 资源重载：`FontManager` 已有 generation 机制（`FontManager.java:155-162`），compat 复用；旧页在 generation 不匹配时丢弃，不写回缓存。
- 配置变更：`reload()` 触发指纹重算；字体/字号/AA/scale 变化 → 新指纹目录，旧目录由 GC 延后清理。
- 关闭：`FontManager.closeInternal()` 调用 `CompatFontEngine.close()`，删除 GL 纹理、清空 L1/L2、停止生成线程。

### 5.5 回退链

| 场景 | 行为 |
| --- | --- |
| AWT 不可用 / 字体加载失败 | compat 不激活，`FontManager` 回退 `vanilla`（与现有 `prepareAwtBackend` 失败路径一致） |
| 某码点字体链无字形 | 不覆盖该码点，原版位图字形兜底 |
| `renderDefaultChar`/`renderUnicodeChar` 被子类重写 | 叶子 hook 不生效，该实例自动退回原版字形；检测到「有宽度、从未进入叶子」时记一条一次性日志 |
| 第三方整体替换 `drawString`/`renderStringAtPos`（如 SmoothFont 本体、StellarAPI） | compat 与它们互斥；文档声明，必要时在 `unaffectedClasses` 里加黑名单 |
| 页栅格化异常 | 该页标记失败，按未覆盖处理；不崩溃、不重试风暴 |
| 磁盘缓存损坏 | 校验 magic + 尺寸 + CRC；失败删文件并回退到重新栅格化 |

---

## 6. 缓存机制设计

### 6.1 分层

```
绘制一个字
   │
   ├─ L0 覆盖表 / 宽度表（堆内数组，常驻）           ~0.3 MB
   │
   ├─ L1 页位图（灰度 byte[]，LRU 按字节，可选 gzip） 8 页 ≈ 2.6 MB
   │       └─ 命中 -> 直接上传
   │
   ├─ L2 GPU 页纹理（DynamicTexture / 1B-per-pixel）  8 页 ≈ 3–12 MB VRAM
   │
   └─ L3 磁盘页缓存（PNG，指纹目录）                  默认 64 MB 上限
           └─ 命中 -> 读 PNG -> 进 L1 -> 上传
```

### 6.2 键与指纹

**页键** = `(fingerprint, pageIndex)`，指纹由下列字段拼接后做 SHA-256：

```
NFR 版本 | 缓存格式版本 | 页布局版本
字体链描述（每个字体的 name/path + 文件内容 SHA-256 或 size+mtime）
fontSize | style | variableWeight
antialiasMode | fractionalMetrics | lcdSubpixel
rasterScale | cell 计算版本 | gutter | 页编码版本
JVM 主版本 | OS 名
```

把 `JVM 主版本 + OS` 放进指纹是为了避免「Java 升级/换平台后 AWT 光栅化结果变化」导致缓存串味；代价只是换 JVM 后重新生成一次。

**失效**：指纹变化 = 全新目录；旧目录由 GC 按 TTL/容量清理。绝不原地复用。

### 6.3 L1：页位图缓存

- 值：`byte[pageSide * pageSide]`（灰度，0–255），可选 gzip（`Deflater`，比 SmoothFont 的 `GZIPOutputStream` 更省头）。
- 结构：`LinkedHashMap<Integer, PageBitmap>`（access-order）+ 手写字节计数；`removeEldestEntry` 不足以按字节淘汰，需在 `put` 后循环 `evict`。
- 默认预算：`compat.cache.memoryBytes = 8 MiB`（@R=3 可容纳约 25 页），`compat.cache.memoryPages = 8`；两个上限取先到者，默认实际是 8 页 ≈ 2.6 MB。
- 生成线程只写 L1；渲染线程只读/上传。`synchronized` 粗锁即可（页级操作，频率低）。

### 6.4 L2：GPU 页纹理

- 首选 `DynamicTexture(pageSide, pageSide)`（1.12 已是 `int[]` + `updateDynamicTexture()`），实现最简单；但每页 CPU 4 B/px + GPU 4 B/px。
- 进阶：自定义 `AbstractTexture`，上传 `GL_ALPHA`/`GL_R8`（1 B/px），CPU 侧只保留灰度 `byte[]`，可把 8 页从 ≈10–12 MB 降到 ≈2.6–3 MB。建议 P1 先 `DynamicTexture`，P2 再换 1B/px。
- 过滤：`GL_NEAREST`/`GL_LINEAR` 由 `compat.filter` 控制，`GL_CLAMP_TO_EDGE` 固定；mipmap 默认关闭（原版字体页也没有 mipmap，且 mipmap 会让 gutter 失效）。
- 淘汰：按页计数/字节，`deleteTexture` 后从 map 移除；与 L1 独立（L1 可保留位图，便于快速重传）。

### 6.5 L3：磁盘页缓存

- 目录：`<gameDir>/neofontrender/cache/compat-pages/<fingerprint>/`；文件：`p<page>.png` + `meta.json`（页布局版本、cell、gutter、页边、CRC32）。
- 格式：灰度 PNG（`BufferedImage.TYPE_BYTE_GRAY`），典型 50–300 KB/页；CJK 页比拉丁页大。
- 写入：临时文件 + `Files.move(ATOMIC_MOVE)`；失败静默放弃（缓存不是正确性依赖）。
- 读取：渲染线程**不**同步读盘；首次使用页时先查 L1，miss 则提交异步任务（读盘 → 解码 → L1 → 下一帧上传）。首帧可临时用原版字形兜底（与 Cosmic async fallback 同思路），避免卡顿。
- GC：启动时异步扫描：删除指纹不匹配的目录；对当前目录按 `lastModified` LRU 删到 `compat.cache.diskMaxBytes`（默认 64 MiB）；删除超过 `diskTtlDays`（默认 30 天）未访问的页面。全部在后台线程，失败只记日志。
- 统计：命中/未命中/写入/读取字节/当前占用；F3 与 `/neofontrender info` 可见。

### 6.6 度量缓存

- 常驻数组：`float[65536] advances`（256 KB）、`byte[65536] glyphWidth`（64 KB）、`int[256] charWidth`（1 KB）、`boolean[256] pageMetricsDone`。
- 填充：按页懒计算，但分两级——首次 `getCharWidth(ch)` 只**同步算该字符**（`canDisplay` + `createGlyphVector`，约 10–30 µs），同时把整页 256 个码点的度量提交后台；首次绘制该页时，页栅格化会顺手把该页度量算完（整页约 3–10 ms）。这样测量路径永远只付单字符成本，不会在布局中途卡 10 ms。
- 可选磁盘：把三张表打包成 `metrics.bin`（约 320 KB）放进指纹目录，二次启动直接读入，省掉逐页度量。
- 与页位图解耦：度量不依赖栅格化，因此 `getStringWidth` 在页面尚未生成时也能得到正确宽度。

### 6.7 并发模型

| 线程 | 允许做的事 |
| --- | --- |
| 渲染线程 | 读 L1、绑定/上传 L2、绘制；绝不阻塞在磁盘 I/O 上 |
| 生成线程（单线程池） | AWT 栅格化、度量计算、PNG 编码、磁盘写 |
| GC 线程（低频） | 扫描/删除旧指纹目录与超限文件 |

所有跨线程状态用 generation + `volatile` 标志；字体 reload 时 generation++，旧任务的结果直接丢弃。

### 6.8 预热策略

- 默认：`compat.prefetchBasicLatin = true`，在字体加载完成后异步生成 Basic Latin 页（page 0），首屏不卡。
- 可选：`compat.prefetchLanguagePages = true` 时读取当前语言文件的字符集，按覆盖度最高的前 N 页预取（默认 2 页）。
- 默认关闭「全量预取」：那是 SmoothFont 的做法，首启代价太大，与「缓存机制」的初衷相悖。

### 6.9 观测

- F3 新增一行：`NFR compat: pages 7/8 L1 2.1M/8M | tex 7 | disk 42M/64M hit 98.7% | glyphs 65536 cov 21k`。
- `/neofontrender info` 输出指纹、字体链、页统计、磁盘统计。
- 缓存管理页增加「兼容模式缓存」分组与「清空」按钮。
- 一次性日志：字体链、指纹、首启耗时、回退原因。

### 6.10 与现有缓存的关系

compat **不复用** `FontSet` / `FontTexture` / Cosmic 缓存：

- `FontSet` 是逐字形 LRU，没有页概念，无法做页级磁盘缓存；
- `FontTexture` 是 shelf 打包，页内容与码点无固定映射，无法按页失效；
- Cosmic 的键空间、SDF/field 缓存与 compat 无关，复用只会互相污染。

复用点仅限：字体加载、AWT 参数、`ClientTextureDisposal`、`FontManager` 的 generation/生命周期模式。

---

## 7. 性能与内存估算

参数：`fontSize = 8.5` GUI px/em；`rasterScale = R`；`em = 8.5R` texel；`cell ≈ ceil(ascent+descent)+2`；`gutter = 2`；`pageSide = 16 * (cell + 2*gutter)`。

| R | em texel | cell | pitch | pageSide | 页像素 | 灰度页 | RGBA 页 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 2 | 17 | 22 | 26 | 416 | 173 K | 169 KB | 0.66 MB |
| 3（建议默认） | 25.5 | 32 | 36 | 576 | 332 K | 324 KB | 1.27 MB |
| 4 | 34 | 42 | 46 | 736 | 542 K | 529 KB | 2.07 MB |

**默认预算（R=3，8 页）**

| 项 | 预算 |
| --- | --- |
| 度量数组 | ≈ 0.32 MB |
| L1 页位图（8 页灰度） | ≈ 2.6 MB（gzip 后 ≈ 0.6–0.9 MB） |
| L2 GPU 页纹理（8 页） | ≈ 10 MB（RGBA）或 ≈ 2.6 MB（1 B/px） |
| 磁盘缓存 | 64 MB 上限，典型 CJK 30 页 ≈ 5–10 MB |
| **合计常驻** | **≈ 13 MB（RGBA）或 5.6 MB（1 B/px）** |

**耗时**

| 场景 | 估算 |
| --- | --- |
| 首启 | 0 页（仅字体解析） |
| 首次绘制 Basic Latin | 1 页 × 256 字形 ≈ 2–5 ms + 上传 0.3 ms |
| 首次绘制 CJK 页 | 5–15 ms（复杂轮廓） |
| 稳态每字 | 1 次数组/位图查找 + 4 顶点立即模式，≈ 原版位图字形的量级；相对原版开销预计 < 10% |
| 二次启动 | 命中磁盘页 → 解码 + 上传，约 1–3 ms/页 |

**与 SmoothFont / NFR 现有引擎对比**

| 维度 | SmoothFont 2.1.4 | NFR compat（本方案） | NFR cosmic（默认） |
| --- | --- | --- | --- |
| 首启字形生成 | 启用 OS 字体时 257 页 / ≈6.6 万字形 eager | 0 页，按需 | 0（按串） |
| 内存 | `GlyphImage[257]` 无淘汰；默认灰度+gzip | L1 8 页 + 度量 ≈ 3 MB | 文本纹理无字节上限，可达数百 MB |
| 磁盘缓存 | 无 | 有（64 MB 上限 + GC） | 仅 SDF field/glyph（无总上限） |
| 每字绘制 | 立即模式 4 顶点 + shader | 立即模式 4 顶点，无 shader | 整串纹理 quad |
| 布局 | 原版 | 原版 | 自有 shaping/布局 |
| 现代特性 | 无 shaping | 无 shaping | shaping/连字/BiDi/emoji |

---

## 8. 兼容性风险矩阵

| # | 风险 | 触发条件 | 影响 | 对策 |
| --- | --- | --- | --- | --- |
| 1 | 子类整体重写 `renderDefaultChar`/`renderUnicodeChar` | Tinkers `CustomFontRenderer`、IndustrialWires `RawModelFontRenderer` 等 | 叶子 hook 不生效，compat 字形不出现 | 检测「有宽度、从未进入叶子」→ 该实例禁用并记日志；提供 `compat.unaffectedClasses` |
| 2 | 第三方整体替换 `drawString`/`renderStringAtPos` | SmoothFont 本体、StellarAPI | 双方抢同一入口 | 文档声明互斥；或检测后自动让位 |
| 3 | OptiFine 把 `charWidth` 换成 float[] | OptiFine + 未开 OS 字体 | 回填数组类型不匹配 | 检测 `charWidth` 字段类型/类名；不匹配则禁用 compat（SmoothFont 同样处理，`SF:FontRendererHook.java:617-653`） |
| 4 | `glyphWidth` 字节量化上限 | 宽字形（emoji、全角 > 9 px） | 前进被 clamp 到 9 | 文档说明；`metricMode = font` 可选绕过 |
| 5 | `§k` 随机选字死循环 | 随机候选字符宽度全为 0 | 客户端卡死 | 保证覆盖字符宽度 ≥ 1；未覆盖字符保留原版非零宽度 |
| 6 | `unicodeFlag` 双分支 | 用户开 Force Unicode | 同一字符在两种取值下走 `charWidth` 或 `glyphWidth` 不同分支 | 两套表同时填、数值同源；golden test 覆盖两种 flag |
| 7 | 资源包替换 `ascii.png` / `unicode_page_*` | 资源包字体 | compat 覆盖字符不再使用资源包字形 | 文档说明；未覆盖字符仍走资源包 |
| 8 | 纹理渗色 / 小数 GUI scale | GUI scale 1–4、小数缩放 | 边缘出现邻格像素 | gutter + `GL_CLAMP_TO_EDGE` + 按 scale 选 NEAREST/LINEAR |
| 9 | 字体 reload 竞态 | 切换资源包/字体 | 旧页写回新缓存 | generation 校验；旧任务结果丢弃 |
| 10 | 线程安全 | 生成线程与渲染线程 | 崩溃/花屏 | 生成线程不碰 GL；上传只在渲染线程；L1 加锁 |
| 11 | 磁盘/内存无界 | 长会话、多字体 | 占用膨胀 | 三层全部有上限 + GC + TTL |
| 12 | 与 NFR 其他 mixin 冲突 | 告示牌 LOD、附魔名、tooltip 宽度 | 行为不再是纯原版 | §5.3 门控清单；文档标注「非纯原版」项 |
| 13 | AWT 不可用 | 无字体环境/无头 | 无法生成页 | 回退 `vanilla`，日志明确 |
| 14 | 增补平面字符 | emoji / 生僻字 | 显示为 tofu | 与原版一致；文档说明 |

**必须写的 golden test**（防止宽度漂移）：

1. 对 ASCII 0x20–0x7E、Latin-1、CJK 常用字，比较 `getStringWidth` 与逐字 `renderChar` 返回值之和；
2. 对同一字符串，在 `unicodeFlag = true/false` 两种状态下比较测量结果；
3. 对 `§l`、`§n`、`§m`、`§k` 文本，比较 compat 与原版位图字体的返回 X 与行宽（允许 ±1 px，记录分布）；
4. 对 `trimStringToWidth` 在 0..width 全区间扫描，比较截断边界（必须完全一致）。

---

## 9. 实施计划

### 9.1 阶段

| 阶段 | 内容 | 产出 | 预估 |
| --- | --- | --- | --- |
| P0 | `compat` 引擎值、配置项、`FontManager` 分支、4 个注入 + 1 处合并、朴素页栅格化（无缓存）、覆盖/回退 | 能在原版循环下显示 TTF 字形，`getStringWidth` 与原版算术一致 | 3–4 d |
| P1 | L1 页位图 + L2 GPU 页纹理 + LRU + F3 统计 | 稳态零重栅格、内存有界 | 3–4 d |
| P2 | L3 磁盘缓存（指纹/PNG/原子写/GC）+ 度量缓存 | 二次启动零栅格 | 2–3 d |
| P3 | 设置界面、i18n、命令、文档、golden test、兼容黑名单 | 可发布质量 | 2–3 d |

### 9.2 文件清单

**新增**（约 1.6–1.9k 行）

| 文件 | 职责 | 预估行数 |
| --- | --- | --- |
| `core/font/compat/CompatFontEngine.java` | 生命周期、开关、revision、实例表 | 220 |
| `core/font/compat/CompatFontFace.java` | 字体链 + AWT Font + 度量 | 200 |
| `core/font/compat/CompatGlyphPages.java` | 页索引、覆盖位图、宽度表 | 260 |
| `core/font/compat/CompatPageRasterizer.java` | 256 码点 → 页位图 | 220 |
| `core/font/compat/CompatPageCache.java` | L1 LRU（字节）+ 可选 gzip | 190 |
| `core/font/compat/CompatPageTextures.java` | L2 纹理 + 过滤 + 淘汰 | 180 |
| `core/font/compat/CompatDiskCache.java` | 指纹、PNG、原子写、GC | 250 |
| `core/font/compat/CompatMetrics.java` | §4.3 公式与量化 | 170 |
| `core/font/compat/CompatDiagnostics.java` | F3/命令/日志 | 100 |
| `api/text/CompatCharsetApi.java`（可选） | 覆盖查询 | 60 |

**修改**（约 350–450 行）

| 文件 | 改动 |
| --- | --- |
| `mixin/MixinFontRenderer.java` | +4 注入、`getCharWidth` 合并 ensure、compat 短路、`@Unique` revision |
| `core/font/FontManager.java` | `useCompatEngine()` 分支、`isCompatActive()`、reload/close、backendVersion |
| `core/config/NeofontrenderConfig.java` | engine 归一化、`[compat]` / `[compat.cache]` 键、默认值、注释 |
| `api/text/route/TextRenderRouteApi.java` | compat 直通 |
| `core/font/route/VanillaCompatibilityTextRoute.java` | `!useCompatEngine()` |
| `core/font/route/ModernStructuredTextRoute.java` | `!useCompatEngine()` |
| `mixin/MixinTextureManager.java` | compat 过滤策略 |
| `mixin/MixinGuiOverlayDebug.java`、`client/NeofontrenderCommand.java` | 引擎名/统计 |
| `client/gui/component/business/NfrSettingsControls.java` | 引擎项与显示名 |
| `client/gui/views/NfrRenderingSettingsView.java`、`NfrCacheSettingsView.java` | compat 选项/清缓存 |
| `resources/assets/neofontrender/lang/*.lang` | i18n |
| `docs/` | 本报告 + 用户文档 |

### 9.3 配置草案

```toml
[rendering]
engine = "compat"
# font.size 仍决定逻辑 em/度量；adaptiveRasterScale 在 compat 下忽略

[compat]
rasterBackend = "awt"        # awt | cosmic（实验，ABI 16，见 §4.6）
rasterScale = 3.0            # 固定栅格倍率：1 GUI px = rasterScale texel
gutter = 2                   # 每格四周留白（texel）
metricMode = "vanilla"       # vanilla | font
coverageFallback = "vanilla" # vanilla | tofu
legacyMarkers = "strip"      # strip | literal
prefetchBasicLatin = true
prefetchLanguagePages = false
filter = "auto"              # auto | nearest | linear

[compat.cache]
memoryPages = 8
memoryBytes = 8388608        # 8 MiB（L1）
compressedPages = true
diskEnabled = true
diskMaxBytes = 67108864      # 64 MiB
diskTtlDays = 30
```

### 9.4 验收标准

1. `compat` 下 `getStringWidth` 与逐字前进之和的差 ≤ 1 px（对 ASCII/CJK 各 1000 条随机样本）。
2. 未覆盖字符仍由原版位图字形显示（关掉 NFR 字体后可见差异）。
3. GUI scale 1/2/3/4 与小数缩放均无渗色、无 1 px 抖动。
4. 30 分钟聊天/滚动：页命中率 > 99%，堆增长 < 2 MB，无 GL 纹理泄漏。
5. 二次启动：已访问页面 100% 命中磁盘，首屏无可感知卡顿（< 50 ms）。
6. F3/命令可见 compat 行；缓存管理页可清空。
7. Tinkers/IndustrialWires/OptiFine 场景自动降级且日志明确。
8. 关闭 compat（切回 cosmic）后行为与当前版本一致，无残留状态。

### 9.5 测试矩阵

| 维度 | 用例 |
| --- | --- |
| 原版界面 | 主菜单、聊天、F3、书与笔、告示牌、命令方块、tooltip、Tab 列表 |
| 格式码 | `§0-§f`、`§l`、`§o`、`§n`、`§m`、`§k`、`§r`、未知格式码 |
| 字符集 | ASCII、Latin-1、CJK、全角标点、组合记号、生僻字、emoji（预期 tofu） |
| 测量 | `getStringWidth`、`trimStringToWidth` 正/反向、`sizeStringToWidth`、`listFormattedStringToWidth` |
| 显示 | GUI scale 1–4、小数缩放、Force Unicode on/off、全屏/窗口 |
| 第三方 | Tinkers、IndustrialWires、OptiFine、StellarAPI、BetterQuesting、HEI/JEI、ModularUI |
| 资源包 | 替换 ascii.png、替换 unicode page、无字体资源 |
| 生命周期 | 切换字体、切换资源包、`/neofontrender reload`、分辨率变化、退出重进 |
| 缓存 | 冷启动、热启动、删缓存、磁盘满、缓存文件损坏、跨 JVM 升级 |

---

## 10. 备选方案对比

| 方案 | 描述 | 优点 | 缺点 | 结论 |
| --- | --- | --- | --- | --- |
| **A. 页供给（本报告）** | 256 页、16×16、回填原版宽度表、叶子 hook | 语义最接近原版；页级缓存/磁盘/淘汰自然；与 SmoothFont 同构 | 需要新的页栅格与缓存层；宽字形受字节量化限制 | **推荐** |
| B. 复用 `FontSet` + hook `renderChar` | 沿用现有 shelf 图集，在 `renderChar` 处接管整字 | 改动最小（约 3–4 天）；复用现有 `BakedGlyph` | 没有页概念，磁盘缓存只能按字形；`renderChar` 被 `unicodeFlag`/空格短路影响；与现有 `FontSet` 的 4096 LRU 耦合 | 可作为 P0 的临时探针，不作为最终形态 |
| C. 只替换 `ascii.png` / `unicode_page_*` 纹理 | 不 hook 任何方法，运行时把 TTF 画进原版页纹理 | 兼容性最高（布局 100% 原版，无 hook） | 原版页固定 8×8/16×16、灰度、低分辨率；无法提升 TTF 清晰度；无法处理宽度/基线；等于「用 TTF 画像素字体」 | 不满足「NFR 提供字符集」的观感目标 |
| D. 纯覆盖 API | 只回答「有没有这个字」，渲染完全交给原版/系统 | 最简单 | 等于现有 `vanilla` 引擎，没有价值 | 排除 |

**决策**：以 A 为最终形态；若需要快速验证「叶子 hook + 宽度回填」是否成立，可先用 B 做 2–3 天的探针，再演进到 A（两者共享 `CompatMetrics` 与 `CompatFontFace`）。

---

## 11. 结论与建议

1. **可行**：NFR 的 AWT 字体链、配置/重载/诊断都能直接复用；新增的是「页供给 + 叶子 hook + 三层缓存」，与现有 Cosmic/SFR 路径互不干扰。compat 也**不加载 Cosmic 原生库**，可在没有 native 的环境里独立工作。
2. **建议作为独立引擎 `compat`**，默认不启用，文档明确它是「兼容/排障模式」，不是「更清晰的默认模式」。`compat` 与 `vanilla` / `awt` / `cosmic` 四选一、互斥，是引擎下拉里的独立条目；它没有「文本后端」可选，内部可以选「字形栅格器」（`compat.rasterBackend = awt | cosmic`），而不是 cosmic/awt 的文本后端（见 §4.6）。
3. **先修两个前置问题**：
   - `VanillaCompatibilityTextRoute` 在 `vanilla` 引擎下仍会接管（`fix.cjkLineBreak` 默认 true），需要加 `!useVanillaEngine()` / `!useCompatEngine()` 门；
   - `MixinTextureManager` 对所有 `textures/font/*` 的全局过滤改写，在 compat 下要恢复「原版字体页原样」的策略。
4. **缓存是这条路线相对 SmoothFont 的核心增量**：SmoothFont 用「257 页 eager + 无淘汰 + 无磁盘」换实现简单；NFR 应当用「按页懒生成 + L1/L2/L3 + 有界预算」换启动速度与内存可控。
5. **不要复制 SmoothFont 的反编译代码**：本报告只把它当作行为参照；所有实现应以 `VANILLA:FontRenderer.java` 的语义与 NFR 自己的 AWT 资产为依据，遵守 `PLAN.md` 的 clean-room 原则。
6. **最大的不确定性不是技术，而是生态**：只要有一个流行 mod 在 `FontRenderer` 子类里整体重写了叶子方法，compat 就必须退让。SmoothFont 用 `RenderCharReplacedChecker` + `disableFeatures` 解决这个问题，NFR 应照抄这个「检测 + 退让」的工程思路（不是代码）。

---

## 附录 A：NFR 关键源码索引

| 主题 | 位置 |
| --- | --- |
| 引擎选择 | `NFR:core/config/NeofontrenderConfig.java:284-298, 343-345`；默认值 `:1767, 1890`；归一化 `:2126-2150` |
| 字体加载/回退 | `NFR:core/font/FontManager.java:203-360` |
| 现有 FontRenderer 注入 | `NFR:mixin/MixinFontRenderer.java:65-241` |
| 覆盖判断/实例排除 | `NFR:mixin/MixinFontRenderer.java:257-266` |
| AWT 字形与度量 | `NFR:core/font/awt/providers/AwtTtfGlyphProvider.java:99-180, 556-651` |
| 现有多页图集 | `NFR:core/font/awt/FontTexture.java:21-200` |
| 路由与直通 | `NFR:api/text/route/TextRenderRouteApi.java:56-126`；`NFR:core/font/route/VanillaPassthroughTextRoute.java`；`VanillaCompatibilityTextRoute.java:17-19` |
| 纹理过滤 | `NFR:mixin/MixinTextureManager.java:21-43` |
| 设置界面引擎项 | `NFR:client/gui/component/business/NfrSettingsControls.java:140, 318-331` |
| AT 现状 | `src/main/resources/neofontrender_at.cfg:7-12, 38-44` |

## 附录 B：SmoothFont 关键源码索引

| 主题 | 位置 |
| --- | --- |
| ASM 入口/白名单 | `SF:asm/CorePlugin.java:24-30`；`asm/Transformer.java:70-96` |
| 方法改写分派 | `SF:asm/CustomAdapter.java:602-758, 817-994` |
| 实例 hook 字段 | `SF:asm/CustomAdapter.java:890`；`SF:FontRendererHook.java:120-142` |
| 叶子绘制 | `SF:FontRendererHook.java:261-465` |
| 页图集 | `SF:GlyphImage.java:110-198, 286-334`；`SF:FontTexture.java:87-217` |
| 宽度回填 | `SF:FontRendererHook.java:617-786` |
| 禁用/检测 | `SF:FontRendererHook.java:77, 507-510, 1111-1116, 1197-1203`；`SF:RenderCharReplacedChecker.java:16-30` |
| 首次生成 | `SF:FontRasterizer.java:168-267` |
| 纹理管理 | `SF:FontTextureManager.java:44-114` |

## 附录 C：原版 `FontRenderer` 语义索引

| 主题 | 位置 |
| --- | --- |
| 构造/资源加载 | `VANILLA:73-120` |
| ASCII 宽度表生成 | `VANILLA:122-185` |
| Unicode 宽度字节 | `VANILLA:187-204` |
| 空格/NBSP 短路 | `VANILLA:207-220` |
| ASCII 字形绘制 | `VANILLA:223-242` |
| Unicode 字形绘制 | `VANILLA:261-293` |
| 逐字符循环（格式码/粗体/阴影/`§k`） | `VANILLA:353-483` |
| 下划线/删除线 | `VANILLA:485-522` |
| 测量 | `VANILLA:573-651` |
| 裁剪/换行 | `VANILLA:654-733, 790-950` |

## 附录 D：SmoothFont 的「失效自证」机制详解（`RenderCharReplacedChecker` + `disableFeatures`）

> 这是 SmoothFont 最值得 NFR 借鉴、也最容易被误解的一段：它不是「启动时检测一次」，而是「在真实绘制中观察自己有没有被调用，一旦证明自己没被调用，就把自己关掉并还原原版状态」。下面按「检测 → 处置 → 降级阶梯 → 局限」拆开。

### D.1 它要防的是什么

SmoothFont 是 ASM 整段替换 `renderDefaultChar` / `renderUnicodeChar` 的方法体。以下情况会让它的注入代码「看起来装了、实际上没跑」：

| 情况 | 结果 |
| --- | --- |
| 子类 override `protected renderDefaultChar` / `renderUnicodeChar` 且不调 `super` | 父类里的 ASM 注入永远不执行（Tinkers `CustomFontRenderer`、IndustrialWires `RawModelFontRenderer` 这类） |
| 另一个 coremod 在 SmoothFont 之后又整段替换了同名方法 | SmoothFont 的入口代码被覆盖或提前 return |
| 别的 mod 直接替换 `drawString` / `renderString` / `renderStringAtPos` | 连遍历循环都不是原版的了 |
| OptiFine 提供了自己的宽度/绘制实现 | 宽度和字形可能来自两套系统 |

这类冲突无法在构造期或类加载期判断，因为「谁会覆盖谁」取决于加载顺序和运行时行为。SmoothFont 的做法是：**用「文本有宽度，但我的叶子方法从没被调用」这个可观测矛盾来反证自己失效**。

### D.2 检测：`RenderCharReplacedChecker`

源码只有 32 行（`SF:RenderCharReplacedChecker.java:11-31`）：

```java
public class RenderCharReplacedChecker {
    public boolean renderDefaultCharWorked = false;   // ASCII 叶子是否被调用过
    public boolean renderUnicodeCharWorked = false;   // Unicode 叶子是否被调用过
    private int prevTextLength = 0;                   // 上一条非空文本的宽度

    public boolean isReplaced(FontRenderer renderer, String text) {
        if (this.prevTextLength > 0) {
            return !this.renderDefaultCharWorked && !this.renderUnicodeCharWorked;
        }
        String chars = text.replace("\u00a0", "").replace(" ", "");
        int textLen = renderer.func_78256_a(chars);   // getStringWidth
        if (textLen > 0) this.prevTextLength = textLen;
        return false;
    }

    public boolean needToCheck() {
        return !this.renderDefaultCharWorked && !this.renderUnicodeCharWorked;
    }
}
```

三个关键点：

1. **`Worked` 标志由叶子 hook 自己置位**：`renderDefaultCharHook` 第一行置 `renderDefaultCharWorked = true`（`SF:FontRendererHook.java:264`），`renderUnicodeCharHook` 第一行置 `renderUnicodeCharWorked = true`（`:338`）。也就是说，只有 ASM 注入真的执行了，标志才会亮。
2. **检查点在 `renderStringAtPos` 入口**：`renderStringAtPosEnterHook` 里 `needToCheck() && isReplaced(renderer, text)` 成立就 `disableFeatures("renderChar methods might be replaced.")`（`:507-510`）。
3. **两阶段判定**：
   - 第一次进入 `renderStringAtPos`：`prevTextLength == 0`，先把空格/NBSP 去掉，用 `getStringWidth` 量一下；宽度 > 0 就记下 `prevTextLength`，返回 `false`（这一趟还不判）。
   - 下一次进入 `renderStringAtPos`（可能是同一次带阴影绘制的第二趟，也可能是下一条字符串）：`prevTextLength > 0`，如果两个叶子标志仍然都是 `false`，返回 `true` → 判定被替换。

为什么这么绕：

- **为什么要去空格**：原版 `renderChar` 对空格/NBSP 直接返回 4.0（`VANILLA:207-213`），根本不进叶子方法。若不去掉，任何含空格的文本都会让 `getStringWidth > 0`，从而在「只画了空格」时误判。
- **为什么要用宽度而不是长度**：空串、纯格式码（`§`）的宽度为 0；用宽度可以过滤掉这些「不会产生字形」的文本，避免误判。
- **为什么第一次不判**：`renderStringAtPos` 的入口在逐字符循环之前，此时还不知道这一趟文本会不会走到叶子；必须等「上一次确实有宽度」这个事实成立，再在下一次入口时检查「上一趟期间叶子到底有没有被调用」。等价于给第一次遍历一个观察窗口。
- **为什么只需要一次观察**：一旦任一叶子被调用过，`needToCheck()` 永久为 false，检测成本降到两个 boolean 判断。

### D.3 处置：`disableFeatures`

判定成立后调用（`SF:FontRendererHook.java:1111-1116`）：

```java
private void disableFeatures(String reason) {
    Logger.info("Disabled smoothfont functions.(reason:" + reason + "):" + fontRenderer);
    this.disableFeatures = true;
    this.reasonForDisable = reason;
    this.reloadResources();      // 关键：把改过的宽度数组还原
}
```

`disableFeatures` 是个**逐实例**的 boolean 字段（`:77`，默认 `true`，`runMode == 0` 时才置 false）。它的作用不是「卸载 ASM」，而是让所有注入点在运行时变成直通：

- `renderDefaultChar` 的注入（`SF:asm/CustomAdapter.java:638-657`）：入口先读 `fontRendererHook.disableFeatures`，为 true 就跳到方法体原位置 → 原版 ASCII 绘制照常执行。
- `renderUnicodeChar` 的注入（`:608-629`）：同样的 guard。
- `renderChar` 的注入（`:671-696`）：先判 `enableHookRenderChar`，再判 `disableFeatures`，任一不满足就走原版。
- 其它 hook（`renderStringAtPos` enter/exit、宽度/裁剪类）入口也有 `disableFeatures` 检查；`drawString` 的包装本身仍会被调用，但它只是把工作转交给原版 `renderString`，不再改变语义。

这里有一个容易忽略但很危险的细节：**关掉功能必须把已经写进 `charWidth[]` / `glyphWidth[]` 的值还原**，否则会出现「原版字形 + TTF 宽度」的错位。SmoothFont 用 `reloadResources()` 做这件事（`:1085-1109`）：

- 如果这个 `FontRenderer` 自己注册在资源重载监听器里，就调它的 `onResourceManagerReload`；否则直接调 `readFontTexture()` / `readGlyphSizes()`（SRG：`func_111272_d` / `func_98306_d`）。
- 这两个方法的出口 hook 会先保存「原版值」，再判断是否要 restore：
  - `readFontTextureExitHook`（`:617-667`）：`mcCharWidth = fontRenderer.charWidth` → `rasterizer.saveCharWidthOrig(...)` → 若 `disableFeatures` 直接 return（不 restore）→ 数组保持原版。
  - `readGlyphSizesExitHook`（`:669-715`）：同样先 `saveGlyphWidthOrig(...)`，disable 时 return。
- `saveCharWidthOrig` / `saveGlyphWidthOrig` 只在第一次（字段为 null）时拷贝（`SF:FontRasterizer.java:283-306`），所以保存的是**初始原版值**，不会被 SmoothFont 自己的值污染。
- 重新启用时（`updateRunMode` → `enableAllFeatures`，`:1133-1166`）：把 `disableFeatures` 置回 false，再触发一次纹理/资源重载；出口 hook 这次会走 `restoreCharWidth` / `restoreGlyphWidth`（`:326-378`），把 SmoothFont 的宽度写回去。

另外还有一个「不再参与」的变体：`removeFontRendererHook()`（`:1292-1296`）把实例从弱引用列表里删掉，但**不调用 `reloadResources()`**。它只用于初始化阶段的黑名单（`SplashProgress$SplashFontRenderer`、`SimpleModelFontRenderer`、`unaffectedClasses`、`ascii_sga.png`，`:138-162`），此时 exit hook 因 `disableFeatures` 为 true 还没把 SmoothFont 宽度写进数组，所以安全；如果在运行期调用，就会留下「半改」状态——这是这个机制的一个边界条件。

### D.4 它其实是一条「降级阶梯」

`RenderCharReplacedChecker` 只覆盖「两个叶子都没被调用」这一种失效。SmoothFont 还有几层互补的检测，按观察对象不同分工：

| 现象 | 检测点 | 处置 | 代码 |
| --- | --- | --- | --- |
| 叶子方法没被调用 | `renderStringAtPos` 入口 + 宽度>0 | `disableFeatures` | `FontRendererHook.java:507-510` |
| `renderString` 被替换 | `drawStringHook` 后检查 `renderStringWorked` | `renderStringInoperative = true`，`drawString` 自己负责阴影双趟 | `:467-499` |
| `renderStringAtPos` 被替换 | `renderStringExitHook` 检查 `renderStringAtPosWorked` | `renderStringAtPosInoperative = true`，enter/exit 改由 `renderStringHook/ExitHook` 调用 | `:823-842` |
| `renderChar` 被替换（空格宽度） | `renderStringExitHook` 检查 `renderCharWorked` | `immutableSpcWidth = true`，空格固定 4.0 | `:838-841`、`:1260-1290` |
| 第三方 shader 已绑定 | `FontShader.prepareShader` 检测 `prevShaderProg != 0` | `extShaderWorking = true`，改用 ABGR、跳过 texenv 改写 | `FontShader.java:245-253`、`FontRendererHook.java:1072-1075` |
| 特定类/资源 | 构造后 `initAfterConfigLoaded` | `removeFontRendererHook()` | `:138-162` |
| OptiFine 存在且未开 OS 字体 | `updateHookFlags` | 宽度/裁剪类 hook 让位给 OptiFine | `:1197-1203` |
| 特定渲染器需要不同精度 | 类名单 `highPrecisionClasses` / `vanillaPrecisionClasses` | `precisionMode = 0/2` | `:163-178` |

所以准确的说法不是「checker + disable 解决了一切」，而是：**checker 负责最核心的「叶子被换掉」；disableFeatures 是统一的止损开关；inoperative 系列是更细的逐能力降级；黑名单是已知冲突的静态规避。**

### D.5 这套机制的局限与坑

1. **只检测「两个叶子都没调用」**：`needToCheck()` 要求 `renderDefaultCharWorked == false && renderUnicodeCharWorked == false`。如果某个 mod 只 override 了 `renderDefaultChar`（ASCII 路径），而 Unicode 路径仍走 SmoothFont，那么 `renderUnicodeCharWorked` 会变 true，检测永远不会触发——ASCII 文本继续被绕过，且没有任何日志。
2. **判定窗口是「上一次有宽度的遍历」**：判定发生在下一次进入 `renderStringAtPos`——通常是对同一条带阴影文本的第二趟，或下一条文本；如果首条文本宽度为 0（空串、纯格式码），`prevTextLength` 不会置位，检测继续推迟；如果首条文本恰好只画空格，也会被去空格逻辑过滤掉。
3. **误判是可能的**：只要出现「`getStringWidth > 0`，但这条文本没有经过任何叶子方法」——例如别的 mod 在 `drawString` 层就拦截并自己画、或文本全部由内联对象组成——就会被判定为「叶子被替换」并禁用。SmoothFont 用「去空格 + 宽度 > 0 + 两叶子都未调用」把概率压低，但不能根除。
4. **禁用是终态**：`disableFeatures` 一旦置位，只有 `updateRunMode()`（切换 runMode / 配置重载）才会通过 `enableAllFeatures` 重新打开；不会自动重试、不会随时间恢复。
5. **实例管理是弱引用 + 反编译缺陷**：`FontRendererHookList` 用 `WeakReference`（`SF:FontRendererHookList.java:19, 44-47`），而 `getFontRendererHook(FontRenderer)` 在反编译代码里忽略了入参、固定返回主渲染器的 hook（`:92-101`）。`GuiCommon.java:61` 传入任意 renderer 也只能拿回主渲染器的 hook——说明这套机制在「多 FontRenderer 实例」场景下并不严谨；NFR 应改用 `@Unique` 字段或 `WeakHashMap<FontRenderer, State>`。
6. **不还原就禁用 = 错位**：`removeFontRendererHook()` 不调 `reloadResources()`（见 D.3），运行期调用会留下 TTF 宽度配原版字形的状态。
7. **不区分「被替换」和「被禁用」**：`disableFeatures` 也用于 runMode=1/2、异常、黑名单，原因只记在 `reasonForDisable` 字符串里；排障时要去看日志。

### D.6 对 NFR 的映射：哪些照抄，哪些要改

| SmoothFont | NFR compat 的对应做法 |
| --- | --- |
| ASM 注入父类方法 + 每个 FontRenderer 一个 hook 字段 | Mixin `@Inject` 父类 `renderDefaultChar` / `renderUnicodeChar`；用 `@Unique` 字段记录每实例状态 |
| `renderDefaultCharWorked` / `renderUnicodeCharWorked` 置位 | 两个叶子 hook 各自 `nfr$leafAscii++` / `nfr$leafUnicode++` |
| `renderStringAtPos` 入口检查「宽度>0 但叶子没调用」 | 在 `renderStringAtPos` HEAD（compat 下不 cancel）做同样的观察；结合「本条文本是否含 covered 字符」降低误判 |
| `disableFeatures(reason)` + `reloadResources()` | 逐实例 `compatDisabled = true` + **还原宽度表**（重跑 `readFontTexture`/`readGlyphSizes`，或恢复 apply 前的快照） |
| `enableAllFeatures()` + 纹理重载 | 字体 reload / 配置变更时重置实例状态并重新 apply |
| 全局 `disableAllFeatures` | 不做全局：NFR 的 compat 只影响 compat 引擎，禁用某个实例即可 |
| 黑名单 `unaffectedClasses` | 复用思路，提供 `compat.unaffectedClasses`，默认含已知冲突渲染器 |
| 反编译可见的实例列表缺陷 | 用 `WeakHashMap<FontRenderer, State>` 或 `@Unique` 字段，不维护全局列表 |

给 NFR 的两条改进建议：

1. **不要照搬「下一次遍历才判」的启发式**。改成「观察窗口」：每实例记录 `observedStrings`、`observedCoveredGlyphs`、`leafCalls`；当「含 covered 字符的字符串 ≥ N 条（如 3 条）且 leafCalls == 0」时判定失效；窗口结束仍未判定则标记 `trusted`，不再检查。这样既避免首帧误判，也能覆盖「首条是空串」的情况。
2. **禁用时务必还原数组**。NFR 的 `charWidth`/`glyphWidth` 是原版测量代码的数据源；只把叶子 hook 关掉而不还原，会让原版位图字形配上 TTF 宽度，出现「字画得对、位置全错」的难查 bug。最稳妥是 apply 前保存原版快照，禁用时写回；退而求其次是重跑 `readFontTexture`/`readGlyphSizes`（Mixin 可以 `@Shadow` 调用这两个私有方法）。

一句话总结：`RenderCharReplacedChecker` 是「用可观测矛盾证明自己没被调用」，`disableFeatures` 是「证明后立刻停手并把状态还原」。它的价值不在代码量，而在**承认第三方生态不可控，并为此设计了一条可检测、可止损、可恢复的退路**——这正是 NFR compat 模式最该继承的工程思路。
