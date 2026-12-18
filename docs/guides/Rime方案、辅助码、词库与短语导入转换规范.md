# CJ输入法（CJIME）Rime 方案、辅助码、词库与短语导入转换规范（AI 友好版）

> 适用版本：CJIME V2.1 及以上。
> 用途：本文件为**单文件自包含规范**，可直接上传给 AI，用于清洗或转换外部辅助码表、其他输入法（搜狗/百度/QQ/微信/Gboard/微软）的词库与自定义短语、整理 Rime 方案压缩包，以及编写精简无废弃项的 `xime.custom.yaml`。

---

## 一、给 AI 的硬约束与避坑铁律（必读）

处理或生成任何导入文件前，请先核对以下 8 条硬约束：

1. **禁止使用 `.rar` / `.7z` / `.tar` 打包方案**：CJIME 仅接受 `.zip`、`.tar.gz`、`.tgz`。
2. **Rime 方案包结构铁律**：
   - 所有 `.schema.yaml` 必须位于同一根目录（或同一唯一壳目录下，自动剥离），**不能分散在多个子目录中**，否则导入直接失败；
   - 文件名必须严格等于 `<schema.schema_id>.schema.yaml`；
   - 禁止覆盖系统保护文件：`default.yaml`、`xime.yaml`、`custom_phrase.txt`、`build/`。
3. **含子目录的 Rime 资源必须打成 `.zip`**：单文件导入 `.lua` 会落在 `rime/` 根目录而不会进 `rime/lua/`。
4. **以下二进制词库不能直接导入，必须先转成 `.txt` / `.dict.yaml` / `.json`**：
   - **支持直接导入**：搜狗 `.scel`、Gboard `.zip`、微软 `.dctx`、纯文本 `.txt`、Rime `.dict.yaml`、CJIME `.json`。
   - **不支持直接导入**：百度 `.bdict`、QQ `.qpyd`、紫光 `.uwl`、搜狗 `.bin`、微软 `.dat`。
5. **自定义辅助码（含 V2.1 直出辅助码）黄金格式**：
   - 统一输出 **UTF-8 无 BOM、LF、`单汉字<Tab>1~2位小写字母`**（若原表为 3–6 码可保留，引导键查辅会用全码，V2.1 直出辅助码引擎自动截取前 2 位；多码字拆成多行，最常用码排第一行）。
   - 编码仅允许纯 ASCII 小写字母 `a-z`（长度 `1..6`），含 `*`、数字、标点的行会被跳过；文件上限 **8 MB**。
6. **多行自定义短语绝不能写物理换行**：必须写在同一行内，用 Unicode 行分隔符 **`U+2028`** 代表换行；固定位置号仅认 **`1..27`**。
7. **英文个人词库限制**：仅接受 **UTF-8** 文本，词条须匹配 `^[A-Za-z]{2,40}[0-9]{0,12}$`（不允许空格、连字符或标点），且 **2 位纯小写词（如 `ab`）会被拒绝**（需含大写如 `AI` 或带数字如 `v2` 或长度 `>= 3`）；总量上限 **2000 条**。
8. **`xime.custom.yaml` 严禁照抄旧版废弃字段**：`style.font_size`、`style.candidate_count`、`style.key_font`、`keyboard.colors.keyboard_bg_color` 均已失效；字体请写 `keyboard.fonts`，配色请写 `color_schemes`。

---

## 二、Rime 方案包（`.zip`）导入与适配规范

### 2.1 扩展名路由表（设置 -> 扩展 -> 方案 -> 导入）

| 文件类型 | 处理行为 |
|---|---|
| `.zip` / `.tar.gz` / `.tgz` | 自动剥离唯一壳目录、冲突检测、写入包清单并自动部署启用 |
| `.schema.yaml` / `.dict.yaml` | 经冲突检测与清单安装（纯 `.dict.yaml` 仅落盘 `rime/` 不自动启用） |
| `.ttf` / `.otf` / `.ttc` / `.woff` / `.woff2` | 自动落盘 `rime/fonts/` |
| `.jpg` / `.jpeg` / `.png` | 自动落盘 `rime/themes/` |
| 其他单文件（`.yaml`/`*.custom.yaml`/`.txt`/`.gram`） | 落盘 `rime/` 根目录（禁止文件名含路径或覆盖保护文件） |
| `.rar` / `.7z` / `.tar` / `.apk` / `.exe` / `.msi` | **直接拒绝** |

