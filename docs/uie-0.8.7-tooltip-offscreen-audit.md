# UIE 0.8.7 tooltip 整体越界核查

核查日期：2026-11-17。目标版本：`uie/0.8.7`（`f8254ac`）。

用户确认文字、背景、边框整体偏移，HEI 版本为 **4.36.1**；换电脑也不容易复现。最新澄清：鼠标移动和停止时都一样，应该向左渲染时仍向右，从未看到向左翻转。因此当前主问题是**右边缘左右选边失效**，不再以“向上飞升”或持续漂移作为已知症状。没有异常设备的运行日志、完整模组清单或复现环境，因此以下分别标明代码事实与触发条件，不能把兼容风险当成已经确认的截图根因。

HEI 4.36.1 已按官方发布标签对应提交 `e110d8b45e7a847a09d9e62fd86659baa17d82d2` 重新核查，不再只依据本机缓存的 4.35.1。

## 后续截图与物品相关性（更新）

**最新补充（23:17 标注图之后）**：用户转述红框内物品正常，其余位置的物品均异常；并进一步确认正常项也有大型模型预览。因此，先前“只有一个物品异常”的观察不能作为当前完整范围，也不能再用“正常项没有预览、异常项有预览”来解释。红框只是当前页面上的正常物品分布，尚不能单凭这张静态分布判定固定坐标触发；用户此前已反馈异常与位置无关。

用户进一步确认：同一列其他物品正常向左，仅部分物品异常；异常与物品所处位置无关。最初物品可能是 Actually Additions 的焦黑石英，但身份没有确认。随后提供另一张异常截图，能看到带青色装饰框的大型方块模型预览，右侧内容被屏幕边缘截断。不能仅凭材质确定注册 ID，也不能据此认定两个物品一定经过完全相同的调用链。

这排除了“只有一个固定槽位/列异常”作为现象描述，也降低了 AA 专属代码作为统一解释的优先级；并不自动排除坐标空间或屏幕宽度错误。新的重点是按物品内容、预览配置或兼容条件选择的渲染路径。

对 AA 上游 `1.12.2` 分支的材料焦黑石英检查：`ItemMisc` 的 `QUARTZ` 枚举项为 EPIC，没有在该物品类找到专属 tooltip 定位或自定义字体。普通材料也不属于 UIE 默认“工具与武器”预览范围。该结论不涵盖未知版本的 AA 分支、整合包修改及其他模组的事件处理器；不能把“可能是焦黑石英”写成已确认物品。

### 针对新图重新检查预览宽度与状态

- `TooltipLayout.calculate`（总宽度合并位于第 171 行）在判断左右位置之前就收集并约束视觉节点，再把 `visualPlan.contentWidth(width)` 作为总宽度。`TooltipVisualPlan.contentWidth` 将侧边预览宽度与文本/附加块宽度相加。因此没有发现 UIE 普通路径“先按文字选边，之后才加预览宽度”的问题，不能把 HEI 特殊网格路径的确定缺陷套到这里。
- `TooltipVisualNodeLayout.Composition/Result` 保留测量后的布局快照，绘制时使用相同缩放；面板边界也使用布局的最终宽度。没有发现普通大型预览必然绕过横向限制的证据。
- 带文档节点时仍会进入 `TooltipDocumentRenderer`，原事件尺寸丢失是确定的代码事实。不过 HEI 普通物品提示本身同样使用全局 `ScaledResolution`，如果中间没有其他模组更改尺寸/坐标空间，重建尺寸不会产生差值。新图不能单独证明这个缺陷就是本次根因。
- 预览测量可能执行离屏绘制，结果按请求参数和模型身份缓存，最多 128 项；这种行为具有物品相关性，但“有缓存”不等于缓存错误。离屏渲染已有投影、模型视图、viewport 和 framebuffer 的恢复。尚未发现本次实际发生状态泄漏的证据。

最小有区分度的客户端验证（在异常机器、同一物品上逐项操作）：

1. 仅关闭“物品模型预览”（`tooltip.preview.item.enabled=false`）。若恢复，定位范围缩到内置预览参与的布局/文档/绘制链；不能直接判定 3D 模型本身有错。外部提供者仍可能贡献其他文档节点。
2. 恢复物品预览，仅关闭“测量提示框模型旋转范围”（`tooltip.preview.measureBounds=false`）。若恢复，优先检查动态测量、尺寸变化以及离屏预览路径；这个开关同时改变测量与实际绘制路径，不能将结果唯一归因到缓存或 OpenGL。
3. 两项均不能改变异常时，继续记录原始事件、实际绘制矩阵和最终面板边界，而不是继续猜物品 ID、固定槽位或显卡型号。

