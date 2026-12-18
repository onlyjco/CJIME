# CJ输入法（CJIME）Lua 插件（`.xipk`）开发规范（AI 友好版）

> 适用版本：CJIME V2.1 及以上（宿主内部插件兼容基线 `host_compat_version = 1.15.105`，Lua SDK `0.3.0`）。
> 用途：本文件为**单文件自包含规范**，可直接上传或粘贴给任意 AI（ChatGPT / Claude / DeepSeek 等），让 AI 生成可直接安装到 CJ输入法的 `.xipk` 插件，无需 Android Studio 或任何编译环境。

---

## 一、给 AI 的硬约束与避坑铁律（必读）

生成代码与打包前，必须严格遵守以下 10 条规则，违背任一条都将导致安装失败或运行报错：

1. **`.xipk` 就是免签名的标准 ZIP 包**：把根目录文件直接压成 `.zip` 再改后缀为 `.xipk` 即可，**切勿多套一层外层文件夹**。
2. **`minHostVersion` 重大陷阱**：CJIME V2.1 参与插件兼容校验的内部版本号是 **`1.15.105`**（不是 `2.1`）。
   - **严禁**写 `minHostVersion: 2.0`、`V2.1` 或 `1.16.12`（都会大于 `1.15.105` 导致直接拒绝安装！）。
   - 推荐直接**省略 `minHostVersion`**，或填写 `<= 1.15.105` 的值（例如 `1.15.105`）。
3. **入口脚本必须 `return plugin` 表**：`main.lua` 必须返回 Lua table（`local plugin = {} ... return plugin`），宿主通过表字段查找回调函数，**不要**把回调写成全局变量。
4. **纯 Lua 依赖目录名必须是 `libs/`**：不能写成 `lib/`（安装器会自动跳过 `lib/` 前缀），且 `require("foo")` 只加载 `libs/foo.lua`，不允许包含 `/`、`\`、`..`。
5. **以下 `host.*` 模块不存在，严禁编造**：
   - 不存在 `host.timer`（无定时器）
   - 不存在 `host.panel`（面板由宿主拉取 `getPanelState`，插件不可主动 push）
   - 不存在 `host.sse`（SSE 流式请求在 `host.http.stream` / `host.http.closeStream`）
   - 标准库 `os`、`io`、`luajava`、`loadfile`、`dofile`、`debug` 已被沙箱剥离（置 `nil`）；获取当前时间戳请用 `host.crypto.epochSeconds()` 或 `host.crypto.utcTime(...)`。
6. **JSON 空数组坑**：`host.json.encode({})` 会输出 `"{}"` 而非 `"[]"`；需要空数组时请直接拼接 `"[]"`。
7. **LuaJ 字符串编码坑**：底层引擎为 LuaJ 3.0.1（Lua 5.1 语义），含 Emoji 等 4 字节字符的字符串在算哈希、签名或字节长度前，必须先用 `host.bin.utf8(str)` 转为标准 UTF-8 字节串。
8. **配置默认值保护**：写默认配置时，如果 `host.config.get(key) == nil`，须先检查该 `key` 是否已出现在 `host.config.keys()` 中，避免系统 Keystore 暂不可用时覆盖用户已有设置。
9. **`getSettingsSchema()` 只在加载时调用一次并缓存**：需要条件显隐请用 `visibleWhen`，需要动态下拉选项请实现 `plugin.getOptions(key)`。
10. **已停用/未实现能力**：`quick_send_read` 已停用（`host.quickSend.list()` 恒返回空表）；`type: prediction` 未实现；`candidate_transform` 属于按键热路径，**15 ms 硬超时**，严禁在里面做网络或重计算。

---

## 二、`.xipk` 目录结构与安装限制

```text
my-plugin.xipk (标准 ZIP 压缩包)
├── manifest.yaml       # 必填，UTF-8 插件元数据
├── main.lua            # 必填（或 manifest.entry 指定文件名），入口脚本
├── libs/               # 可选，纯 Lua 模块（通过 require("mod") 加载 libs/mod.lua）
│   └── helper.lua
└── resources/          # 可选，图标或图片资源（png/jpg/gif/webp/svg）
    └── icon.png
