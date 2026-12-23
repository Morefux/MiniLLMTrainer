# MiniLLMTrainer

一个用 **纯 Kotlin / FloatArray** 手写的轻量本地 GPT（nanoGPT 风格）训练与对话 Android 应用。引擎不依赖任何原生深度学习框架或第三方模型库，可在手机端本地完成小模型训练、持久化与对话。

> 当前版本：v5.4（versionCode 39）

## 功能特性

### 本地训练
- 选择本地文本语料，配置训练步数、Batch、学习率，可开关通顺度奖惩。
- 支持后台训练：切到后台或返回桌面训练不中断，首页圆环实时同步进度、loss 与剩余时间估算。
- 模型持久化导出；训练期带全局梯度裁剪与权重自动清洗，深层模型不易出现 NaN 发散。

### 本地对话
- 新建空白模型可设置 **思维发散 0–100**：越低越贴近原文续写，越高越发散；0 为贪心续写，默认 50 保持旧版风格。
- 发散参数随 `.mllm` 模型保存，作用于普通回答、井号续写、深度思考与内部推理；旧模型自动使用 50。
- 流式打字机输出，中途可暂停；发送 `#` 可接着上一段结尾续写。
- 温度采样 + 重复惩罚；支持 Markdown **加粗** 渲染，长回复可正常分段。
- 联网、思考等开关按模型独立持久化。
- 长按消息出小删除胶囊 → 多选 → 底栏批量删除；记录以软删除方式保留，界面逐条粒子飘散。

### 本地知识库
- 训练时把语料切成句子，按字符与相邻字（bigram）重叠度检索，直接返回通顺原文，不依赖模型概率；空白 / 未训练模型也能使用。
- 知识库随模型保存在同名 `.kb` sidecar 文件中。

### 联网与深度思考
- 本地启发式路由按关键词判断本次是否需要联网、是否需要深度思考。
- 联网搜索会逐个抓取链接正文、对相似内容去重，来源展示为可点击链接栏。

### 数学能力（确定性求解，不依赖神经网络）
- **表达式求值**：四则运算、括号嵌套、小数、一元正负号、幂 `^`、取模 `%`，兼容全角符号与中文 `× ÷`。
- **方程求解**：一元一次、二元一次（精确分数解）、分式方程（数值求根 + 增根检查）。
- **LaTeX**：解析 `\frac` 等命令与上下标，输出 LaTeX 并在对话框内渲染。

### 主题与界面
三套内置皮肤，配合独立深色开关，全部在运行期着色，无需重启：

| 主题 | 视觉 | 特效 |
| --- | --- | --- |
| 默认 | 白到淡蓝渐变、蓝紫顶栏、白色卡片 | 无 |
| 液态玻璃 | 半透明磨砂卡、斜向高光、天蓝渐变 | 无 |
| 灵动光效 | 深蓝夜空底、紫靛顶栏、蓝紫描边卡 | 粒子飘散、按压光斑、丝滑进度环 |

- 主题页每套皮肤带一张 Canvas 实时绘制的迷你预览图（底色 / 顶栏 / 气泡 / 强调色），先看效果再应用。
- 按压光斑只在灵动光效下出现，半径 36dp，三层绘制：外圈柔光 + 中心白光 + 细光环。
- 粒子覆盖层挂在 ContentFrameLayout 上，不参与页面排版；删除消息、删除模型、清除数据时按各自方向飘散。
- 顶栏统一走主题渐变、底角圆角，状态栏取渐变顶端色；系统栏图标按深浅自动切换黑白。

### 其它
- 对接 GitHub 在线检查更新、下载安装、版本更新日志与全屏帮助文档；支持导出对话记录。

## 引擎结构

`Transformer` 为 nanoGPT 风格的因果语言模型：

```
token + position embedding
  → N × [ LayerNorm → 因果多头注意力 → 残差
          → LayerNorm → GELU MLP(4×) → 残差 ]
  → 最终 LayerNorm → 与 embedding 权重共享的输出头
```

- 分词器：字符级（`CharTokenizer`），语料中出现的每个不同字符对应一个 token。
- 优化器：AdamW（解耦权重衰减），支持学习率 warmup + 余弦退火。
- 配置项：层数 `nLayer`、隐藏维度 `nEmbd`、注意力头数 `nHead`、上下文长度 `blockSize`、思维发散 `divergence`（0–100，默认 50）。

## 模型文件格式

`.mllm` 为小端二进制，结构如下：

```
magic "MINILLM1" | ModelConfig | CharTokenizer | 按参数顺序排列的 float32 权重
  | 可选尾部扩展 "MDIV" + int32 思维发散值(0–100)
```

- 不含 Adam 动量等训练状态；导出的权重可直接推理，也可继续训练。
- 发散扩展追加在权重之后：旧版 App 会忽略尾部，新版读取旧模型时默认使用 50，双向兼容。
- 同名 `.meta` 文件保存模型元信息（是否已训练、能力开关、最终 loss 等）。
- 同名 `.kb` 文件保存本地知识库句子。

## 目录结构

```
app/src/main/java/com/minillm/trainer/
├── SplashActivity / HomeActivity / TrainActivity / ChatActivity   # 页面
├── SettingsActivity / ThemeActivity                                # 设置与主题
├── ChangelogActivity / HelpActivity                                # 日志与帮助
├── TrainingManager / TrainingService                               # 后台训练调度
├── ThemeManager / ThemeSkin                                        # 主题配色与材质
├── GlowOverlayView / ParticleOverlayView / NeonProgressView        # 光斑、粒子、进度环
├── NeonGlow / ThemePreviewView                                     # 弹窗光斑、主题预览绘制
├── ChatAdapter / ModelAdapter                                      # 对话与模型列表
├── BrainRouter / Keywords.kt                                       # 本地意图路由
├── WebSearch.kt                                                    # 联网搜索与正文抓取
├── KnowledgeBase.kt                                                # 本地知识库检索
├── MathCalculator / EquationSolver / Frac / NumericEval            # 数学求值与方程
├── Latex.kt / Markdown.kt                                          # LaTeX 解析与 Markdown 渲染
└── engine/                                                         # 模型引擎
    ├── Transformer.kt / ModelConfig.kt / AdamW.kt
    ├── Tokenizer.kt / ModelFile.kt / ModelMeta.kt / ModelRepository.kt
app/src/test/java/com/minillm/trainer/engine/                       # JVM 训练与基准测试
```

## 构建与测试

环境要求：

- Android SDK 33（compileSdk / targetSdk 33，minSdk 28）
- JDK 8+
- Gradle 7.6.2

常用命令（在工程根目录）：

```bash
# 打包 Debug APK
gradle assembleDebug

# 运行单元 / 训练测试（离线、单类过滤示例）
gradle testDebugUnitTest --offline --no-daemon \
  --tests "com.minillm.trainer.engine.TrainEssay4Test"
```

## 技术栈

- Kotlin、ViewBinding、Coroutines
- AndroidX Core / AppCompat / Material
- JUnit 4（JVM 侧训练与基准测试）

## 说明

模型权重与训练语料不随源码仓库分发；发布的 APK 见 GitHub Releases。本项目用于本地小模型训练与移动端推理的学习与实践。