这是针对新线索的静态核查与验证方案，未在异常设备复现，也未更改生产渲染代码。

### HEI 逐项绘制、tooltip 分派与背景绘制顺序复核

按 HEI 4.36.1 固定提交复核：

- `IngredientListBatchRenderer.renderImpl:550–594` 先绘制 3D 快速项，再绘制 2D 快速项和覆盖层，之后绘制慢速/自定义项与折叠组；这不是屏幕行列顺序。红框分布本身无法证明“某一格绘制后污染所有后续格”。
- 普通快速项 `ItemStackFastRenderer` 继承 `IngredientRenderer`，没有单独覆写 tooltip 分派；快速/慢速图标差异不会自动产生两套 tooltip 定位公式。
- `IngredientGrid.drawTooltips:176–199` 按折叠组和普通项分流；普通项 `IngredientRenderer.drawTooltip:117–129` 取 ingredient renderer 的字体、物品和文字后调用共同的 `TooltipRenderer.drawHoveringText`。展开组额外增加折叠提示文本，但仍走普通项入口。未发现根据所在行/列修改普通 tooltip 坐标的逻辑。
- `ItemStackRenderer.getFontRenderer:84–89` 允许物品返回自定义字体，否则使用全局字体。这是按物品变化的真实输入，但仅有文字测宽差异仍不足以解释同一正确坐标空间中整个背景越过最终边界限制。
- 所检查的 ModularUI JEI Mixin 只处理 exclusion 区域和拖拽时是否绘制 tooltip，没有在该入口改写 X/Y。

UIE 的阶段顺序：

```text
ModernTooltipRenderer.drawInternal
  -> ItemZoomOverlay.beforeTooltip
  -> TooltipLayout.calculate（其中可能测量预览模型）
  -> 稀有度/资源框匹配、RenderTooltipEvent.Color 回调
  -> 绘制整个 tooltip 背景与边框
  -> PostBackground 回调
  -> drawContent（此时才实际画侧边预览、标题图标、文字）
  -> PostText 回调
```

因此，对“整个背景连同内容错位”的解释必须覆盖背景绘制之前的状态。当前这一帧在 `drawContent` 中才发生的预览绘制变换，不能倒过来移动已经画出的背景。布局阶段的测量仍需单独检查：`PreviewBoundsMeasurement` 可以在背景之前调用模型解析、烘焙顶点测量或离屏探测。`PreviewModelBounds.baked:57` 调用第三方 `handlePerspective(NONE)` 时没有额外矩阵隔离，但 Forge 默认实现及 `PerspectiveMapWrapper` 本身只返回矩阵；没有证据表明本次物品的模型回调修改了当前 OpenGL 矩阵，不能把这个条件性入口直接认定为泄漏根因。

“正常项也有预览”之后，优先对照正常/异常项的：原事件输入、文档节点与预览类型、最终面板边界、模型测量分支，以及背景绘制前的矩阵/viewport。已有“F3 Tooltip 布局边界”（`embeddedContent.tooltipLayoutDebug`）可提供 `panel=left,top..right,bottom`、总尺寸和预览尺寸，需同时打开 F3；它还不足以单独提供完整矩阵和原始事件尺寸。对异常设备仅关闭 `tooltip.preview.measureBounds` 仍有区分度，但不能预先宣称一定有效。

## 最新澄清后的重点：右侧放不下却不向左翻转

### 普通 UIE tooltip

`TooltipLayout.calculate` 先把文字、标题图标/稀有度和视觉块宽度合成，再检查右侧边界：

```java
width = visualPlan.contentWidth(width);
// 超宽内容另行换行；其余内容：
if (x + width + rightPadding > event.getScreenWidth()) {
    x = event.getX() - cursorOffsetX - rightPadding - width;
}
// 最后再限制面板位置：
x = Math.max(leftPadding + extents.left, Math.min(x,
        event.getScreenWidth() - width - rightPadding - extents.right));
```

左侧公式是减去宽度，没有发现把减号写成加号的问题。正常数值、面板宽度可以容纳、布局和绘制坐标一致时，最终 X 限制也会阻止整个面板越出右边缘。代码没有“记住上次方向”的状态。

因此，如果普通物品提示整个背景和文字都留在右侧越界，优先核对：