```

**安装器硬限制**：
- `.xipk` 包体大小上限：**10 MB**
- ZIP 内条目数上限：**512**
- 解压后总大小上限：**64 MB**
- 禁止条目名以 `/` 开头或包含 `..`

---

## 三、`manifest.yaml` 完整字段规范

宿主采用非严格 YAML 解析（未知字段静默忽略）。

| 字段 | 必填 | 默认值 | 格式校验与说明 |
|---|---|---|---|
| `id` | **是** | 无 | 正则 `^[A-Za-z0-9_-]+(\.[A-Za-z0-9_-]+)*$`，最长 64 字符（如 `com.yourname.my_plugin`）。 |
| `name` | 否 | `id` | 插件显示名称。 |
| `version` | 否 | `"0.0.0"` | 插件自身版本号（如 `"1.0.0"`）。 |
| `type` | 否 | `"unknown"` | 枚举（不区分大小写）：`tool` / `emoji` / `speech` / `clipboard_sync` / `backup`。决定宿主实例化哪种插件适配器及激活模式（`tool`/`emoji` 支持多开，`speech`/`clipboard_sync`/`backup` 单选互斥）。 |
| `entry` | 否 | `"main.lua"` | 正则 `^[A-Za-z0-9_.-]{1,128}$` 且不含 `..`，仅限根目录文件名。 |
| `description` | 否 | `""` | 插件功能说明，展示在插件管理页。 |
| `icon` | 否 | `null` | 单字/短文本（如 `"译"`）或 `resources/` 下图片文件名（以 `.png`/`.jpg`/`.jpeg`/`.gif`/`.webp`/`.svg` 结尾）。 |
| `minHostVersion` | 否 | 不限 | 建议省略；若填写必须 `<= 1.15.105`（CJIME V2.1 内部兼容版本号为 `1.15.105`）。 |
| `maxHostVersion` | 否 | 不限 | 一般省略。 |
| `network.hosts` | 否 | `[]` | 声明访问的域名或 IPv4 列表（如 `["api.openai.com"]`），禁止通配符与空格。 |
| `network.allowCustomHosts` | 否 | `false` | 设为 `true` 时，允许用户在插件设置中填写自定义接口域名（离开设置页或点击测试按钮时自动/引导授权）。 |
| `toolbarButtons` | 否 | `[]` | 工具栏入口列表，每项 `{ id, label, icon?, action }`：`id` 最长 64、禁止空格及 `, < > " ' & \| \`（建议 `插件id:open`）；`action` 当前填 `"open_panel"`。 |
| `capabilities` | 否 | `null` | 能力声明树（见第四节）。 |

> 注意：`activation` 字段在当前宿主中不会被解析（由 `type` 自动决定），可省略。

---

## 四、能力声明（`capabilities`）与 Lua 导出函数契约

### 4.1 通用生命周期导出函数（可选）

- `plugin.onLoad()`：加载时初始化。出错或超时（180s）会导致插件加载失败。
- `plugin.onUnload()`：卸载时清理，硬超时 **500 ms**。
- `plugin.getIcon()` -> `{ text = "改" }` 或 `{ assetName = "icon.png" }`
- `plugin.getSettingsSchema()` -> `UiNode[]`（见第六节）
- `plugin.getOptions(key)` -> `string[]`（动态为 `select`/`multi_select` 提供选项）
- `plugin.<buttonKey>()`：设置页中 `type = "button"` 按钮点击回调；返回 `nil` 或 `""` 表示成功，返回非空字符串表示失败原因。

### 4.2 真实可用能力对照表

