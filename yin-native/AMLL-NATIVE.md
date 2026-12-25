# YinMusic 2.1.0 · AMLL 行为对标与原生接线

用户要求 2026-12-24 14:15：播放界面及歌词按 AMLL 重做。参考官方仓库：https://github.com/amll-dev/applemusic-like-lyrics 。本轮核对 HEAD `0349d693401ee6303c7733992669d0603a1a216f` 的实际接口与源码，不复制 AGPL-3.0 程序代码、shader、素材/测试歌词或音频；不改变原版项目许可，不引入其 DOM/React/Vue、WebView、Qt、Flutter、Rhine 或外部播放/歌词库。原生项目原 Logo、2.0.9 封面静止尺寸、玻璃外轮廓和色场约束保留。

## 参考与实现路线

- 官方 [README](https://github.com/amll-dev/applemusic-like-lyrics/blob/0349d693401ee6303c7733992669d0603a1a216f/README.md)：核心提供歌词及动态流体背景；完整桌面客户端和网页播放器另属生态。本项目重做现有 Android 播放页面，不移植整个桌面客户端或 WebSocket 协议。
- 官方 core `packages/core/src/bg-render/index.ts`、mesh-renderer 的颜色预处理/控制点/UV，pixi-renderer 交错旋转和缩放：封面色彩的空间分布经低频变形而形成流动，不是仅取三个平均色。原生独立的逆向二维流场、实时选择的 32×32 真实封面小样、周期配对缓存、歌词阅读模式的亮度及色度约束；同色板不同排列实际产生不同场。
- 官方 core `lyric-player/base` 中 layout/focus/timeline/spring/scroll、`dom/lyric-line.ts`、line-brightness/interlude-dots：按真实时间和布局选焦点、多行/词遮罩、弹性运动、间奏、滚动；原生以 `StaticLayout` 测量文字，局部 glyph 范围与真实起止时间绘制词内填色，受控存储的离屏模糊，真实播放器时钟／seek，绝无伪造逐字时间。
- 官方 `packages/lyric/src/types.ts` 及 formats 的 LRC/YRC/QRC/LYS，`packages/ttml/src/parser.ts`、types/amll、amll-converter：独立 `TimedLyrics` 不变模型和 `TimedLyricsParser`，毫秒精度、原有主/背景声部、对唱及翻译/音译保留。纯行 LRC 只做行高亮，未知末行 end=-1；不将缺时序解释为真实逐字或真实间奏。仅真实可解读的明文歌词；不破解密文或抓取歌词数据库。

## 真实数据流

`PlayerActivity.loadLyric` → `LyricsRepository.load` → 现有 `Api.lyric(song)` 一次请求（现有 `/api/music/lyric` 路由不变）或本地下载/显式导入 → `TimedLyricsParser` → `LyricsView` 及已 opt-in 通知歌词。请求 generation 与真实当前曲身份匹配，转换不改变音频播放/队列。服务器实际只曾在源码中确定 `lyric`/`lrc`（含 `data` 包装），支持响应中实际出现的 `ttml/yrc/qrc/lys`、wordLyric 等字段及 tlyric、romalrc 等辅助字段，是兼容接线而非声称服务器当前已返回逐字数据。真实无词级数据时回退。

- 明确选中的本地 `.lrc/.yrc/.qrc/.lys/.ttml/.yinlyrics` 按同一音频文件名精确关联；可用 `.translation.lrc/.romanization.lrc` 显式附属。多个匹配拒绝，绝不覆写既有导入。旧 `.lrc` 路径不变。读取边界限制，无法读取/不支持格式时不扩展目录或网络。
- 手工下载仍保存便携 `.lrc`；如真实富数据存在，额外保留小型 `.yinlyrics` sidecar（原文本及类型、平移字幕/音译，无合成时序），本地再次读取实际逐字信息。无富数据不额外生成文件。输出测试只用合成标签。
- 通知歌词仍默认遵从用户已有 opt-in，不另发网络请求。真实时序可在显式空档清除歌词，媒体元数据、系统控制及播放权限保持原样。

## 验收与边界

实际完成证明来自生产解析/渲染代码的离线测试与 Android 全源码编译、APK 签名/两包DEX/Logo证据，以及合成标签、色板、时间戳。它们不证明物理设备帧率、当前服务器的数据质量、某一真实歌曲逐字对齐或审美像素级一致。用户未授权本轮手机操作；不从外部获取受保护音乐、歌词数据集或进行真实歌曲播放。实际设备播放器视觉和动作体验仍需用户下一轮审核。
## 新播放页布局

参考仓库 react-full 的大小屏歌词布局，在手机普通播放页保持 2.0.7 原静止大封面；歌词开启时同一个真实封面移到上方紧凑曲目信息区域，歌词获得完整阅读宽度和高度，底部播放控制保留。退出歌词恢复此前大封面尺寸和悬浮交互。横屏采用左封面/播放控制、右歌词阅读区，保留车机既有触控限制。页面不引入桌面 WebSocket、Web UI 或新增在线歌曲。

明确数据限制：支持明文 LRC（含增强时间标签）、YRC、QRC、LYS 与 AMLL 风格 TTML 的已知时间/声部/附属文本；不声称支持加密 QRC 解密、复杂 TTML frame/tick、通用其他字幕格式或所有 AMLL 扩展。实际平台传回的丰富数据仍需真实授权输入验证。