1. `event.screenWidth` 是否比当前绘制空间的实际逻辑宽度大。
2. 文档路径重建的全局 `ScaledResolution` 是否与原事件不同。
3. 当前投影、模型视图、viewport 是否把正确的逻辑坐标额外放大/平移。
4. 此次是否实际绕过 UIE，交给其他 tooltip 渲染器处理。

数值示例（不是截图参数）：实际逻辑宽 260、鼠标 X=240、内容宽 100。使用正确屏幕宽，UIE 面板 X=130..240；如果传入的屏幕宽错误地变成 391，则面板 X=240..350，仍从鼠标右侧开始，超出真实边界。一次错误的屏幕尺寸即可同时让“向左翻转”和“最终 clamp”失效，无需持续漂移。

截图可能被裁剪或缩放，不能把图片文件宽度直接当成游戏 framebuffer 宽度。

### HEI 原生文字＋物品网格 tooltip：确认存在选边时机错误

4.36.1 `TooltipRenderer.java:118` 先按纯文字宽度选择左右：

```java
int tooltipX = mouseX + 12;
if (tooltipX + tooltipTextWidth + 4 > screenWidth) {
    tooltipX = mouseX - 16 - tooltipTextWidth;
}
```

随后在没有换行的分支（第 167 行）才加入物品网格宽度：

```java
renderer.moveSlotsToFit(screenWidth / 2);
tooltipTextWidth = Math.max(tooltipTextWidth, renderer.getWidth());
```

之后直到绘制背景，没有根据扩大的宽度重新计算 X，也没有最终横向 clamp。这条路径确实可以产生“文字单独能放在右边，但最终宽面板应该放左边却还在右边”的错误。

按源代码顺序计算：屏幕宽 260、鼠标 X=200、文字宽 30、网格宽 144。初次选边得到 X=212（文字右缘 246，可以容纳）；扩宽后面板右缘变成 360，越界 100。正确左侧位置应为 X=40。

固定源码：<https://github.com/CleanroomMC/HadEnoughItems/blob/e110d8b45e7a847a09d9e62fd86659baa17d82d2/src/main/java/mezz/jei/gui/TooltipRenderer.java#L118>。

适用范围仍严格限于**原生文字＋物品网格路径实际执行**。普通物品列表悬停走 `drawHoveringText`，不应直接套用；UIE 成功取消 Pre 时也不会继续执行这里。

## 结论

1. UIE 普通 tooltip 定位没有逐帧累加位置，也没有发现正常数值下把面板顶部推到屏幕上方的算法。它每次根据事件坐标重新布局，并最后限制边界。
2. UIE 文档渲染路径确实丢弃原事件的屏幕尺寸和最大宽度。如果调用方使用自定义 tooltip 坐标空间，这会造成布局和绘制不一致。
3. HEI 4.36.1 的特殊 tooltip 方法与 UIE 的 Mixin 目标签名不匹配；这是独立的兼容缺陷。4.35.1 本机字节码也存在同样的签名差异。
4. HEI 原生文字＋物品网格 tooltip 有确定的扩宽后不重新选边问题，以及超高内容顶部越界问题。前者符合最新描述的方向；后者仅作为独立发现保留，不能解释不向左翻转。两者只在该原生路径实际继续执行时适用，不能和“UIE 已取消 Pre 事件”的路径同时解释同一次绘制。
5. 没有找到可直接归因到此次故障的矩阵泄漏。整个 tooltip 缺少矩阵隔离是条件性风险；模型预览自身已有矩阵保护，不能笼统称为“预览没有恢复矩阵”。

核查时，`uie/0.8.7` 与当前 HEAD 在 UIE 的 `tooltips` 和 `mixin/compat` 两个源码目录没有差异。这个结论不代表整个项目或外部依赖版本相同。

## 1. 普通 UIE 路径的边界性质

位置：`addons/ui-enhancements/src/main/java/neofontrender/addons/tooltips/TooltipLayout.java:227`。

最终 Y 为：

```java
y = Math.max(topPadding + extents.top - visualTop,
        Math.min(y, screenHeight - visualBottom - bottomPadding - extents.bottom));
```

面板顶部为 `y + visualTop - topPadding`，所以在无整数溢出的前提下，必定不小于 `extents.top`。即使内容比屏幕高，也会优先保住顶部，内容可能从底部溢出，而不是把顶部移成负数。