| `capabilities` 键 | 对应 `type` | Manifest 参数 | Lua 导出函数与返回值 |
|---|---|---|---|
| **`tool`** | `tool` | `display`: `"passive"` \| `"live"` \| `"direct"`<br>`context`: `"field"`（可选：无选区时取整个输入框并支持整框替换；省略时按选区 > 剪贴板取上下文） | `getPanelState(inputText)` -> `{ inputText?, items = { { id, text, insertText?, imageUrl? } }, loading = bool, ui? = UiNode[] }`<br>`onPanelInput(text)`<br>`onPanelAction(actionId)`<br>`onPanelItemClick(itemId)`<br>注：`items` 每项的 `id` 与 `text` 必填且 `id` 不可重复。 |
| **`emoji`** | `emoji` | `supportsSearch`: bool (默认 `false`)<br>`columns`: int? (默认 8)<br>`itemHeightDp`: int? (默认 40) | `getCategories()` -> `string[]`<br>`getEmojis(query)`（`query = { category, keyword, topK }`）-> `{ { id, text, insertText?, imageUrl? }, ... }` |
| **`speech`** | `speech` | `inputMode`: `"streaming"` \| `"batch"`<br>`supportsPartialResults`: bool<br>`requiresNetwork`: bool<br>`keepsPunctuation`: bool<br>`languages`: `"any"`（可选） | `initialize()` -> bool<br>`start(lang?)` -> bool（`lang` 为 `"zh"`/`"en"`/`"ja"`）<br>`processAudioChunk(pcm)`（16kHz/单声道/PCM16LE 二进制串）<br>`stop()` / `cancel()`<br>识别结果通过 `host.asr.emitPartial/emitFinal/emitError/emitState` 回传。 |
| **`clipboard_sync`** | `clipboard_sync` | `protocols`: `string[]`<br>`foreground_poll_interval_ms`: int（0 或 2000..60000）<br>`max_text_bytes`: int | `push(profile)` -> bool（`profile = { type, hash, text, has_data, data_name?, size, source? }`）<br>`pull()` -> `profile` table（至少含 `text`）或 `nil`<br>`acknowledgePull(hash)`<br>`testConnection()` -> `nil`/空串 或 错误文案 |
| **`backup`** | `backup` | `protocols`: `string[]` | `pushBackup({ name, archive })` -> `{ ok = bool, id?, message? }` 或 `bool`<br>`pullBackup(id)` -> 二进制串或 `nil`<br>`listBackups()` -> `{ { id, name?, createdAt?, size? }, ... }`<br>`deleteBackup(id)` -> bool<br>`testConnection()` -> `nil`/空串 或 错误文案 |
| **`events`** | 任意 | 字符串数组，支持：<br>`"input_changed"`<br>`"text_committed"`<br>`"typing_totals"` | `onPluginEvent(eventType, payload)`（超时 5s，异常/超时会中止事件流）：<br>- `input_changed`: `{ input_text }`<br>- `text_committed`: `{ committed_text, committed_char_count, session_total_chars, session_total_commits, is_paste }`<br>- `typing_totals`: `{ counter_session_id, typed_chars, typed_commits, pasted_chars, pasted_commits }`<br>密码框与无痕模式不投递。 |
| **`candidate_transform`** | 任意 | `true` | `transformCandidates(req)` -> `{ candidates = item[] }` 或 `nil`：<br>- `req = { input_text, preedit, ascii_mode, candidates = { { text, comment }, ... } }`<br>- 返回数组每项二选一：`{ engine_index = 0..N-1, comment? }`（0 基引用原引擎候选）或 `{ text = "非空", comment? }`（新增点击直接上屏的候选）。<br>- **硬约束**：超时 **15 ms**（连续失败 3 次本会话熔断），最多 20 项，禁止任何网络或重 IO。 |
| **`clipboard_read`** | 任意 | `true` | 门禁能力：声明后注入 `host.clipboard.get()`。 |
| **`offline_translate`** | 任意 | `true` | 门禁能力：声明后注入 `host.translate`（内置中英离线翻译）。 |