### 2.2 标准方案 `.zip` 目录结构
```text
my-rime-schema.zip
├── my_scheme.schema.yaml       # 文件名必须严格等于 schema.schema_id + ".schema.yaml"
├── my_scheme.dict.yaml         # 词典文件
├── cn_dicts/                   # 子目录原样保留
├── lua/                        # Lua 滤镜/翻译器脚本
├── opencc/                     # OpenCC 繁简/符号表
├── fonts/                      # 可选：方案专属字根字体，按包自动绑定不串扰其他方案
└── xime.custom.yaml            # 可选：随方案包导入时自动隔离到 .pkg_xime/<pkgId>.yaml，不污染全局
```

### 2.3 CJIME 扩展元数据（可选，标准 Rime 忽略）
可在 `<id>.schema.yaml` 的 `schema:` 块下显式声明，让 CJIME 自动归类语言与方案类型：
```yaml
schema:
  schema_id: my_wubi
  name: 我的五笔
  language: zh                  # zh / yue / en / ja / es / de / fr / it / ru / ko / vi / ms
  input_scheme: wubi            # pinyin / double_pinyin / wubi / wubi_pinyin / stroke / cangjie / zhuyin / romaji / kana / external
```
- 不写 `input_scheme` 时，外部方案归为 `external`（默认 26 键，不套用内置拼音纠错与模糊音）。
- 顶层 `switches:` 会自动渲染成可视化开关（写回 `<id>.custom.yaml`）；`ascii_mode`/`ascii_punct`/`full_shape`/`cyime_mixed_input` 由 CJIME 全局接管会自动过滤。
- 若需接入「含双字母合并键的自定义布局」，外置方案必须存在 `speller/algebra`、且 `speller/alphabet` 不能包含大写 `A-Z`。

---

## 三、自定义辅助码表导入规范（支持 V2.1 四路自动生效）

导入入口：「设置 -> 中文输入 -> 辅助码 -> 导入自定义辅助码」（或双拼辅助码设置页）。

### 3.1 支持格式与解析规则
- **编码与上限**：UTF-8（自动剥离 BOM），大小 `<= 8 MB`。
- **跳过规则**：空行、`#` 开头注释行、Rime `.dict.yaml` 头部（首个 `---` 到 `...` 之间）自动跳过。
- **分隔符优先级**：
  1. Tab：`字<Tab>码`（忽略第 3 列权重）
  2. 等号：`字=码`
  3. 空格：`字 码`
- **一行多码**：码列支持用空格、中英文逗号、中英文分号或 `/` 分隔（如 `好=nz,nv` 或 `好\tnz nv`），自动拆为多条并保序去重。
- **合法性校验**：
  - 词列：1 到 4 个 Unicode 码点（支持扩展区生僻汉字），拒绝控制字符、空格与 BMP 私用区；
  - 码列：自动转小写，长度 `1..6`，**仅允许 `a-z`**。

### 3.2 一份码表自动驱动 4 项功能（重要差异）
| 功能 | 读取范围 | 说明 |
|---|---|---|
| 引导键 `` ` `` 查辅 | 1–4 字，1–6 码 | 走 Rime 码表前缀补全，全拼/双拼（26/14/自建）均可用 |
| **V2.1 双拼句中直出辅助码** | **仅单字**，取每码**前 2 位** | 适用于 26 键 / 14 键 / 自定义合键双拼，C++ 原生直出 |
| **V2.1 全拼句中直出辅助码** | **仅单字**，取每码**前 2 位** | 适用于 26 键无合键全拼 |
| **V2.1 候选注释显示辅助码** | **仅单字表**，标注 1–3 字纯汉字候选 | 单字显示全部码（`/` 拼接）；2–3 字词每字取**第一条编码**以空格拼接，任一字缺失则整词不标注 |

### 3.3 推荐标准输出示例（`my_aux.txt`）
```tsv
# UTF-8 无 BOM，LF；多码字把最常用码放第一行
好	nz
好	nv
我	px
的	bd
中	ks
```

---

## 四、自定义短语导入与转换规范

导入入口：「设置 -> 词库与短语 -> 自定义短语 -> 导入」。

### 4.1 原生支持 3 种输入格式（编码支持 UTF-8 / UTF-16LE BOM / UTF-16BE BOM，不支持 GBK）
1. **CJIME 标准 / Rime `custom_phrase.txt`（最推荐 AI 转换目标）**：
   ```tsv
   # 短语	编码	排序权重(可选)	固定位置1..27(可选)
   北京市朝阳区	dz	100	1
   example@mail.com	yx		2
   第一行 第二行	dh
   ```
   - 优先按 Tab 分列，无 Tab 时按英文逗号 `,` 分列；
   - 只设固定位置不设权重时第 3 列留空（`短语\t编码\t\t2`）；
   - **多行短语**：行内真实换行替换为 **`U+2028`**（上面示例「第一行」与「第二行」之间即 `U+2028`），不可写成物理两行；
   - `#` 开头的短语（如 `#TODO\ttodo`）受支持，不会误当注释。
