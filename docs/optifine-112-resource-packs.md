# OptiFine 1.12 系列资源包兼容调查

以官网下载的 1.12.2 HD U G5 为目标。核对 JAR 内 doc、类常量和 FontUtils 字节码。1.12 G5 做了目录和路径常量对照。两个样本均通过 ZIP CRC，未启动游戏。以下是独立实现的输入规范和设计，未验证逐像素一致性。样本只放在仓库外，构建与发布均无需引用它们。

| 样本 | SHA-256 |
|---|---|
| 1.12 G5 | abdd900845376ab609b0048080b6ec97f2c298308337b23fe50f1ca335f88bea |
| 1.12.2 G5 | 3b0006797771feb97f2d0d2908ae7c9a78cefb2e730af1c2e85d08a839ba271e |

## 资源入口

默认相对 assets/minecraft/。两个目录同时存在。不能统一改前缀。表中位置是已找到的入口，未排除别名。

| 入口 | 需要重写的行为 | 核查线索 |
|---|---|---|
| mcpatcher/font/ | ascii 和 ascii_sga 的 PNG 及同名 properties。width.0 到 width.255 支持小数，文档范围 0–8，空格为 32，blend 控制混合。文档未承诺 Unicode 页支持 | hd_fonts.txt、FontUtils |
| mcpatcher/ctm/ | 按方块、元数据、贴图、面、生物群系、高度和名称匹配。支持 ctm、ctm_compact、horizontal、vertical、两种先后组合、top、fixed、random、repeat、overlay 及 overlay_ctm/random/repeat/fixed。处理内缝、权重、着色、图层和跳过贴片 | ctm.properties、ConnectedProperties |
| mcpatcher/cit/ 和 mcpatcher/cit.properties | 物品贴图及模型、附魔光效、盔甲、鞘翅。按物品、损伤和掩码、数量、附魔及等级、手别、NBT 匹配。需覆盖药水目录约定 | cit_single.properties、CustomItems |
| mcpatcher/anim/ | 从帧带更新目标纹理矩形，处理帧顺序和时长。与原版 png.mcmeta 动画分开 | custom_animations.txt、TextureAnimations |
| mcpatcher/color.properties 和 mcpatcher/colormap/ | 方块调色板、群系采样、粒子、水、雾、天空、染料、文字色码、经验条及告示牌颜色 | color.properties、colormap.properties、CustomColors |
| mcpatcher/lightmap/world<ID>.png | 分维度光照表，雨天和雷暴可用 _rain 和 _thunder 变体 | custom_lightmaps.txt |
| mcpatcher/sky/world<ID>/sky<N>.properties | 多层天空盒，时段渐变、混合、旋转、天气、群系及高度 | sky.properties、CustomSky |
| optifine/random/ 和 mcpatcher/mob/ | 编号变体及加权规则，出生环境、血量、名称、职业、项圈、幼体、月相、时段、天气。关联眼睛和覆盖层 | random_entities.properties、RandomEntityRule |
| optifine/emissive.properties | suffix.emissive 指定配套发光贴图后缀，需区分全亮绘制和照亮周边 | EmissiveTextures |
| optifine/natural.properties | 按贴图配置旋转和翻转，位置选择需稳定 | NaturalTextures |
| optifine/bettergrass.properties | 草地、菌丝、灰化土及积雪侧面的替换和贴图配置 | BetterGrass |
| optifine/block.properties | 按方块指定 solid、cutout、cutout_mipped、translucent 层 | CustomBlockLayers |
| optifine/gui/container/ | 容器背景替换，按名称、地点、箱子类型、信标等级、村民职业及颜色等筛选 | custom_guis.properties |
| optifine/gui/loading/ | 按维度选背景，控制缩放和居中 | loading.properties、CustomLoadingScreens |
| optifine/gui/background* 和 textures/gui/title/background/ | 标题全景图分组、权重、模糊和渐变叠色 | background.properties、CustomPanorama |
| optifine/cem/ | jem 模型、jpm 部件、层级变换、贴图、动画表达式，需逐种实体适配 | cem_model.txt、cem_part.txt、cem_animation.txt |
| assets/<mod_id>/optifine/dynamic_lights.properties | 模组命名空间的实体及物品光级配置。普通外置包能否覆盖需单测 | dynamic_lights.properties |

另见 optifine/lang/ 的 OptiFine 界面翻译。光影包 shaders/ 的程序、选项和材质映射应单独核对 ACT 的 Iris 兼容范围。原版资源替换和 mcmeta 继续交给 Minecraft。

## ACT 主线覆盖情况