---

## 五、宿主注入的 `host.*` 完整 API 速查

### 5.1 基础、配置、资源、JSON 与压缩（默认注入）

- `host.sdkVersion`：字符串常量（当前 `"0.3.0"`）。
- `host.log(msg)` / `host.logError(msg)`：写日志（`logError` 同步记录到插件排障日志）。
- `host.uuid()` -> `string`（随机 UUID v4）。
- `host.uiLanguage()` -> `"zh"` \| `"zh-Hant"` \| `"en"` \| `"ja"`。
- `host.config.get(key)` -> `string | nil`（隔离加密存储）。
- `host.config.set(key, value)` -> `true`（均存字符串）。
- `host.config.remove(key)` -> `true`。
- `host.config.keys()` -> `string[]`（1 基数组）。
- `host.resource.path(name)` -> `string | nil`（返回 `resources/<name>` 路径字符串）。
- `host.resource.list(dir)` -> `string[]`（列出 `resources/<dir>` 下直接文件名）。
- `host.json.encode(val)` -> `string | nil`（空表 `{}` 会输出 `"{}"`，非 `"[]"`）。
- `host.json.decode(str)` -> `any | nil`（数组转为 1 基 table）。
- `host.bin.utf8(str)` -> 标准 UTF-8 二进制 LuaString。
- `host.bin.int32be(n)` / `host.bin.uint32be(n)` -> 4 字节大端二进制串。
- `host.zlib.gzip(data)` / `host.zlib.gunzip(data)` -> 二进制串或 `nil`（解压上限 16 MB）。

### 5.2 网络 API（受 `network.hosts` / `allowCustomHosts` 域名白名单管控）

- **同步 HTTP**：
  ```lua
  -- method: GET / POST / PUT / DELETE / HEAD / PATCH / MKCOL / PROPFIND
  -- body 可为二进制/文本字符串，或 Lua table（自动 json.encode）
  -- 返回 { status = 200, headers = {...}, body = <bytes>, text = <utf8> } 或 nil
  local resp = host.http.request("POST", url, headers, body, 30000)
  if not resp then
    local err = host.http.lastError()
  end
  ```
- **异步 SSE 流式请求**（位于 `host.http`，没有 `host.sse`）：
  ```lua
  local sid = host.http.stream(url, headers, {
    onData = function(data) ... end,   -- 单次回调上限 5s
    onDone = function(fullText) ... end,
    onError = function(errMsg) ... end,
  }, 60000, "POST", jsonBody)          -- 失败返回 -1
  host.http.closeStream(sid)           -- 取消流
  ```
- **异步 WebSocket**（单连接）：
  - `host.ws.connect(url, headers, { onOpen, onMessage, onBinary, onError, onClose })` -> `bool`
  - `host.ws.sendText(text)` / `host.ws.sendBinary(bytes)` / `host.ws.close()`
  - `host.ws.getState()` -> `0(IDLE) / 1(CONNECTING) / 2(OPEN) / 3(CLOSED)`
  - `host.ws.lastError()` -> `string | nil`

> 所有 URL 禁止内嵌 `user:pass@`；HTTP/SSE 重定向每一跳也会复查域名白名单。

### 5.3 加密与时间原语（`host.crypto`）

- `host.crypto.sha256(data)` -> 32 字节二进制串
- `host.crypto.hmacSha256(key, data)` -> 32 字节二进制串
- `host.crypto.hmacSha1(key, data)` -> 20 字节二进制串
- `host.crypto.hex(data)` -> 小写十六进制字符串
- `host.crypto.base64(data)` -> 无换行 Base64 字符串
- `host.crypto.utcTime(format)` -> UTC 时间字符串（支持 `"YYYYMMDDTHHMMSSZ"`、`"YYYYMMDD"` 或 Java `SimpleDateFormat` 模式）
- `host.crypto.epochSeconds()` -> UNIX 时间戳秒数

