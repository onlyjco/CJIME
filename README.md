# CJ输入法（CJIME）

面向 Android 的高可定制开源中英文输入法，底层基于 Rime 引擎，以**强力离线智能纠错、全向双拼/滑行优化、桌面向齐的物理键盘体验、游戏悬浮语音与超高自由度换肤**为核心亮点，由 [onlyjco](https://github.com/onlyjco) 维护。

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](https://www.gnu.org/licenses/gpl-3.0)
![Platform](https://img.shields.io/badge/Platform-Android%209.0%2B-3DDC84)
![Tech](https://img.shields.io/badge/Tech-Kotlin%20%7C%20Compose%20%7C%20Rime-7F52FF)

---

## 下载与交流

- **下载地址**：前往 [GitHub Releases](https://github.com/onlyjco/CJIME/releases) 下载对应架构安装包（绝大多数手机直接安装 **`CJIME-<版本>-arm64-v8a.apk`**），离线语音、手写等模型可在应用内「设置 -> 扩展」按需下载。
- **安装说明**：使用独立包名 `com.onlyjco.cjime`，支持与 CyIME / Xime 并存安装；系统要求 Android 9.0（API 28）及以上。
- **用户交流群**：QQ 群 **`1136420751`**（[点击加入群聊](https://qm.qq.com/q/Yeu3j0oI0M?from=tim)），欢迎反馈问题、分享自制皮肤与布局。

---

## 核心亮点

### 1. 强力离线智能纠错、双拼专项优化与精准滑行

- **全场景强力离线纠错**：邻键按偏、漏键、多键与顺位颠倒都能实时纠偏重排；本地自学习持续记住按键落点与常用词习惯，误打删掉的词不会胡乱记住。核心解码、纠错与习惯学习默认纯本机完成，不上传隐私。
- **双拼全向物理邻键纠错**：按真实按键落点精准识别左右、上下及斜向邻键误触，深度调优 26 键、9 键、14 键（含句中任意位置相邻键打反即时纠错）与乱序十七布局；内置小鹤、自然码、微软、智能 ABC、紫光、搜狗等主流方案，支持自定义双拼与辅助码。
- **高准度滑行与英文纠错**：深度打磨中英文 26 键/9 键滑行轨迹纠错与个人指法自学习；内置独立英文拼写自动纠错与词组联想，中文长句可直接中英自然混输免切盘。

### 2. 局部改词、底部留白与手指不离键盘的效率手势

- **长句错一字，一划就地改**：按住首候选向右拖选目标词即可就地替换，无需全删重打；长句相近候选自动高亮差异字，并支持在候选区或键盘上划笔画速筛生僻字。
- **系统级底部留白与手机上的 Ctrl 键**：全面屏舒适抬高，底栏左键切输入法、右键开剪贴板/常用语，整条底栏与空格均支持滑移光标；按住 `!@#` 或 `123` 再点字母即可像电脑 Ctrl 键一样一键全选、复制、粘贴、撤销与发送。
- **全键盘多向手势与多形态布局**：删除键支持左滑连删、上下滑清空撤回，字母与回车键支持多向滑动自定义；支持可视化自定义布局（合键、拆键、点选换位、0.1 格微调键宽），内置五笔 86 / 98、笔画、仓颉五代、速成与默认 10 列直列注音布局（可一键切换交错排列注音键盘）。

### 3. 全面重构的桌面向齐物理键盘体验

- **独立紧凑悬浮胶囊工具条**：连接蓝牙/外接物理键盘时自动展示悬浮胶囊（支持 100%–150% 缩放、闲置 3 秒自动半透明、展开 3 秒自动收起、贴边竖排停靠与位置记忆）；通过点亮胶囊自由定制常驻按钮，点击设置、语音、剪贴板/常用语、表情均无需拉起整屏软键盘。
- **跟随光标候选窗与同源强纠错**：候选窗默认跟随输入框光标并支持临时拖动避让（下次输入自动复位），全面接通主键盘同源智能纠错能力；按翻页键直接展开候选列表，标点默认先上屏首选词再接标点，并提供物理键盘独立联想开关。
- **桌面级快捷键与右 Alt 语音**：支持 `Ctrl + 空格` / 单独轻按 `Shift` 切语言、`Ctrl + .` 切中英文标点、`Ctrl + 回车` 发送、**右 `Alt` 键按住说话松手自动上屏**（带防误触阈值）、`Alt + V` 剪贴板、`Alt + H` 语音以及按应用游戏直通。

### 4. 高准度语音输入、双形态游戏悬浮语音与手写

- **离线多语种与在线流式语音**：高准度低延迟识别并自动加智能标点，支持自定义同音词、人名与专有名词语音纠错规则；离线端侧支持 SenseVoice（中文、粤语、英文、日语、韩语）、Paraformer、Zipformer 等模型按需下载，同时支持豆包等在线流式语音识别，空闲后自动释放独立 `:asr` 进程回收内存。
- **游戏不挡屏的悬浮语音键盘**：悬浮语音条与单钮悬浮语音球一键切换，支持按住说话、上滑自动发送、连续听写锁定与实时频谱拾频动效。
- **手写与实时字幕**：内置中英文及数学公式（KaTeX 本地渲染）手写面板，以及中英文实时字幕浮窗。

### 5. 超高自由度皮肤工坊与空间分区设置

- **空间分区所见即所得设置**：全新设置主页直接展示键盘结构示意图，点主按键区、候选栏、编码预览、工具栏或底部留白即可直达对应配置；配合全站同义词搜索与实时预览首装向导，上手零门槛。
- **细到每颗按键的自由换肤**：支持背景图、毛玻璃与液态玻璃、多种按键边框形态（无框、直角、圆角矩形等）、前景/背景双层键盘装饰贴纸（支持顶边探出效果）、任意单键透明 PNG / GIF / WebP 贴图、独立圆角配色与专属按键音，并提供颜色/音效格式刷、多槽位秒切与 `.zip` 皮肤包一键分享导入。

### 6. 智能剪贴板拆字、海量词库插件与统一备份

- **自动分类与长文一秒拆字**：验证码、链接、地址、电话、邮箱与图片自动归类与全文快搜，支持整段文本一键智能拆字勾选精准粘贴、高频常用语置顶、多格式导出（TXT / Markdown / JSON）以及局域网跨端同步（熄屏自动暂停轮询省电）。
- **词库、外部 Rime 方案与插件生态**：内置雾凇拼音词库与万象语言模型，支持细胞词库在线更新，兼容搜狗 `.scel`、百度、QQ、Gboard、微软拼音词库导入；外部社区 Rime 方案免手改 YAML 图形化配置，内置并支持扩展实时翻译、AI 改写、AI 回复与通讯录词库插件。
- **完整本地与 WebDAV 定时备份**：支持本地 `.zip` 与 WebDAV 自动轮转备份，按需勾选基础设置、皮肤音效媒体、个人词库与细胞词库，换机一键还原。

---

## 扩展开发与导入指南（AI 友好规范）

以下 3 份文档均为单文件自包含规范，可直接上传或粘贴给 ChatGPT / Claude / DeepSeek 等 AI，让 AI 协助开发插件、转换外部皮肤或清洗词库与辅助码：

- **[Lua插件开发规范.md](docs/guides/Lua插件开发规范.md)**：`.xipk` 免签名插件打包规范、`manifest.yaml` 字段与兼容基线、`host.*` 沙箱 API、设置页与工具面板协议及最小可运行模板。
- **[视觉工坊皮肤包、外部皮肤迁移与自定义布局音效规范.md](docs/guides/视觉工坊皮肤包、外部皮肤迁移与自定义布局音效规范.md)**：`cjime-skin-*.zip` 皮肤包完整字段、12 色槽 ARGB 换算、全键 `keyId` 清单、外部皮肤素材迁移指南，附自定义布局（`custom_layouts.json`）与按键音效包（`key_sound_pack.zip`）规范。
- **[Rime方案、辅助码、词库与短语导入转换规范.md](docs/guides/Rime方案、辅助码、词库与短语导入转换规范.md)**：Rime `.zip` 方案包结构、V2.1 直出辅助码与候选注释码表、自定义短语（`U+2028` 多行与固定位置）、分类/英文词库导入格式以及精简 `xime.custom.yaml` 写法。

---

## 赞助支持

CJ输入法开源免费无广告，全部功能无限制，赞助纯属自愿。如果它让你的日常打字更顺手，欢迎请作者喝杯咖啡，支持后续功能迭代与词库维护：

<table>
  <tr>
    <td align="center"><b>微信赞赏</b></td>
    <td align="center"><b>支付宝赞赏</b></td>
  </tr>
  <tr>
    <td align="center"><img src="app/src/main/res/drawable-nodpi/donate_qr_wechat.png" width="200" alt="微信赞赏码" /></td>
    <td align="center"><img src="app/src/main/res/drawable-nodpi/donate_qr_alipay.png" width="200" alt="支付宝赞赏码" /></td>
  </tr>
</table>

也可以在应用内「设置 -> 关于 -> 赞助支持」随时查看收款码。

---

## 本地构建

```bash
git clone --recursive https://github.com/onlyjco/CJIME.git
cd CJIME
./gradlew :app:assembleRelease --no-daemon
```

- 构建环境：JDK 21、Android SDK 与 NDK `29.0.14206865`（CMake 编译 `librime`、`onnxruntime`、`sherpa-onnx` 原生库）。
- 正式包自带 `:app:verifyReleaseComposableRegisters` 门禁校验，确保 Release DEX 中所有 Composable 方法寄存器数位于安全线以内。
- 调试包构建：`./gradlew :app:assembleDebug --no-daemon`。

### 仓库自动化发布

- **正式发布（Release）**：推送以 `V` 开头的标签（如 `git tag V2.0 && git push origin V2.0`）自动触发 [.github/workflows/release.yml](.github/workflows/release.yml) 构建签名 APK，并以 `docs/releases/<标签>.md` 作为发布说明。
- **测试构建（Nightly）**：支持在 GitHub Actions 中手动按需触发。

---

## 开源渊源与鸣谢

CJ输入法（CJIME）基于开源项目 **[CyIME](https://github.com/Cyletix/CyIME)**（作者 **Cyletix**）与初始开源底座 **[Xime](https://github.com/ximeiorg/Xime)** 衍生发展而来，在此向原作者及社区贡献者致以诚挚感谢。

同时感谢以下所有开源项目与数据资源的支持（完整许可证与第三方声明见 [app/src/main/assets/NOTICE.txt](app/src/main/assets/NOTICE.txt)）：

| 类别 | 项目 / 资源 | 开源协议 | 说明 |
| :--- | :--- | :--- | :--- |
| **开源渊源** | [CyIME](https://github.com/Cyletix/CyIME) | GPL-3.0 | 衍生上游项目，作者 Cyletix |
| | [Xime](https://github.com/ximeiorg/Xime) | GPL-3.0 | 初始开源输入法底座 |
| **Rime 引擎及依赖** | [librime](https://github.com/rime/librime) | BSD-3-Clause | 核心输入法引擎 |
| | [Boost](https://www.boost.org/), [LevelDB](https://github.com/google/leveldb), [marisa-trie](https://github.com/s-yata/marisa-trie), [OpenCC](https://github.com/BYVoid/OpenCC), [yaml-cpp](https://github.com/jbeder/yaml-cpp), [glog](https://github.com/google/glog), [Snappy](https://github.com/google/snappy) | BSL-1.0 / BSD-3-Clause / BSD-2-Clause / Apache-2.0 / MIT | `librime` 运行与构建依赖 |
| **输入方案与词库** | [雾凇拼音 (rime-ice)](https://github.com/iDvel/rime-ice) | GPL-3.0 | 默认全拼 / 双拼方案与核心词库 |
| | [万象语言模型 (rime-wanxiang)](https://github.com/amzxyz/rime_wanxiang) | GPL-3.0 | 中文纠错与整句语言模型 |
| | [rime-wubi](https://github.com/rime/rime-wubi), [rime-wubi98](https://github.com/yanhuacuo/98wubi-tables) | LGPL-3.0 / MIT | 五笔 86 与 98 版输入方案 |
| | [ChaiPUA / 汉字拆分](https://github.com/mirtlecn/ChaiPUA) | CC-BY-4.0 | 五笔汉字拆分反查字根数据 |
| | [rime-stroke](https://github.com/rime/rime-stroke) | LGPL-3.0 | 笔画输入方案 |
| | [Cangjie5](https://github.com/Cangjie5/Cangjie5), [rime-cangjie](https://github.com/rime/rime-cangjie), [rime-bopomofo](https://github.com/rime/rime-bopomofo) | GPL-3.0 / LGPL-3.0 | 仓颉五代与注音输入方案 |
| | [小麦注音 (rime-zhuyin)](https://github.com/tnypxl/rime-zhuyin) | GPL-3.0 | 注音词库与配置参考 |
| | [搜狗细胞词库](https://pinyin.sogou.com/dict/) | — | 扩展专业词库 |
| | [ECDICT](https://github.com/skywind3000/ECDICT), [CC-CEDICT](https://www.mdbg.net/chinese/dictionary?page=cc-cedict), [opus-mt-zh-en](https://huggingface.co/Helsinki-NLP/opus-mt-zh-en) | MIT / CC-BY-SA-4.0 / CC-BY-4.0 | 英汉词典与翻译参考 |
| | LCCC, CrossWOZ, JDDC, ShareGPT, MathWriting, Corpus | MIT / Apache-2.0 / CC BY-NC-SA 4.0 | 语料与词频统计辅助（MathWriting 仅用于非商业研究） |
| **语音识别** | [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) | Apache-2.0 | 本地端侧语音推理框架 |
| | [Silero VAD](https://github.com/snakers4/silero-vad) | MIT | 语音活动端点检测 |
| | [SenseVoice](https://github.com/FunAudioLLM/SenseVoice), [Paraformer](https://github.com/modelscope/FunASR), [Zipformer](https://github.com/k2-fsa/icefall), X-ASR zh-en | Apache-2.0 / MIT / FunASR License | 多语言及中英文离线语音识别模型 |
| | [3D-Speaker CAM++](https://github.com/modelscope/3D-Speaker) | Apache-2.0 | 声纹特征提取支持 |
| **手写与公式渲染** | [ochwpro](https://github.com/tangruize/ochwpro) | GPL-3.0 | 在线 / 离线手写识别辅助 |
| | [Make Me a Hanzi](https://github.com/skishore/makemeahanzi), [AnimCJK](https://github.com/parsimonhi/animCJK), [cjkvi-ids](https://github.com/cjkvi/cjkvi-ids) | LGPL-3.0 / Arphic PL / CC-BY-SA-4.0 | 汉字笔画结构与字形数据 |
| | [KaTeX](https://github.com/KaTeX/KaTeX) | MIT | 数学公式手写结果的本地排版渲染 |
| **推理与翻译底座** | [ONNX Runtime](https://github.com/microsoft/onnxruntime) | MIT | 端侧神经网络模型推理引擎 |
| | [slimt](https://github.com/browsermt/slimt), [Firefox Translations](https://github.com/mozilla/firefox-translations-models), [UER-py](https://github.com/dbiir/UER-py) | MPL-2.0 / Apache-2.0 | 离线翻译与文本处理模型支持 |
| **Android 组件** | [Jetpack Compose](https://developer.android.com/jetpack/compose), [Material 3](https://m3.material.io/), [Kotlin Coroutines](https://github.com/Kotlin/kotlinx.coroutines), [Kotlinx Serialization](https://github.com/Kotlin/kotlinx.serialization), [Room](https://developer.android.com/training/data-storage/room), [Coil](https://github.com/coil-kt/coil), [OkHttp](https://square.github.io/okhttp/), [ZXing](https://github.com/zxing/zxing), [AndroidX](https://developer.android.com/jetpack/androidx) | Apache-2.0 | 核心框架、网络、存储、UI 与构建工具 |
| **设计参考** | [同文输入法 (Trime)](https://github.com/osfans/trime), [小企鹅输入法 (Fcitx5 for Android)](https://github.com/fcitx5-android/fcitx5-android) | GPL-3.0 / LGPL-2.1 | 方案配置与移动端键盘交互参考 |

---

## 开源协议与许可

本项目以 **GNU General Public License v3.0 (GPLv3)** 协议开源：

- **允许**：自由使用、修改源代码、研究机制及分发修改版本。
- **要求**：任何基于本项目的修改、衍生及分发版本必须同样以 **GPLv3** 协议开放全部源代码，并保留原作者（Xime / CyIME）及后续贡献者版权声明。
- 数学公式手写涉及的 MathWriting 数据资源遵循 **CC BY-NC-SA 4.0**（非商业用途限制）；详细第三方许可说明请参见 [LICENSE](LICENSE) 与 [app/src/main/assets/NOTICE.txt](app/src/main/assets/NOTICE.txt)。