2. **搜狗 / QQ 拼音短语格式**：`编码,位置=短语`（如 `dh,1=电话`，`;` 开头为注释）。
3. **Gboard 个人词典文本**：首行以 `# Gboard Dictionary` 开头，数据行 `快捷码\t短语\t语言`（需从 Gboard 导出的 `.zip` 中先解压出 `dictionary.txt`）。

> 百度/微信输入法短语没有专有解析器，请让 AI 统一转成上面的**标准 TSV 格式**。

### 4.2 编码与位置号校验
- **编码正则**：`^[a-z0-9][a-z0-9' ]*$`（自动转小写；允许字母、数字、混合如 `dz1`、空格与 `'`）。CJIME 会自动将全拼短语派生到九键、14 键和双拼方案中（含 `0`/`1` 的编码无法在九键打出）。
- **固定位置**：仅允许整数 **`1..27`**，越界时短语仍会导入但不固定位置。

---

## 五、词库导入与转换规范

### 5.1 分类 / 细胞词库入口（「设置 -> 词库与短语 -> 词库管理 -> 导入词库」）
按文件内容魔数自动识别，不依赖后缀名：

| 格式 | 直接支持 | 上限 | 编码 | 转换/编写要点 |
|---|---|---|---|---|
| **纯文本 `.txt`**（最推荐 AI 输出） | 是 | 128 MB / 200 万条 | UTF-8 / UTF-16 / GB18030 | 支持 `词 拼音`、`拼音 词`、搜狗 `'ni'hao 你好`、百度 `你好\tni'hao'\t1`、Rime `.userdb.txt`、**纯中文词表（每行一词，自动调用本机词库注音）**；`ü`/`u:` 自动转 `v` |
| **Rime `.dict.yaml`** | 是 | 128 MB / 200 万条 | 同上 | 首个 `...` 后按 `columns`（默认 `text, code, weight`）解析，**保留原权重**；中文词 2–32 字 |
| **CJIME `.json`** | 是 | 16 MB / 25 万条 | UTF-8 | 见下方 JSON 模板；`word` 严格 2–32 纯汉字，`code` 空格隔开小写音节且音节数 = 字数 |
| **搜狗 `.scel`** | 是 | 16 MB / 25 万条 | 二进制 | 原生直读，无需转换 |
| **Gboard `.zip`** / **微软 `.dctx`** | 是 | 128 MB / 32 MB | ZIP / UTF-8 XML | 原生直读 |
| **笔画词库 `.txt`** | 是 | 128 MB / 200 万条 | 同 `.txt` | `词 编码`，编码仅含 `[hspnz']+`，2–4 字纯汉字 |
| **`.bdict`/`.qpyd`/`.uwl`/`.bin`/`.dat`** | **否** | — | 闭源二进制 | 必须先用第三方解包工具转为纯文本词表再导入 |
| **五笔/仓颉等形码词库** | **不走此入口** | — | — | 请做成 `.dict.yaml` 放入 Rime 方案包导入 |

**CJIME 标准 `.json` 词库最小示例**：
```json
{
  "format": "cyime.dictionary.v1",
  "language": "zh",
  "scheme": "pinyin",
  "name": "我的专业词库",
  "entries": [
    { "word": "神经网络", "code": "shen jing wang luo" },
    { "word": "词频调优", "code": "ci pin tiao you" }
  ]
}
```