### 5.4 语音与能力门禁 API

- `host.asr.emitPartial(text)` / `emitFinal(text)` / `emitError(msg)` / `emitState(0..3)`（`0=IDLE, 1=LISTENING, 2=PROCESSING, 3=ERROR`）。
- `host.clipboard.get()` -> `string | nil`（须声明 `capabilities.clipboard_read: true`）。
- `host.translate`（须声明 `capabilities.offline_translate: true`，当前内置支持 `zh` 与 `en` 互译）：
  - `local state, progress, sizeMb = host.translate.status(from, to)`（`state`: `"ready"`/`"missing"`/`"downloading"`/`"unsupported"`）
  - `host.translate.download(from, to)` -> `nil` 或错误串
  - `host.translate.run(text, from, to, { onDone = fn(out), onError = fn(err) })` -> `id`（失败 `-1`）
  - `host.translate.cancel(id)`

---

## 六、设置页 Schema 与工具面板 UI 协议

`getSettingsSchema()` 与 `getPanelState().ui` 共用统一的 `UiNode` 列表（最多 **64** 个节点）：

```lua
{
  type = "text" | "textarea" | "secret" | "select" | "multi_select" | "switch" | "number" | "entries" | "button" | "section" | "metric" | "divider",
  key = "字段键名或动作ID",
  label = "标题",
  value = "展示值（面板用）",
  defaultValue = "默认值",
  options = { "a", "b" },
  optionLabels = { a = "选项A", b = "选项B" },
  placeholder = "占位文案",
  helpText = "帮助说明",
  unit = "单位（metric 专用）",
  style = "caption" | "fallback" | "swap" | "quick",
  section = "设置页分组名",
  required = true, -- 或 requiredWhenVisible = true
  visibleWhen = { key = "provider", value = "custom" },
}
```

### 6.1 设置页（`getSettingsSchema()`）要点
- 仅渲染带 `key` 的 9 种交互类型：`text`、`textarea`、`secret`、`number`、`switch`（存 `"true"`/`"false"`）、`select`、`multi_select`（存排序逗号串）、`entries`（JSON 数组 `[{"name":"...","text":"..."}]`，支持增删改名拖动排序）、`button`（点击调 `plugin.<key>()`）。
- `section` / `metric` / `divider` 在设置页会被忽略；分组请写在每个控件的 `section = "分组名"` 字段上。
- 用户修改后实时落盘到 `host.config`，无需额外保存按钮。

### 6.2 工具面板 3 种 `capabilities.tool.display` 模式

1. **`passive`**（推荐，全屏卡片面板，适合 AI 改写、查词、总结、格式转换）：
   - 支持渲染 `ui` 中的 `section`、`text`（`style = "caption"` 为小号灰字）、`metric`、`divider`、相邻自动流式横排的 `button`。
   - **宿主内置保留 `key`**：
     - `{ type = "button", key = "host:settings", label = "设置" }`：直接跳转插件设置页。
     - `{ type = "textarea", key = "host:edit", value = currentText }`：点击打开编辑栏，用户回车后触发 `onPanelInput(newText)`。
   - 点击 `button` 触发 `onPanelAction(key)` 后，宿主会立刻调用一次 `getPanelState("")`（注意入参为空串 `""`！），插件应用内部标志位保留当前待处理文本，不要把空串误判为清空原文。
   - `items` 渲染在面板下方，点击某项会直接替换原选区（或整框）并关闭面板，随后调 `onPanelItemClick(item.id)`。