对照该公式检查了 360 组屏幕高度、鼠标 Y、文字视觉上下界的组合，顶部限制无违反。这只是算术验证，不是游戏内复现，也不验证 OpenGL 的最终投影。实际输入坐标空间错误、矩阵变换和异常超大数值仍在此验证范围之外。

X 同样有最后一次边界限制；超宽的不可压缩内容可能从右边溢出，但不是把整个面板原点任意移到屏幕外。

配置中的鼠标偏移限制为 ±64，文字偏移限制为 ±12。普通偏移配置在边界限制之前使用，不能单独解释整个面板无约束地飞走。

## 2. 文档路径丢失调用方布局上下文

调用链：

```text
ModernTooltipHandler.onTooltip
  -> composeDocument
  -> document.nodes 非空
  -> NfrTooltipApi.render(document, event.x, event.y, font)
  -> TooltipDocumentRenderer.render
  -> new ScaledResolution(Minecraft.getMinecraft())
  -> new Pre(..., 全局宽度, 全局高度, -1, font)
```

位置：`ModernTooltipHandler.java:25`、`TooltipDocumentRenderer.java:50`。

原事件的 `screenWidth`、`screenHeight`、`maxWidth` 不会传下来。没有视觉节点的普通路径则保留它们，因此同一设备上可以出现“只有某些物品异常”。内置模型预览是产生视觉节点的来源之一。

若其他模组把 tooltip 放在独立缩放空间，沿用该空间的鼠标和矩阵，却换成全局屏幕尺寸，就会按错误的边界选择左右侧和上下位置。纯算例：物理宽 780、绘制倍率 3、实际逻辑宽 260，鼠标 X=250，内容宽 100。正确边界把面板放在物理 X=420..750；错误使用逻辑宽 520，则得到 X=750..1080。这不是对截图参数的反推，只说明机制能够产生右侧仅剩一条面板的现象。

只有全局分辨率与事件分辨率确实不同，该尺寸问题才会被触发。尚未确认异常客户端存在这样的调用方。

## 3. HEI 方法签名不匹配

位置：`addons/ui-enhancements/src/main/java/neofontrender/addons/mixin/compat/MixinHeiTooltipRenderer.java:22`。

UIE 匹配的是末尾为 `FontRenderer`、返回 `void` 或 `Rectangle` 的两个方法。

对本机 Gradle 缓存的 `jei-4.35.1-dev.jar` 执行 `javap -p -c`，实际特殊 tooltip 方法为：

```java
void drawHoveringTextAndItems(
    ItemStack stack, Minecraft minecraft, List<String> lines, List<?> itemLines,
    int mouseX, int mouseY, int maxTextWidth, FontRenderer font,
    Consumer<Rectangle> postLayoutHook);
```

用户确认版本后，对照 HEI **4.36.1** 固定提交的 `TooltipRenderer.java:84`，该签名未变，UIE 的两个旧目标仍不匹配：
<https://github.com/CleanroomMC/HadEnoughItems/blob/e110d8b45e7a847a09d9e62fd86659baa17d82d2/src/main/java/mezz/jei/gui/TooltipRenderer.java#L84>。

参数描述符不同，UIE 的两个目标均不匹配。`require = 0` 允许相关注入不命中。影响该方法的 begin/end 上下文、屏幕边界预留和背景替换。

在没有其他活动 HEI 上下文且 UIE 正常接管 Pre 的情况下，可能发生 UIE 取消原方法、原物品网格不再绘制；不能直接把签名缺口描述成必然导致整体位移。折叠组还有独立的 Mixin，不能把所有 HEI tooltip 当作一条路径。

## 4. HEI 原生超高 tooltip 的确定越界算法

已对照本机 HEI 4.35.1 字节码，以及 HEI **4.36.1** 固定提交的 `TooltipRenderer.drawHoveringTextAndItems`（第 191 行）：

```java
int tooltipY = mouseY - 12;
if (tooltipY < 4) {
    tooltipY = 4;
} else if (tooltipY + tooltipHeight + 4 > screenHeight) {
    tooltipY = screenHeight - tooltipHeight - 4;
}
```

底部修正后没有重新限制顶部。按此算法计算：

| 屏幕逻辑高度 | tooltip 高度 | 鼠标 Y | 最终 tooltip Y |
| --- | --- | --- | --- |
| 240 | 300 | 10 | 4 |
| 240 | 300 | 16 | -64 |
| 240 | 300 | 120 | -64 |

鼠标跨过阈值时还会从 4 跳到 -64。窗口大小、GUI 缩放、字体宽度引起的换行、物品网格行数都能改变触发条件，符合“某些环境出现、另一些环境无法复现”的性质。