### 5.2 英文个人词库入口（「设置 -> 词库与短语 -> 英文词库 -> 导入」）
- **编码与格式**：必须 **UTF-8** 纯文本，每行一个词（支持纯词表或 `词\t...` TSV，取首列，`#` 开头与空行跳过）。
- **合法性校验**：
  - 正则 `^[A-Za-z]{2,40}[0-9]{0,12}$`（仅字母 + 可选尾部数字，不可含空格、`-`、`_` 或其他符号）；
  - 2 位纯小写（如 `ab`）会被拒绝，但含大写（`AI`、`Go`）、带数字（`v2`）或长度 `>= 3`（`api`）均可通过；
  - 大小写不敏感去重，总量上限 **2000 条**（超出淘汰最早词条）。

---

## 六、`xime.custom.yaml` 精简规范（去除历史失效项）

CJIME 仍支持 `xime.custom.yaml`，且随方案 `.zip` 一起导入时会自动隔离到 `.pkg_xime/<packageId>.yaml`（仅对该包方案生效，**不可**覆写内置 `qwerty`/`qwerty_en`/`t9`/`stroke`/`handwriting`/`japanese_kana`）。

### 6.1 真实生效的高价值节点
- `keyboard.<section>.schemas`：将自定义 `<schema_id>` 绑定到指定布局（如 `t9`、`stroke`、`qwerty_14` 或包内自定义 section）。
- `keyboard.<section>.layout.rows`：自定义键位排布（嵌套数组 `[w, e]` 表示合并键）。
- `keyboard.<section>.geometry`：`middle_row_inset`(`0..3`)、`delete_key_weight`(`0.2..5`)、`shift_key: { enabled, weight }` 或 `false`。
- `keyboard.<section>.button_layout`：`standard` | `compact`（适合双拼韵母/形码字根助记）。
- `keyboard.<section>.keys.<key>`：定义 `tap` / `swipe_up` / `swipe_down` / `long_press`（最多 10 项，`display: key|bubble|both`），支持 `action`：`commit`、`command`、`select_all`、`copy`、`cut`、`paste`、`line_start`、`line_end`、`undo`、`none`、`repeat`、`switch_route`、`toggle_ascii`、`delete`、`toggle_symbols`、`enter`、`space`、`clear_all`、`undo_clear`、`toggle_shift`。
- `keyboard.fonts`：`key_font`、`key_label_font`、`candidate_font`、`comment_font`（相对于 `rime/fonts/`）。
- `color_schemes.<id>`：自定义配色方案（支持浅/深色变体与背景图配置）。

### 6.2 已失效或已被 App UI 替代的节点（请勿生成）
- **完全失效**：`style.font_size`、`style.candidate_count`、`style.show_code_hint`、`style.horizontal`、`style.key_font` 等字体项、`keyboard.colors.keyboard_bg_color(_dark)`、`keyboard.colors.candidate_bar_bg_color(_dark)`。
- **已被 App UI 优先接管**：26/14/注音/自定义布局的上下滑角标符号（以应用内符号编辑器为准）、主题/玻璃/贴图外观（优先使用皮肤工坊）。

### 6.3 最小方案配套 `xime.custom.yaml` 示例（为外置形码绑定字根字体与紧凑助记）
```yaml
keyboard:
  fonts:
    key_label_font: my_roots.ttf
  my_shape_layout:
    schemas:
      - my_wubi
    button_layout: compact
```

---

## 七、给小白直接复制的 AI 提示词模板

```text
请严格按照我上传的《CJ输入法方案、辅助码、词库与短语导入转换规范》，帮我转换以下文件：
1. 转换目标：[选择其一：自定义辅助码 .txt / 自定义短语 .txt / 分类词库 .txt 或 .dict.yaml / 英文个人词库 .txt / Rime 方案 .zip 排错]
2. 原始素材：[贴上文本内容或说明文件格式]
3. 请严格遵守规范要求：
   - 统一输出 UTF-8（无 BOM）、LF 换行
   - 辅助码只保留单汉字与 1..6 位纯小写 a-z 编码，多码字拆多行且常用码放第一行
   - 多行短语用 U+2028 代替真实换行，固定位置限制在 1..27
   - 清理非法行并告诉我跳过了哪些异常内容。
```