2. **`live`**（键盘上方 48dp 单行实时输入栏，适合翻译/即时转换）：
   - 用户输入停顿 600 ms 后自动调 `onPanelInput(text)` + `onPanelAction("generate")`，并每 150 ms 轮询 `getPanelState`（超时 30s），把 `items[1].text` 实时写入应用输入框。
   - `ui` 前 2 个 `select` 渲染为左侧胶囊（切换触发 `onPanelAction("select:<key>:<option>")`）；`button` + `style = "swap"` 渲染为中间对调钮；`select` + `style = "quick"` 注册为长按工具栏按钮菜单；首个 `text` 作输入框提示。
3. **`direct`**（键盘上方输入条）：回车触发 `onPanelInput` + `onPanelAction("generate")`，每 200 ms 轮询（超时 45s），`loading` 变 `false` 时自动上屏 `items[1]`。

---

## 七、最小可运行完整示例

### 示例 1：`passive` 工具面板（OpenAI 兼容接口一键润色）

**`manifest.yaml`**
```yaml
id: com.example.quick_polish
name: 快捷润色
icon: "润"
description: 选中文本后调用自定义 OpenAI 兼容接口一键润色并替换。
version: 1.0.0
type: tool
entry: main.lua

toolbarButtons:
  - id: com.example.quick_polish:open
    label: 润色
    action: open_panel

network:
  allowCustomHosts: true

capabilities:
  tool:
    display: passive
    context: field
```

**`main.lua`**
```lua
local plugin = {}

local DEFAULT_URL = "https://api.openai.com/v1/chat/completions"
local DEFAULT_MODEL = "gpt-4o-mini"

local state = {
  source = "",
  result = "",
  errorMsg = "",
  loading = false,
  awaitingRefresh = false,
}

local function cfg(key, fallback)
  local v = host.config.get(key)
  if v ~= nil and v ~= "" then return v end
  return fallback
end

function plugin.getSettingsSchema()
  return {
    {
      type = "text",
      key = "api_url",
      label = "接口地址",
      defaultValue = DEFAULT_URL,
      placeholder = DEFAULT_URL,
      section = "接口配置",
    },
    {
      type = "text",
      key = "model",
      label = "模型名称",
      defaultValue = DEFAULT_MODEL,
      placeholder = DEFAULT_MODEL,
      section = "接口配置",
    },
    {
      type = "secret",
      key = "api_key",
      label = "API Key",
      required = true,
      section = "接口配置",
    },
  }
end

local function runPolish(promptPrefix)
  local apiKey = cfg("api_key", "")
  if apiKey == "" then
    state.errorMsg = "请先在插件设置中填写 API Key"
    return
  end
  if state.source == "" then
    state.errorMsg = "未检测到待处理文本"
    return
  end

  state.loading = true
  state.errorMsg = ""
  state.result = ""

  local url = cfg("api_url", DEFAULT_URL)
  local body = {
    model = cfg("model", DEFAULT_MODEL),
    messages = {
      { role = "system", content = promptPrefix .. "只输出改写结果，不要解释。" },
      { role = "user", content = state.source },
    },
  }
  local headers = {
    ["Content-Type"] = "application/json",
    ["Authorization"] = "Bearer " .. apiKey,
  }
  local resp = host.http.request("POST", url, headers, body, 30000)
  state.loading = false

  if not resp then
    state.errorMsg = "请求失败：" .. (host.http.lastError() or "未知错误")
    return
  end
  if resp.status < 200 or resp.status >= 300 then
    state.errorMsg = "HTTP " .. tostring(resp.status) .. "：" .. string.sub(resp.text or "", 1, 160)
    return
  end
  local data = host.json.decode(resp.text or "")
  local content = data and data.choices and data.choices[1] and data.choices[1].message and data.choices[1].message.content
  if not content or content == "" then
    state.errorMsg = "接口返回为空"
    return
  end
  state.result = content
end

function plugin.getPanelState(inputText)
  if state.awaitingRefresh then
    state.awaitingRefresh = false
  elseif inputText ~= nil and inputText ~= "" then
    if inputText ~= state.source then
      state.source = inputText
      state.result = ""
      state.errorMsg = ""
    end
  end

  local ui = {
    { type = "section", label = "原文" },
    { type = "textarea", key = "host:edit", value = state.source, placeholder = "点此输入或修改文本" },
    { type = "button", key = "polish", label = "润色" },
    { type = "button", key = "formal", label = "更正式" },
    { type = "button", key = "host:settings", label = "设置" },
  }
  if state.errorMsg ~= "" then
    table.insert(ui, { type = "text", value = state.errorMsg, style = "caption" })
  end

  local items = {}
  if state.result ~= "" then
    table.insert(items, { id = "res_1", text = state.result, insertText = state.result })
  end

  return {
    inputText = state.source,
    loading = state.loading,
    ui = ui,
    items = items,
  }
end

function plugin.onPanelInput(text)
  state.source = text or ""
  state.result = ""
  state.errorMsg = ""
  state.awaitingRefresh = true
end

function plugin.onPanelAction(actionId)
  state.awaitingRefresh = true
  if actionId == "polish" then
    runPolish("请把下面的中文润色得更自然流畅。")
  elseif actionId == "formal" then
    runPolish("请把下面的中文改写为正式书面语。")
  end
end

function plugin.onPanelItemClick(_itemId)
  state.result = ""
end

return plugin
```