核查 Q-Engineering-Source/Actinium main 111f317c456391b68fe2b5241434ac2219c8ad56。上表描述目标行为。下面记录源码入口，尚未证明 G5 全部选项等价。NFR 开发目录的 Actinium-alpha-0.0.3-b035826.jar 未发现 ResourcePackIndex 等关键类，不能用它验证主线能力。

| 功能 | ACT 已有入口 | 需要验证的边界 |
|---|---|---|
| 资源发现、优先级和重载 | Actinium.onConstruct、ResourcePackIndex、ResourcePackReload | 两包同名覆盖、失败重载回退 |
| CTM、自然纹理、草地、图层 | TerrainPackRules、TerrainCtmModule、CtmRuleTypes | compact 内角、overlay 与透明层组合、跨区块刷新 |
| CIT、发光 | ResourcePackItemFeatures、CitConditions、ResourcePackEntities | NBT、手别、盔甲、鞘翅与附魔叠加 |
| 随机实体、CEM | RandomTextureRules、ResourcePackModels、CemPack | 每种模型部件、表达式和附加层分别对照 |
| 颜色、天空、光照、动态光源 | ResourcePackColors、ResourcePackSky、PackLightDefinitions | 天气切换、跨维度、模组域优先级 |
| 动画、HD 字体 | ResourcePackHd、HdTextureAnimation、MixinHdFontRenderer | NFR 接管测量与绘制后的字形和宽度 |
| 容器、加载屏、全景图 | ResourcePackGuis、ResourcePackLoadingScreens、ResourcePackPanorama | UF 自绘组件与原版纹理绑定的区别 |

## 子模组的两个接入点

### NFR 字形

ACT 的 NeoFontRenderCompat 已注册运行时色板。尚未找到通过同一接口向 NFR 提供 HD 字形的实现。先探测现有 Mixin 在 NFR 开启时是否已生效，避免重复加宽。由 ACT 解析字体，适配器读取 ResourcePackHd 的 hasFont、fontTexture、fontWidth、fontBoldOffset 和 fontBlend。用原始字体路径区分 ascii 与 ascii_sga，用 VanillaAsciiSheet 查槽位。NFR 测量、换行、光标与绘制共享同一份浮点进位，最终输出时才取整。没有覆盖的字体继续使用原有字体链。只在成功重载后切换快照并失效布局和图集缓存。

### ModularUI UF 容器皮肤

对照 external/ModularUI 08ad2419。G5 的 container 规则定义纹理映射和条件，没有槽位布局。ACT 的 ContainerGui 定义 14 类容器。ResourcePackGuis.select 依赖当前 GuiContainer、玩家、世界与交互来源。不能在资源重载时缓存最终命中结果。

1. 保留 ACT 的 ContainerRule 和 ContainerPack 解析与排序。给 ACT 增加只读映射枚举和显式上下文选择接口，供 UF 自绘界面使用。当前 select(original) 可用于原版容器。不要从外部访问包私有类型。
2. 重载时按资源代次、原图、目标图及模板编译 UF 皮肤。普通换图用 UITexture 保存原始 UV，保留 optifine 路径。需要布局的界面用内置可信模板经 MuiDocumentCompiler.compileDetached 生成 MuiElement。缓存不可变模板，每个窗口独立实例化，资源包只提供纹理数据。
3. 开窗时按 ACT 的交互来源和实时条件选皮肤。先覆盖单箱与双箱，分别绘制上部行区与下部玩家背包，保留原始裁片。熔炉燃烧和进度条沿用实时裁剪。UF 只接管已覆盖的背景绘制，保留原窗口、槽位、点击、拖动、同步和 JEI。避免 ACT 的 MixinContainerTextures 对已替换贴图二次选择。
4. 无 UF、无可用模板或编译失败时沿用 ACT 自带换图。窗口打开时重载需重新匹配，关闭时释放实例。加载屏和全景继续由 ACT 处理。先对比命名箱子、普通箱子、双箱、熔炉和无规则界面，再扩大覆盖。

## 验收

- 同一自制包分别在隔离的 G5 客户端和 ACT + NFR 客户端取图。记录设置、维度、时间、坐标和包顺序。Cleanroom 与 Outlands 分开记录。
- 字体测 A 的小数字宽、空格、非 ASCII 槽、附魔台、混合中文、换行及光标。对比实际像素边界、累计前进量和重载前后结果。
- 方块测六面、跨区块边界、内角、透明层、叠层、动画可见性和拆除邻块后的刷新。物品覆盖两个手位、背包、掉落和盔甲。
- 交换两个包的优先级、移除上层包、引入缺图及坏规则，再连续重载。记录 G5 的回退和排序，尤其是同权重规则、资源跨包引用及仅提供字宽文件的情况。