适用条件：确实调用文字＋物品网格方法，并且 Pre 未被 UIE 或其他渲染器取消。普通 JEI 单物品文字 tooltip、折叠组预览不自动适用这个结论。截图本身不足以确定调用的是此方法。

4.36.1 固定提交参考：<https://github.com/CleanroomMC/HadEnoughItems/blob/e110d8b45e7a847a09d9e62fd86659baa17d82d2/src/main/java/mezz/jei/gui/TooltipRenderer.java#L191>。

### 与普通物品列表悬停的区别

4.36.1 的 `IngredientGrid.drawTooltips` 对普通物品调用 `IngredientRenderer.drawTooltip`，后者调用 `TooltipRenderer.drawHoveringText`，最终进入 Forge `GuiUtils`。**它没有经过上述 `drawHoveringTextAndItems` 算法。** 因此，如果截图显示的是普通物品列表悬停，就应降低“HEI 超高网格提示”及其 Mixin 签名缺口作为截图直接根因的优先级。

普通路径中的 `TooltipRenderer.drawHoveringText` 每次新建 `ScaledResolution`，并没有在此处缓存旧屏幕宽高。不能将窗口调整后的失效尺寸归因到这个方法的缓存。

## 5. 矩阵与 ModularUI 核查

- `ModernTooltipRenderer.CallerGlState` 保存属性、纹理和程序状态，未保存模型视图/投影矩阵。`glPushAttrib` 本身也不保存矩阵值。
- `ModernTooltipRenderer` 沿用进入时的矩阵；如果前面的处理器已经留下额外变换，逻辑边界限制无法保证最终屏幕边界。
- `PreviewRenderTarget.render` 实际保存矩阵模式、栈深度、视口和 framebuffer，并在 finally 中恢复；`ItemZoomOverlay` 也成对 push/pop 投影和模型视图矩阵。未找到它们正常执行时必然留下平移的证据。
- `TooltipHeaderLayout.drawIcon` 的入场缩放有 try/finally 和 push/pop；它只缩放图标，不逐帧修改整个面板位置。
- 所检查的 ModularUI `RichTooltip.injectRichTooltip` 使用默认 `GuiContext` 的鼠标坐标，传入的 x/y 只用于找物品区域。默认上下文在 GUI DrawScreen.Pre 更新，屏幕尺寸在 InitGui.Post 更新。这是自定义调用方坐标被替换的另一个条件性入口，但一般正常绘制时两者应当一致，尚未证明存在过期上下文。
- LegendaryTooltips 1.12.2 上游的 Pre 回调只缓存文本，不移动整个 tooltip。装饰边框不足以证明它是根因。

## 要把候选原因收敛成根因，需要的最小运行证据

换电脑难复现不等于已证明显卡驱动问题：尚未确认分辨率、GUI 缩放、配置、字体/资源包、模组组合和触发前操作完全一致。静态签名不匹配在相同版本下是确定的，它本身不足以解释“同一路径、同样输入却偶发”的行为。

另一个状态恢复风险是 `HeiTooltipCompat.PANELS`：折叠组 Mixin 在 HEAD 入栈、RETURN 出栈，异常退出不会执行 RETURN 注入；也没有逐帧或换界面清理。若渲染异常被更外层恢复并继续游戏，残留状态会使普通 `ModernTooltipHandler` 一直让出渲染权。代码能够确认异常路径缺少清理，但尚未找到本次发生过相应异常的证据，不应据此认定根因。HEI 4.36.1 特殊网格方法因签名不匹配不会通过该旧注入入栈，这一异常恢复风险仍需区分独立的折叠组入口。

同一次异常绘制记录：实际渲染路径、事件类、物品 ID、是否有视觉节点、原事件鼠标/屏幕尺寸/maxWidth、全局 ScaledResolution、`currentScreen.width/height`、framebuffer 尺寸、选边前宽度/最终宽度、最终面板边界、进入渲染与绘制背景前的模型视图/投影矩阵和 viewport。

- 数值面板边界已越界：查输入尺寸、原生 HEI 布局或异常内容尺寸。
- 数值在正确屏幕范围内而显示越界：查矩阵、viewport 或自定义 shader。
- 只有带视觉节点的分支异常且原事件与全局尺寸不同：优先修复布局上下文传递。

没有据此修改生产代码。未把任何一条候选风险作为已经复现的截图根因。