### 示例 2：`candidate_transform` 热路径候选插入（输入 `now` 插入当前 UTC 日期时间）

**`manifest.yaml`**
```yaml
id: com.example.quick_time_cand
name: 快捷时间候选
icon: "时"
description: 输入 now 时在候选首位追加当前 UTC 时间戳（纯内存 15ms 热路径示例）。
version: 1.0.0
type: tool
entry: main.lua

capabilities:
  candidate_transform: true
```

**`main.lua`**
```lua
local plugin = {}

function plugin.transformCandidates(req)
  if not req or req.ascii_mode then return nil end
  if req.input_text ~= "now" then return nil end

  local out = {
    { text = host.crypto.utcTime("yyyy-MM-dd HH:mm:ss"), comment = "UTC" },
  }
  local src = req.candidates or {}
  for i = 1, math.min(#src, 19) do
    table.insert(out, { engine_index = i - 1 })
  end
  return { candidates = out }
end

return plugin
```

---

## 八、打包与安装方式

在包含 `manifest.yaml` 与 `main.lua` 的目录内直接压缩根目录文件（不要多包一层父目录）：

- **Windows PowerShell**：
  ```powershell
  Compress-Archive -Path manifest.yaml, main.lua -DestinationPath my-plugin.zip -Force
  Rename-Item my-plugin.zip my-plugin.xipk -Force
  ```
- **macOS / Linux**：
  ```bash
  zip -r my-plugin.xipk manifest.yaml main.lua libs resources
  ```
- **安装路径**：将 `.xipk` 传到手机 -> 打开 CJ输入法「设置 -> 扩展 -> 插件 -> 本地插件安装」选择该文件即可。若涉及联网，在插件设置页授权对应域名后即可使用。

---

## 九、给小白直接复制的 AI 提示词模板

```text
请严格按照我上传的《CJ输入法 Lua 插件（.xipk）开发规范》为我开发一个 CJIME 插件：
1. 插件功能：[在这里描述你想要的功能，例如：选中英文单词后调用我的接口查词并给出例句]
2. 请严格遵守规范中的所有限制：
   - 省略 minHostVersion（绝不写 2.0 或 V2.1）
   - main.lua 必须 return plugin 表
   - 不使用 os/io/host.timer/host.panel/host.sse 等不存在的接口
   - 需要自定义接口域名时设置 network.allowCustomHosts: true
3. 请直接给出完整的 manifest.yaml 和 main.lua 代码，并告诉我如何打包成 .xipk。
```
