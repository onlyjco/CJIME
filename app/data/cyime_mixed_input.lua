--[[
  CyIME：中文 26 键全拼、内置双拼（含首道/小鹤/自然码等）及 14/17 键合并键整句中英混输（开关 cyime_mixed_input）。
  - 26 键全拼：woxiangyaozhegefeature → 我想要这个feature；nihaohelloshijie → 你好hello世界。
  - 26 键双拼（方案带 cyime_mixed_double_pinyin: true）：按当前方案 speller/algebra 动态算出合法双拼编码表，
    woxxydvegefeature（首道双拼）→ 我想要这个feature。
  - 14/17 键合并键（从 speller/algebra 自动识别合并键组）：绝不按 26 键字面拆分（彻底杜绝 shibushi → ahivyahi → 是HIV呀hi）；
    整串已是中文词库词时立即让路，仅以合并键签名匹配 ≥5 字母英文整词或 ≥4 字母个人记忆库词。
  - 支持末尾英文前缀补全，优先命中个人英文记忆库 cyime_en_memory.txt。
  - 混输候选同时把分段元数据写入 context 属性 cyime_mixed_meta，供长按拖选局部修改使用；不污染中文用户词库。
--]]
local OPTION = "cyime_mixed_input"
local META_PROP = "cyime_mixed_meta"
local MAX_INPUT = 48
local MAX_WORD = 20
local MIN_COMPLETION_PREFIX = 3
local MIN_MERGED_COMPLETION_PREFIX = 4
local MAX_COMPLETION_PREFIX = 12
local MAX_COMPLETIONS = 2
-- Inside an all-lowercase sentence that is already valid Chinese, ignore obscure 4..5-letter
-- non-memory dictionary words (e.g. "woes" / "sith", weight <= 1) while keeping common words
-- (code/demo/test/sync/wifi/debug/token, weight >= 800) and all personal-memory words.
local MIN_AMBIG_SHORT_WORD_WEIGHT = 800

-- Semantic quality tiers read by cyime_candidate_policy (candidate_policy.cc):
-- Every mixed candidate stays >= 999 so UnionTranslation always hands it to PolicyTranslation,
-- which then arbitrates exact #1 vs #2 placement against real native Chinese evidence.
local Q_EXPLICIT_UPPER = 1004.0       -- user explicitly pressed Shift in English span (e.g. wodeAI, woDebug)
local Q_EXACT_NON_CN = 1003.0         -- complete English word, input is not valid Chinese (e.g. woxxydvegefeature)
local Q_EXACT_AMBIG_STRONG = 1002.0   -- complete >=6-letter or personal-memory word when input is also valid Chinese
local Q_EXACT_AMBIG_WEAK = 1001.0     -- complete 2..5-letter dict word when input is valid Chinese (or demoted) -> #2 max
local Q_COMPLETION_CLEAR = 1000.5     -- non-ambiguous trailing completion -> #1 only when Chinese cannot read full input
local Q_COMPLETION_AMBIG = 1000.0     -- ambiguous trailing completion (e.g. 4+ char memory prefix) -> #2 max

-- Two-letter English words: scheme-valid syllables / double-pinyin codes are still left to Chinese via full_from().
local SHORT_WORDS = {
  ok = "ok", hi = "hi", go = "go", no = "no",
  ai = "AI", ui = "UI", pr = "PR", id = "ID", ip = "IP", os = "OS",
  db = "DB", js = "JS", ts = "TS", pc = "PC", tv = "TV", vr = "VR",
  hr = "HR", pm = "PM", qa = "QA", vs = "vs",
}
-- Common three-letter lowercase English & tech words (valid full-pinyin syllables are still skipped by full_from()).
local THREE_LETTER = {}
for w in (
  "app bug yes bye wow get low top max min new old hot bad mod buy pay fix job web emo cue gym " ..
  "api sdk apk git sql css url bot dev doc log key tab bar tag pro vip cpu gpu ram rom mac ios win " ..
  "pdf jpg png gif mp3 mp4 zip ssh vpn dns cdn llm rag mcp cli gui ide run set add del put pop map " ..
  "txt csv xml ini env src lib bin img pic vid msg err var val int str obj cls def fun ref ptr arg opt cfg ver pkg"
):gmatch("%a+") do
  THREE_LETTER[w] = true
end

-- High-frequency English words starting with "de" that should not be torn apart into "的 + rest".
local KEEP_DE_WORDS = {}
for w in (
  "debug design default deploy delete detail device demo desktop delay depth delta demand depend " ..
  "detect define derive deliver describe develop declare decimal decline defense deposit deserve despite destroy"
):gmatch("%a+") do
  KEEP_DE_WORDS[w] = true
end

local INITIALS = { "", "b", "p", "m", "f", "d", "t", "n", "l", "g", "k", "h", "j", "q", "x",
                   "zh", "ch", "sh", "r", "z", "c", "s", "y", "w" }
local SYLLABLES = {}
for s in ([[a ai an ang ao e ei en eng er o ou
ba bai ban bang bao bei ben beng bi bian biao bie bin bing bo bu
pa pai pan pang pao pei pen peng pi pian piao pie pin ping po pou pu
ma mai man mang mao me mei men meng mi mian miao mie min ming miu mo mou mu
fa fan fang fei fen feng fo fou fu
da dai dan dang dao de dei den deng di dia dian diao die ding diu dong dou du duan dui dun duo
ta tai tan tang tao te tei teng ti tian tiao tie ting tong tou tu tuan tui tun tuo
na nai nan nang nao ne nei nen neng ni nian niang niao nie nin ning niu nong nou nu nuan nun nuo nv nve nue
la lai lan lang lao le lei leng li lia lian liang liao lie lin ling liu lo long lou lu luan lun luo lv lve lue
ga gai gan gang gao ge gei gen geng gong gou gu gua guai guan guang gui gun guo
ka kai kan kang kao ke kei ken keng kong kou ku kua kuai kuan kuang kui kun kuo
ha hai han hang hao he hei hen heng hong hou hu hua huai huan huang hui hun huo
ji jia jian jiang jiao jie jin jing jiong jiu ju juan jue jun jv
qi qia qian qiang qiao qie qin qing qiong qiu qu quan que qun qv
xi xia xian xiang xiao xie xin xing xiong xiu xu xuan xue xun xv
zha zhai zhan zhang zhao zhe zhei zhen zheng zhi zhong zhou zhu zhua zhuai zhuan zhuang zhui zhun zhuo
cha chai chan chang chao che chen cheng chi chong chou chu chua chuai chuan chuang chui chun chuo
sha shai shan shang shao she shei shen sheng shi shou shu shua shuai shuan shuang shui shun shuo
ra ran rang rao re ren reng ri rong rou ru rua ruan rui run ruo
za zai zan zang zao ze zei zen zeng zi zong zou zu zuan zui zun zuo
ca cai can cang cao ce cei cen ceng ci cong cou cu cuan cui cun cuo
sa sai san sang sao se sen seng si song sou su suan sui sun suo
ya yan yang yao ye yi yin ying yo yong you yu yuan yue yun yv
wa wai wan wang wei wen weng wo wu]]):gmatch("%a+") do SYLLABLES[s] = true end

-- Unfinished syllables (a typed prefix of one) and initials, allowed only at the end of full-pinyin input.
local PREFIXES = {}
for s in pairs(SYLLABLES) do
  for i = 1, #s do PREFIXES[s:sub(1, i)] = true end
end
for _, i in ipairs(INITIALS) do if i ~= "" then PREFIXES[i] = true end end

-- full_pinyin[i]: s:sub(i) splits into whole full-pinyin syllables.
local function full_pinyin(s)
  local n, ok = #s, {}
  ok[n + 1] = true
  for i = n, 1, -1 do
    for len = 1, 6 do
      if i + len - 1 <= n and ok[i + len] and SYLLABLES[s:sub(i, i + len - 1)] then
        ok[i] = true
        break
      end
    end
  end
  return ok
end

-- Whether s splits into 0+ complete full-pinyin syllables followed by an optional unfinished syllable prefix.
local function full_pinyin_prefix(s)
  local n = #s
  if n == 0 then return true end
  if full_pinyin(s)[1] then return true end
  for cut = n - 1, 0, -1 do
    local tail = s:sub(cut + 1)
    if #tail > 6 then break end
    if PREFIXES[tail] and (cut == 0 or full_pinyin(s:sub(1, cut))[1]) then
      return true
    end
  end
  return false
end

local function last_syllables(x, len_limit)
  len_limit = len_limit or #x
  local ok, out = { [1] = true }, {}
  for i = 2, len_limit + 1 do
    for len = 1, math.min(6, i - 1) do
      local syl = x:sub(i - len, i - 1)
      if ok[i - len] and SYLLABLES[syl] then
        ok[i] = true
        if i == len_limit + 1 then out[#out + 1] = syl end
      end
    end
  end
  return out
end

local function absorbs(a, b)
  for k = 1, math.min(3, #b) do
    if SYLLABLES[a .. b:sub(1, k)] then return true end
  end
  return false
end

-- full_dp[i]: s:sub(i) splits into whole 2-key double-pinyin codes.
local function full_dp(s, dp)
  local n, ok = #s, {}
  ok[n + 1] = true
  for i = n - 1, 1, -1 do
    if ok[i + 2] and dp.codes[s:sub(i, i + 1)] then
      ok[i] = true
    end
  end
  return ok
end

-- Build double-pinyin valid 2-key code table directly from the active schema's speller/algebra.
local dp_cache = {}
local function rule_parts(rule)
  local kind = rule:match("^(%l+)")
  if not kind or #rule <= #kind then return nil end
  local sep = "%" .. rule:sub(#kind + 1, #kind + 1)
  local parts = {}
  for part in rule:sub(#kind + 2):gmatch("([^" .. sep .. "]*)" .. sep) do parts[#parts + 1] = part end
  return kind, parts, not rule:find(sep .. "$")
end

local function get_dp_table(schema)
  local id = schema.schema_id
  if dp_cache[id] then return dp_cache[id] end
  local dp = { codes = {}, firsts = {}, uses_semicolon = false }
  local algebra = schema.config:get_list("speller/algebra")
  local has_aux_semicolon = false
  for i = 0, (algebra and algebra.size or 0) - 1 do
    local rule = algebra:get_value_at(i).value
    if rule:find("erase/.*;.*/", 1, true)
        or rule:find(";.*", 1, true)
        or rule:find("^xform/%^%(%[a%-z%]%+%);") then
      has_aux_semicolon = true
      break
    end
  end
  local forms = {}
  for syllable in pairs(SYLLABLES) do
    forms[#forms + 1] = has_aux_semicolon and (syllable .. ";") or syllable
  end
  for i = 0, (algebra and algebra.size or 0) - 1 do
    local rule = algebra:get_value_at(i).value
    local kind, parts, tagged = rule_parts(rule)
    local merged_key = (kind == "derive" and parts[2] and parts[2]:match("%u"))
        or (kind == "derive" and rule:match("^derive/%^%(%.%{[01]%}%)%[([a-z]+)%]%(%.%*%)$/%$1([A-Za-z])%$2/"))
        or (kind == "derive" and rule:match("^derive/%[[a-z]+%]/[a-z]/"))
        or (kind == "derive" and rule:match("^derive/[a-z]/[a-z]/"))
    if not merged_key and (kind == "xform" or kind == "xlit" or kind == "erase" or (kind == "derive" and not tagged))
        and not rule:find("'", 1, true) then
      local one = ConfigList()
      one:append(ConfigValue(rule).element)
      local projection = Projection()
      projection:load(one)
      local next_forms, seen = {}, {}
      local function keep(code)
        if code ~= "" and not seen[code] then seen[code] = true; next_forms[#next_forms + 1] = code end
      end
      for _, form in ipairs(forms) do
        local result = projection:apply(form, true)
        if kind == "derive" then keep(form) end
        keep(result)
      end
      forms = next_forms
    end
  end
  for _, code in ipairs(forms) do
    if #code == 2 and not code:find("[%s'%u%d]") then
      dp.codes[code] = true
      dp.firsts[code:sub(1, 1)] = true
      if code:find(";", 1, true) then dp.uses_semicolon = true end
    end
  end
  -- External double-pinyin schemas with tones or aux suffixes may not leave raw 2-key forms after algebra.
  -- Only run fallbacks when standard extraction found nothing, so built-in schemas stay byte-for-byte unchanged.
  if next(dp.codes) == nil then
    for _, code in ipairs(forms) do
      local base = code:gsub("%d+$", "")
      if #base == 2 and not base:find("[%s'%u%d]") then
        dp.codes[base] = true
        dp.firsts[base:sub(1, 1)] = true
        if base:find(";", 1, true) then dp.uses_semicolon = true end
      end
    end
  end
  if next(dp.codes) == nil then
    local ref = schema.config:get_string("cyime_mixed_dp_scheme")
    if ref and ref ~= "" and ref ~= id and Schema then
      local ok, ref_schema = pcall(Schema, ref)
      if ok and ref_schema then
        dp = get_dp_table(ref_schema)
      end
    end
  end
  dp_cache[id] = dp
  return dp
end

-- User English memory (cyime_en_memory.txt + cyime_en_observed.txt + cyime_en_demoted.txt): reloaded on change.
-- Throttled by wall-clock seconds and invalidated immediately when _cyime_en_mem_rev changes.
local mem_cache = { raw = nil, obs_raw = nil, demoted_raw = nil, map = {}, list = {}, obs = {}, demoted = {}, checked_at = -1, rev = nil }
local function load_memory(ctx)
  local rev = (ctx and ctx.get_property and ctx:get_property("_cyime_en_mem_rev")) or ""
  local now = (os and os.time and os.time()) or 0
  if mem_cache.raw ~= nil and rev == mem_cache.rev and now >= mem_cache.checked_at and (now - mem_cache.checked_at) < 2 then
    return mem_cache
  end
  mem_cache.checked_at = now
  mem_cache.rev = rev
  local dir = rime_api and rime_api.get_user_data_dir and rime_api.get_user_data_dir()
  if not dir then return mem_cache end
  local f = io.open(dir .. "/cyime_en_memory.txt", "r")
  local raw = ""
  if f then
    raw = f:read("*a") or ""
    f:close()
  end
  if raw ~= mem_cache.raw then
    local map, ordered, seen = {}, {}, {}
    for line in raw:gmatch("[^\r\n]+") do
      local w = line:match("^%s*(%a+)%s*$")
      if w and #w >= 2 and #w <= MAX_WORD then
        ordered[#ordered + 1] = w
      end
    end
    local list = {}
    for i = #ordered, 1, -1 do
      local w = ordered[i]
      local lw = w:lower()
      if not seen[lw] then
        seen[lw] = true
        map[lw] = w
        list[#list + 1] = w
      end
    end
    mem_cache.raw, mem_cache.map, mem_cache.list = raw, map, list
  end
  local of = io.open(dir .. "/cyime_en_observed.txt", "r")
  local oraw = ""
  if of then
    oraw = of:read("*a") or ""
    of:close()
  end
  if oraw ~= mem_cache.obs_raw then
    local obs = {}
    for line in oraw:gmatch("[^\r\n]+") do
      local w = line:match("^%s*(%a+)%s*$")
      if w and #w >= 3 and #w <= MAX_WORD then
        obs[w:lower()] = w
      end
    end
    mem_cache.obs_raw, mem_cache.obs = oraw, obs
  end
  local df = io.open(dir .. "/cyime_en_demoted.txt", "r")
  local draw = ""
  if df then
    draw = df:read("*a") or ""
    df:close()
  end
  if draw ~= mem_cache.demoted_raw then
    local demoted = {}
    for line in draw:gmatch("[^\r\n]+") do
      local w = line:match("^%s*(%a+)%s*$")
      if w and #w >= 2 and #w <= MAX_WORD then
        demoted[w:lower()] = true
      end
    end
    mem_cache.demoted_raw, mem_cache.demoted = draw, demoted
  end
  return mem_cache
end

local words             -- lowercase spelling → dictionary text; loaded once per Lua state
local en_display = {}   -- lowercase spelling → preferred standalone English display from cyime_english.dict.yaml
local word_weights = {} -- lowercase spelling → frequency weight from cyime_english.dict.yaml
local mixed_words = {}  -- the cn_en part of words
local cn_en_loaded = false
local cn_en_entries = {} -- { code = lower_code, text = text, weight = int } from cyime_cn_en.dict.yaml / cn_en.txt
local cn_en_text_weights = {} -- text → max weight (reused to rank double-pinyin cn_en_<scheme>.txt entries)
local prefix3           -- 3-letter prefix → space-separated candidate keys (short first)

-- Lightweight loader for mixed cn_en entries (~20 KB) so len=2 lookups and double-pinyin schema
-- checks do not force parsing the ~870 KB English word dictionaries.
local function load_cn_en()
  if cn_en_loaded then return cn_en_entries end
  cn_en_loaded = true
  local shared_root = rime_api.get_shared_data_dir()
  local user_root = rime_api.get_user_data_dir()
  local dir = shared_root .. "/en_dicts/"
  local user = user_root .. "/en_dicts/"
  local cn_en_seen = {}
  local cf = io.open(shared_root .. "/cyime_cn_en.dict.yaml", "r") or io.open(user_root .. "/cyime_cn_en.dict.yaml", "r")
  if cf then
    local body = false
    for line in cf:lines() do
      if body then
        local text, code, w = line:match("^([^\t#][^\t]*)\t(%a+)\t(%d+)")
        if text and #code >= 2 and #code <= MAX_WORD then
          local ck = code:lower()
          local wt = tonumber(w) or 1
          if wt > (cn_en_text_weights[text] or 0) then cn_en_text_weights[text] = wt end
          local pair_key = ck .. "\0" .. text
          local existing = cn_en_seen[pair_key]
          if not existing then
            local entry = { code = ck, text = text, weight = wt }
            cn_en_seen[pair_key] = entry
            cn_en_entries[#cn_en_entries + 1] = entry
          elseif wt > existing.weight then
            existing.weight = wt
          end
        end
      elseif line == "..." or line == "...\r" then
        body = true
      end
    end
    cf:close()
  else
    local f = io.open(dir .. "cn_en.txt", "r") or io.open(user .. "cn_en.txt", "r")
    if f then
      for line in f:lines() do
        local text, code = line:match("^([^\t#][^\t]*)\t(%a+)$")
        if text and #code >= 2 and #code <= MAX_WORD then
          local ck = code:lower()
          local pair_key = ck .. "\0" .. text
          if not cn_en_seen[pair_key] then
            local entry = { code = ck, text = text, weight = 1 }
            cn_en_seen[pair_key] = entry
            cn_en_entries[#cn_en_entries + 1] = entry
          end
        end
      end
      f:close()
    end
  end
  return cn_en_entries
end

local function load_words()
  if words then return words end
  words = {}
  local shared_root = rime_api.get_shared_data_dir()
  local user_root = rime_api.get_user_data_dir()
  local dir = shared_root .. "/en_dicts/"
  local user = user_root .. "/en_dicts/"
  local buckets = {}
  local bucket_seen = {}
  local function add_bucket(key)
    if #key >= 4 and not bucket_seen[key] then
      bucket_seen[key] = true
      local p3 = key:sub(1, 3)
      local b = buckets[p3]
      if not b then b = {}; buckets[p3] = b end
      b[#b + 1] = key
    end
  end
  for _, name in ipairs({ "en_ext.dict.yaml", "en.dict.yaml" }) do
    local f = io.open(dir .. name, "r") or io.open(user .. name, "r")
    if f then
      local body = false
      for line in f:lines() do
        if body then
          local text, code = line:match("^(%a+)\t(%a+)")
          if text and #text <= MAX_WORD and text:lower() == code:lower() then
            local key = text:lower()
            -- Plain lowercase entry (ok) wins over capitalized one (OK); otherwise first seen (WiFi).
            if not words[key] or text == key then words[key] = text end
            add_bucket(key)
          end
        elseif line == "..." or line == "...\r" then
          body = true
        end
      end
      f:close()
    end
  end
  -- Read frequency weights and standalone display forms from cyime_english.dict.yaml (shared with 14-key).
  local ef = io.open(shared_root .. "/cyime_english.dict.yaml", "r") or io.open(user_root .. "/cyime_english.dict.yaml", "r")
  if ef then
    local body = false
    for line in ef:lines() do
      if body then
        local text, code, w = line:match("^(%a+)\t(%a+)\t(%d+)")
        if text and #text <= MAX_WORD and text:lower() == code:lower() then
          local key = text:lower()
          local wt = tonumber(w) or 0
          if wt > (word_weights[key] or 0) then
            word_weights[key] = wt
            en_display[key] = text
          elseif not en_display[key] then
            en_display[key] = text
          end
          if not words[key] then words[key] = text end
          add_bucket(key)
        end
      elseif line == "..." or line == "...\r" then
        body = true
      end
    end
    ef:close()
  end
  -- Store each 3-letter bucket as a single string (shortest words first) to keep Lua GC pressure near zero.
  prefix3 = {}
  for p3, list in pairs(buckets) do
    table.sort(list, function(a, b)
      if #a ~= #b then return #a < #b end
      return a < b
    end)
    prefix3[p3] = table.concat(list, " ")
  end
  -- Apply mixed words after English dicts to preserve exact precedence (en_ext -> en -> cyime_english -> cn_en).
  for _, entry in ipairs(load_cn_en()) do
    if not words[entry.code] then
      words[entry.code] = entry.text
      mixed_words[entry.code] = true
    end
  end
  return words
end

local function load_schema_cn_en_entries(schema)
  load_cn_en()
  local user_dict = schema and schema.config and schema.config:get_string("cn_en/user_dict")
  if not user_dict or user_dict == "" or user_dict == "en_dicts/cn_en" then
    return cn_en_entries
  end
  local shared_root = rime_api.get_shared_data_dir()
  local user_root = rime_api.get_user_data_dir()
  local rel = user_dict:match("%.txt$") and user_dict or (user_dict .. ".txt")
  local f = io.open(shared_root .. "/" .. rel, "r") or io.open(user_root .. "/" .. rel, "r")
  if not f then return cn_en_entries end
  local list, seen = {}, {}
  for line in f:lines() do
    local text, code = line:match("^([^\t#][^\t]*)\t([%a;]+)$")
    if text and #code >= 2 and #code <= MAX_WORD then
      local ck = code:lower()
      local pair_key = ck .. "\0" .. text
      if not seen[pair_key] then
        seen[pair_key] = true
        list[#list + 1] = { code = ck, text = text, weight = cn_en_text_weights[text] or 1 }
      end
    end
  end
  f:close()
  return #list > 0 and list or cn_en_entries
end

local schema_mixed_cache = {}
local active_schema_mixed = nil

local function get_schema_mixed_words(schema)
  if not schema then return nil end
  local id = schema.schema_id
  local cached = schema_mixed_cache[id]
  if cached ~= nil then return cached or nil end
  local user_dict = schema.config and schema.config:get_string("cn_en/user_dict")
  if not user_dict or user_dict == "" or user_dict == "en_dicts/cn_en" then
    schema_mixed_cache[id] = false
    return nil
  end
  local entries = load_schema_cn_en_entries(schema)
  if not entries or entries == cn_en_entries then
    schema_mixed_cache[id] = false
    return nil
  end
  local map, best_wt = {}, {}
  for _, e in ipairs(entries) do
    local wt = e.weight or 1
    if not map[e.code] or wt > (best_wt[e.code] or 0) then
      map[e.code] = e.text
      best_wt[e.code] = wt
    end
  end
  schema_mixed_cache[id] = next(map) ~= nil and map or false
  return schema_mixed_cache[id] or nil
end

local function lookup_word(key, mem, allow_demoted)
  local mw = mem.map[key]
  if mw then return mw, false, true end
  if not allow_demoted and mem.demoted and mem.demoted[key] then
    return nil, false, false
  end
  if active_schema_mixed then
    local smw = active_schema_mixed[key]
    if smw then return smw, true, false end
  end
  local dw = load_words()[key]
  if dw then return dw, mixed_words[key] == true, false end
  local ow = mem.obs and mem.obs[key]
  if ow then return ow, false, false end
  return nil, false, false
end

-- Detect merged-key layouts (built-in 14-key and custom 17/16/18-key layouts) directly from speller/algebra.
local merged_cache = {}
local function encode_with_map(s, map)
  return (s:gsub(".", function(c)
    local m = map[c]
    if m then return m end
    local lm = map[c:lower()]
    return lm or c
  end))
end

-- Fast C-level table lookup for guaranteed-lowercase inputs (dictionary keys, lowered memory/codes).
local function encode_lower_with_map(s, map)
  return (s:gsub(".", map))
end

local function get_merged_info(schema, is_dp)
  local id = schema.schema_id
  local cached = merged_cache[id]
  if cached ~= nil then return cached or nil end
  local algebra = schema.config:get_list("speller/algebra")
  if not algebra or algebra.size == 0 then
    merged_cache[id] = false
    return nil
  end
  local map, groups, merged_count, uses_upper = {}, {}, 0, false
  for i = 0, algebra.size - 1 do
    local rule = algebra:get_value_at(i).value
    -- Built-in 14-key: derive/^(.{0})[qw](.*)$/$1Q$2/
    -- Custom merged-key double pinyin (17-key, etc.): derive/^(.{0})[s](.*)$/$1a$2/
    local c14, r14 = rule:match("^derive/%^%(%.%{0%}%)%[([a-z]+)%]%(%.%*%)$/%$1([A-Za-z])%$2/")
    if c14 and r14 then
      if r14:match("%u") then
        uses_upper = true
        if not groups[r14] then
          groups[r14] = c14
          merged_count = merged_count + 1
        end
        for k = 1, #c14 do map[c14:sub(k, k)] = r14 end
        map[r14] = r14
      else
        if not groups[r14] then
          groups[r14] = r14
          merged_count = merged_count + 1
        end
        map[r14] = r14
        for k = 1, #c14 do
          local ch = c14:sub(k, k)
          map[ch] = r14
          if not groups[r14]:find(ch, 1, true) then groups[r14] = groups[r14] .. ch end
        end
      end
    else
      -- Custom merged-key layout (17-key, etc.): derive/[w]/q/ or derive/w/q/
      local cc, rc = rule:match("^derive/%[([a-z]+)%]/([a-z])/")
      if not (cc and rc) then cc, rc = rule:match("^derive/([a-z])/([a-z])/") end
      if cc and rc then
        if not groups[rc] then
          groups[rc] = rc
          merged_count = merged_count + 1
        end
        map[rc] = rc
        for k = 1, #cc do
          local ch = cc:sub(k, k)
          map[ch] = rc
          if not groups[rc]:find(ch, 1, true) then groups[rc] = groups[rc] .. ch end
        end
      else
        -- Legacy custom layout xlit/abcdefghijklmnopqrstuvwxyz/<encoded>/
        local target = rule:match("^xlit/abcdefghijklmnopqrstuvwxyz/([a-z]+)/$")
        if target and #target == 26 then
          local alpha = "abcdefghijklmnopqrstuvwxyz"
          for k = 1, 26 do
            local src, dst = alpha:sub(k, k), target:sub(k, k)
            map[src] = dst
            if src ~= dst then
              if not groups[dst] then
                groups[dst] = dst
                merged_count = merged_count + 1
              end
              if not groups[dst]:find(src, 1, true) then groups[dst] = groups[dst] .. src end
            end
          end
        end
      end
    end
  end
  if merged_count == 0 then
    merged_cache[id] = false
    return nil
  end
  local alpha = "abcdefghijklmnopqrstuvwxyz"
  for k = 1, 26 do
    local ch = alpha:sub(k, k)
    if not map[ch] then map[ch] = ch end
  end
  local info = {
    map = map,
    groups = groups,
    uses_upper = uses_upper,
    en_index = nil,
    prefix4 = nil,
    cn_syls = nil,
    cn_prefixes = nil,
    dp_codes = nil,
    dp_firsts = nil,
  }
  if is_dp then
    local dp = get_dp_table(schema)
    local dpc, dpf = {}, {}
    for code in pairs(dp.codes) do
      local ec = encode_with_map(code, map)
      dpc[ec] = true
      dpf[ec:sub(1, 1)] = true
    end
    info.dp_codes, info.dp_firsts = dpc, dpf
  else
    local syls, prefs = {}, {}
    for syl in pairs(SYLLABLES) do
      local es = encode_with_map(syl, map)
      syls[es] = true
      for k = 1, #es do prefs[es:sub(1, k)] = true end
    end
    for _, ini in ipairs(INITIALS) do
      if ini ~= "" then prefs[encode_with_map(ini, map)] = true end
    end
    info.cn_syls, info.cn_prefixes = syls, prefs
  end
  merged_cache[id] = info
  return info
end

local function cmp_en_weight(a, b)
  local wa, wb = word_weights[a] or 0, word_weights[b] or 0
  if wa ~= wb then return wa > wb end
  if #a ~= #b then return #a < #b end
  return a < b
end

local function ensure_merged_cn_en_index(merged, schema)
  if merged.cn_en_exact then return end
  local map = merged.map
  local cn_en_idx = {}
  local entries = load_schema_cn_en_entries(schema)
  for _, entry in ipairs(entries) do
    local sig = encode_lower_with_map(entry.code, map)
    local slot = cn_en_idx[sig]
    if not slot then cn_en_idx[sig] = { entry } else slot[#slot + 1] = entry end
  end
  for sig, list in pairs(cn_en_idx) do
    table.sort(list, function(a, b)
      if a.weight ~= b.weight then return a.weight > b.weight end
      return a.text < b.text
    end)
    if #list > 6 then for k = 7, #list do list[k] = nil end end
  end
  merged.cn_en_exact = cn_en_idx
end

local function ensure_merged_en_index(merged, schema)
  ensure_merged_cn_en_index(merged, schema)
  if merged.en_index then return end
  load_words()
  local idx, short_idx, p4 = {}, {}, {}
  local map = merged.map
  for key, _ in pairs(words) do
    if not mixed_words[key] and key:match("^%l+$") then
      local len = #key
      if len >= 5 then
        local sig = encode_lower_with_map(key, map)
        local slot = idx[sig]
        if not slot then idx[sig] = { key } else slot[#slot + 1] = key end
        local head4 = sig:sub(1, 4)
        local b = p4[head4]
        if not b then p4[head4] = { key } else b[#b + 1] = key end
      elseif len >= 3 and ((word_weights[key] or 0) > 0 or THREE_LETTER[key]) then
        local sig = encode_lower_with_map(key, map)
        local slot = short_idx[sig]
        if not slot then short_idx[sig] = { key } else slot[#slot + 1] = key end
      end
    end
  end
  for sig, list in pairs(idx) do
    table.sort(list, cmp_en_weight)
    if #list > 6 then for k = 7, #list do list[k] = nil end end
  end
  for sig, list in pairs(short_idx) do
    table.sort(list, cmp_en_weight)
    if #list > 6 then for k = 7, #list do list[k] = nil end end
  end
  for head4, list in pairs(p4) do
    table.sort(list, cmp_en_weight)
    if #list > 24 then for k = 25, #list do list[k] = nil end end
  end
  merged.en_index = idx
  merged.en_short = short_idx
  merged.prefix4 = p4
end

-- Check whether an English candidate matches any exact (long-pressed / single-letter / uppercase) chars in raw_span.
local function matches_merged_exact(word_lower, raw_span, merged)
  local map, groups, uses_upper = merged.map, merged.groups, merged.uses_upper
  for k = 1, #raw_span do
    local r = raw_span:sub(k, k)
    local w = word_lower:sub(k, k)
    if uses_upper then
      if r:match("%l") then
        if w ~= r then return false end
      elseif (map[w] or w) ~= r then
        return false
      end
    else
      local rl = r:lower()
      if r:match("%u") or (map[rl] ~= rl) or not groups[rl] then
        if w ~= rl then return false end
      elseif map[w] ~= rl then
        return false
      end
    end
  end
  return true
end

-- Apply typed leading capitalization to a completion word (e.g. Featu -> Feature, FEATU -> FEATURE).
local function match_case(typed, word)
  if typed:match("^%u+$") then return word:upper() end
  if typed:sub(1, 1):match("%u") and word:sub(1, 1):match("%l") then
    return word:sub(1, 1):upper() .. word:sub(2)
  end
  return word
end

-- English span s:sub(i, j): a dictionary/memory word, or a run of capitals typed on purpose (DNA).
-- Words that are themselves valid full Chinese codes in the active scheme are left to pinyin_word / dp_pinyin_word.
local function english(s, lower, i, j, n, full_from, dp, mem)
  local span = s:sub(i, j)
  if span:find("[;']", 1) then return nil end
  if span:match("^%u%u+$") then return span, false end
  local key = lower:sub(i, j)
  local has_upper = span:find("%u") ~= nil
  local text, is_mixed, from_mem
  if #key == 2 then
    if mem.map[key] then
      text = mem.map[key]
      from_mem = true
    elseif has_upper or not (mem.demoted and mem.demoted[key]) then
      text = SHORT_WORDS[key]
      from_mem = false
    end
  elseif #key >= 3 then
    text, is_mixed, from_mem = lookup_word(key, mem, has_upper)
  end
  if not text then return nil end
  if #key == 3 and not THREE_LETTER[key] and not text:match("^%u%u%u$") and not is_mixed and not from_mem then
    return nil
  end
  -- If the user explicitly typed capitals (e.g. wodeGemini, wodeCode), treat it as English even if
  -- the lowercase letters happen to be valid Chinese syllables/double-pinyin codes.
  if not span:find("%u") and full_from(key)[1] then return nil end
  if is_mixed then return text, true end
  -- Plural -s: only yield to following Chinese syllable when there are still letters after s (e.g. appshi = app + shi).
  -- At the end of input (features, bugs, apps, files), keep the plural English word.
  if j < n and #key >= 4 and key:sub(-1) == "s" and lookup_word(key:sub(1, -2), mem) then
    return nil
  end
  -- "de" (的) + English word (e.g. wodecode -> 我的code): preserve common de- English words like debug/design/default.
  if #key >= 5 and key:sub(1, 2) == "de" and not KEEP_DE_WORDS[key] and lookup_word(key:sub(3), mem) then
    return nil
  end
  if span:find("%u") and text:lower() == key then return span, false end
  return text, false
end

-- A syllable without initial (o, e, an) next to an English word is usually a split word (hell + o, e + mail).
local ZERO_INITIAL = 4

local function better(x, y)
  for k = 1, 3 do
    if x[k] ~= y[k] then return x[k] < y[k] end
  end
  return false
end

-- Check whether a lowercase input (possibly containing explicit `'` separators from tap+glide) is all valid Chinese.
local function whole_cn_with_seps(lower, dp)
  if not lower:find("'", 1, true) then
    if dp then
      local n = #lower
      return full_dp(lower, dp)[1]
          or (n >= 3 and n % 2 == 1 and full_dp(lower:sub(1, n - 1), dp)[1] and dp.firsts[lower:sub(n, n)])
    end
    return full_pinyin_prefix(lower)
  end
  local start = 1
  local n = #lower
  while start <= n do
    local sep = lower:find("'", start, true)
    local chunk = sep and lower:sub(start, sep - 1) or lower:sub(start)
    if #chunk > 0 then
      local ok
      if dp then
        local cn = #chunk
        ok = full_dp(chunk, dp)[1]
            or (not sep and cn >= 3 and cn % 2 == 1 and full_dp(chunk:sub(1, cn - 1), dp)[1] and dp.firsts[chunk:sub(cn, cn)])
      else
        ok = sep and full_pinyin(chunk)[1] or full_pinyin_prefix(chunk)
      end
      if not ok then return false end
    end
    if not sep then break end
    start = sep + 1
  end
  return true
end

-- Best split of the input into Chinese (full pinyin or double pinyin) and English words.
local function split(s, dp, mem)
  local n, lower = #s, s:lower()
  local pat = (dp and dp.uses_semicolon) and "^[%a';]+$" or "^[%a']+$"
  if n < 3 or n > MAX_INPUT or not s:match(pat) then return nil end
  local whole_cn = whole_cn_with_seps(lower, dp)
  if whole_cn and not s:find("%u") then return nil end
  local cache = {}
  local function full_from(key)
    local r = cache[key]
    if not r then
      r = dp and full_dp(key, dp) or full_pinyin(key)
      cache[key] = r
    end
    return r
  end
  local best = { [n + 1] = { cost = { 0, 0, 0 } } }
  for i = n, 1, -1 do
    local b
    local function try(cost, step, tail)
      if not b or better(cost, b.cost) then b = { cost = cost, step = step, tail = tail } end
    end
    if lower:sub(i, i) == "'" then
      local nxt = best[i + 1]
      if nxt then
        local c = nxt.cost
        try({ c[1], c[2], c[3] }, { kind = "sep", text = "'", raw = "'", whole = false }, i + 1)
      end
      best[i] = b
    else
    if dp then
      -- Double pinyin: 2 keys per syllable, optional 1-key unfinished initial at end.
      if i + 1 <= n then
        local pair, nxt = lower:sub(i, i + 1), best[i + 2]
        if nxt and not s:sub(i, i + 1):find("[%u']") and dp.codes[pair] then
          local c = nxt.cost
          try({ c[1], c[2], c[3] }, { kind = "py", text = pair, raw = s:sub(i, i + 1), whole = true }, i + 2)
        end
      end
      if i == n then
        local ch = lower:sub(i, i)
        if not s:sub(i, i):find("[%u']") and dp.firsts[ch] then
          try({ 1, 0, 0 }, { kind = "py", text = ch, raw = s:sub(i, i), whole = false }, n + 1)
        end
      end
    else
      for len = 1, 6 do
        local j = i + len - 1
        if j > n then break end
        local syl, nxt = lower:sub(i, j), best[j + 1]
        if syl:find("'", 1, true) then break end
        if nxt and not s:sub(i, j):find("%u") and (SYLLABLES[syl] or (j == n and PREFIXES[syl])) then
          local c = nxt.cost
          local zero = SYLLABLES[syl] and syl:match("^[aoe]") and nxt.step and nxt.step.kind == "en"
          try({ c[1] + (SYLLABLES[syl] and 0 or len), c[2], c[3] + (zero and ZERO_INITIAL or 0) },
              { kind = "py", text = syl, raw = s:sub(i, j), whole = SYLLABLES[syl], zero = zero and true }, j + 1)
        end
      end
    end
    -- Single explicitly capitalized letter adjacent to complete Chinese syllables (e.g. daklBvj -> 打开B站,
    -- womlTxu -> 我买T恤, iwsuUpj -> 插上U盘, wodeB -> 我的B). Higher tie-break cost (+2) ensures any real
    -- multi-letter English word (Code, AI, Gemini) always wins over splitting its leading capital.
    if s:sub(i, i):match("^%u$") then
      local nxt = best[i + 1]
      if nxt and nxt.cost[1] == 0 and not (nxt.step and nxt.step.kind == "en") then
        local bad_fp_vowel = (not dp) and nxt.step and nxt.step.kind == "py" and nxt.step.text:match("^[aeo]")
        if not bad_fp_vowel then
          local c = nxt.cost
          try({ c[1], c[2] + 1, c[3] + 2 },
              { kind = "en", text = s:sub(i, i), raw = s:sub(i, i), key = lower:sub(i, i) }, i + 1)
        end
      end
    end
    for j = i + 1, math.min(n, i + MAX_WORD - 1) do
      if lower:sub(j, j) == "'" then break end
      local nxt = best[j + 1]
      if nxt then
        local text = english(s, lower, i, j, n, full_from, dp, mem)
        if text then
          local c = nxt.cost
          local zero = (not dp) and nxt.step and nxt.step.kind == "py" and nxt.step.whole and nxt.step.text:match("^[aoe]")
          try({ c[1], c[2] + 1, c[3] - (j - i + 1) + (zero and ZERO_INITIAL or 0) },
              { kind = "en", text = text, raw = s:sub(i, j), key = lower:sub(i, j) }, j + 1)
        end
      end
    end
    best[i] = b
    end
  end
  if not best[1] or best[1].cost[2] == 0 then return nil end
  local parts, i, whole = {}, 1, 0
  local pending_sep_raw = ""
  while i <= n do
    local step = best[i].step
    if step.kind == "sep" then
      -- Absorb separator `'` into adjacent Chinese piece so raw byte spans stay 1:1 with `input`
      -- without polluting English words or leaving dangling `'`.
      if #parts > 0 and parts[#parts].kind == "py" then
        parts[#parts].text = parts[#parts].text .. "'"
        parts[#parts].raw = parts[#parts].raw .. "'"
      else
        pending_sep_raw = pending_sep_raw .. "'"
      end
    else
      if step.kind == "py" and step.whole and (dp or not step.text:match("^[aoe]")) then whole = whole + 1 end
      if step.kind == "py" and #parts > 0 and parts[#parts].kind == "py" then
        parts[#parts].text = parts[#parts].text .. step.text
        parts[#parts].raw = parts[#parts].raw .. pending_sep_raw .. step.raw
        pending_sep_raw = ""
      else
        parts[#parts + 1] = {
          kind = step.kind,
          text = step.text,
          raw = pending_sep_raw .. step.raw,
          key = step.key,
        }
        pending_sep_raw = ""
      end
    end
    i = best[i].tail
  end
  if pending_sep_raw ~= "" and #parts > 0 then
    parts[#parts].raw = parts[#parts].raw .. pending_sep_raw
  end
  if whole == 0 then return nil end
  return parts
end

-- Full-pinyin sentence that happens to contain an English word that is also valid full pinyin (meeting = me'e'ting).
local function pinyin_word(s, mem)
  local n, lower = #s, s:lower()
  if n < 6 or n > MAX_INPUT or not s:match("^[%l']+$") then return nil end
  local head = { [1] = true }
  for i = 2, n + 1 do
    if lower:sub(i - 1, i - 1) == "'" then
      if head[i - 1] then head[i] = true end
    else
      for len = 1, math.min(6, i - 1) do
        local piece = lower:sub(i - len, i - 1)
        if piece:find("'", 1, true) then break end
        if head[i - len] and SYLLABLES[piece] then head[i] = true; break end
      end
    end
  end
  local tail = { [n + 1] = true }
  for i = n, 1, -1 do
    if lower:sub(i, i) == "'" then
      tail[i] = tail[i + 1]
    else
      for len = 1, 6 do
        local j = i + len - 1
        if j > n then break end
        local syl = lower:sub(i, j)
        if syl:find("'", 1, true) then break end
        if (SYLLABLES[syl] and tail[j + 1]) or (j == n and PREFIXES[syl]) then tail[i] = true; break end
      end
    end
  end
  local function cuts(i, j, key)
    if i > 1 and lower:sub(i - 1, i - 1) ~= "'" then
      local left = lower:sub(1, i - 1):match("[^']+$") or ""
      if #left > 0 then
        for _, syl in ipairs(last_syllables(left)) do
          if absorbs(syl, key) then return true end
        end
      end
    end
    if j < n and lower:sub(j + 1, j + 1) ~= "'" then
      local right = lower:sub(j + 1):match("^[^']+") or ""
      if #right > 0 then
        for _, syl in ipairs(last_syllables(key)) do
          if absorbs(syl, right) then return true end
        end
      end
    end
    return false
  end
  local best = nil
  for i = 1, n do
    if head[i] and lower:sub(i, i) ~= "'" then
      for j = math.min(n, i + MAX_WORD - 1), i + 3, -1 do
        local key = lower:sub(i, j)
        if not key:find("'", 1, true) and tail[j + 1] then
          local has_other = (i > 1 and lower:sub(1, i - 1):find("[^']") ~= nil)
              or (j < n and lower:sub(j + 1):find("[^']") ~= nil)
          if has_other then
            local text, is_mixed, from_mem = lookup_word(key, mem)
            local allow_short = #key >= 6 or from_mem or (word_weights[key] or 0) >= MIN_AMBIG_SHORT_WORD_WEIGHT
            if text and not is_mixed and allow_short and SYLLABLES[key] == nil
                and (not best or #key > #best.key) and not cuts(i, j, key) then
              best = { i = i, j = j, key = key, text = text, from_mem = from_mem }
              break
            end
          end
        end
      end
    end
  end
  if not best then return nil end
  local parts = {}
  local lead_sep = (best.i > 1 and not lower:sub(1, best.i - 1):find("[^']")) and s:sub(1, best.i - 1) or ""
  local trail_sep = (best.j < n and not lower:sub(best.j + 1):find("[^']")) and s:sub(best.j + 1) or ""
  if best.i > 1 and lead_sep == "" then
    local p = lower:sub(1, best.i - 1)
    parts[#parts + 1] = { kind = "py", text = p, raw = s:sub(1, best.i - 1) }
  end
  local check_key = full_pinyin(best.key)[1] and best.key or nil
  parts[#parts + 1] = {
    kind = "en",
    text = best.text,
    raw = lead_sep .. s:sub(best.i, best.j) .. trail_sep,
    preedit = s:sub(best.i, best.j),
    check = check_key,
    from_mem = best.from_mem,
  }
  if best.j < n and trail_sep == "" then
    local q = lower:sub(best.j + 1)
    parts[#parts + 1] = { kind = "py", text = q, raw = s:sub(best.j + 1) }
  end
  local high = #best.key >= 6 or best.from_mem
  return parts, (high and Q_EXACT_AMBIG_STRONG or Q_EXACT_AMBIG_WEAK)
end

-- Double-pinyin sentence that happens to parse as valid 2-key DP pairs (optionally plus 1 trailing initial,
-- or explicit `'` separators inserted by tap+glide), yet contains a real English word
-- (even-length like wodegemini/woxxydvegedemo/neon'yhdehkeufu, or odd-length like woenglishhlxg).
local function dp_pinyin_word(s, dp, mem)
  local n, lower = #s, s:lower()
  local pat = dp.uses_semicolon and "^[%l';]+$" or "^[%l']+$"
  if n < 6 or n > MAX_INPUT or not s:match(pat) then return nil end
  local head = { [1] = true }
  for i = 1, n do
    if head[i] then
      if lower:sub(i, i) == "'" then
        head[i + 1] = true
      elseif i + 1 <= n and lower:sub(i + 1, i + 1) ~= "'" and dp.codes[lower:sub(i, i + 1)] then
        head[i + 2] = true
      end
    end
  end
  local tail_exact = { [n + 1] = true }
  for i = n, 1, -1 do
    if lower:sub(i, i) == "'" then
      tail_exact[i] = tail_exact[i + 1]
    elseif i + 1 <= n and lower:sub(i + 1, i + 1) ~= "'" and tail_exact[i + 2] and dp.codes[lower:sub(i, i + 1)] then
      tail_exact[i] = true
    end
  end
  local tail = { [n + 1] = true }
  if lower:sub(n, n) ~= "'" and dp.firsts[lower:sub(n, n)] then tail[n] = true end
  for i = n, 1, -1 do
    if lower:sub(i, i) == "'" then
      tail[i] = tail[i + 1]
    elseif i + 1 <= n and lower:sub(i + 1, i + 1) ~= "'" and tail[i + 2] and dp.codes[lower:sub(i, i + 1)] then
      tail[i] = true
    end
  end
  local best_long, best_short = nil, nil
  for i = 1, n - 3 do
    if head[i] and lower:sub(i, i) ~= "'" then
      for j = math.min(n, i + MAX_WORD - 1), i + 3, -1 do
        local key = lower:sub(i, j)
        if not key:find("[;']") and tail[j + 1] then
          local has_other = (i > 1 and lower:sub(1, i - 1):find("[^']") ~= nil)
              or (j < n and lower:sub(j + 1):find("[^']") ~= nil)
          if has_other then
            local text, is_mixed, from_mem = lookup_word(key, mem)
            if text and not is_mixed then
              if #key >= 6 then
                if not best_long or #key > #best_long.key then
                  best_long = { i = i, j = j, key = key, text = text, from_mem = from_mem }
                end
                break
              elseif #key >= 4 and (tail_exact[j + 1] or from_mem) then
                -- In all-lowercase valid double-pinyin sentences, do not let 4..5-letter capitalized
                -- dictionary proper nouns (e.g. "Levi" over le'vi = 了之) or rare weight-1 words
                -- (e.g. "woes" over wo'es = 我手) hijack Chinese unless memorized.
                if from_mem or (not text:find("%u") and (word_weights[key] or 0) >= MIN_AMBIG_SHORT_WORD_WEIGHT) then
                  if not best_short or #key > #best_short.key then
                    best_short = { i = i, j = j, key = key, text = text, from_mem = from_mem }
                  end
                end
              end
            end
          end
        end
      end
    end
  end
  local chosen = best_long or best_short
  if not chosen then return nil end
  local parts = {}
  local lead_sep = (chosen.i > 1 and not lower:sub(1, chosen.i - 1):find("[^']")) and s:sub(1, chosen.i - 1) or ""
  local trail_sep = (chosen.j < n and not lower:sub(chosen.j + 1):find("[^']")) and s:sub(chosen.j + 1) or ""
  if chosen.i > 1 and lead_sep == "" then
    local p = lower:sub(1, chosen.i - 1)
    parts[#parts + 1] = { kind = "py", text = p, raw = s:sub(1, chosen.i - 1) }
  end
  local check_key = full_dp(chosen.key, dp)[1] and chosen.key or nil
  parts[#parts + 1] = {
    kind = "en",
    text = chosen.text,
    raw = lead_sep .. s:sub(chosen.i, chosen.j) .. trail_sep,
    preedit = s:sub(chosen.i, chosen.j),
    check = check_key,
    from_mem = chosen.from_mem,
  }
  if chosen.j < n and trail_sep == "" then
    local q = lower:sub(chosen.j + 1)
    parts[#parts + 1] = { kind = "py", text = q, raw = s:sub(chosen.j + 1) }
  end
  local high = best_long ~= nil or chosen.from_mem
  return parts, (high and Q_EXACT_AMBIG_STRONG or Q_EXACT_AMBIG_WEAK)
end

-- Trailing English prefix completion for incomplete English words at the end of a Chinese sentence
-- (e.g. woxxydvegefeat / woxxydvegefeatu -> 我想要这个feature).
local function trailing_completions(s, dp, mem, exclude_word)
  local n, lower = #s, s:lower()
  local pat = (dp and dp.uses_semicolon) and "^[%a';]+$" or "^[%a']+$"
  if n < 5 or n > MAX_INPUT or not s:match(pat) then return nil end
  -- If the entire input is already an exact English word (e.g. "medium"), never tear it into
  -- a Chinese prefix + trailing English completion (e.g. me + dium -> 么Diumoo).
  if not lower:find("'", 1, true) then
    local whole_en, whole_mixed = lookup_word(lower, mem)
    if whole_en and not whole_mixed then return nil end
  end
  local head_ok
  if dp then
    head_ok = { [1] = true }
    for i = 1, n do
      if head_ok[i] then
        if lower:sub(i, i) == "'" then
          head_ok[i + 1] = true
        elseif i + 1 <= n and not s:sub(i, i + 1):find("[%u']") and dp.codes[lower:sub(i, i + 1)] then
          head_ok[i + 2] = true
        end
      end
    end
  else
    head_ok = { [1] = true }
    for i = 2, n + 1 do
      if lower:sub(i - 1, i - 1) == "'" then
        if head_ok[i - 1] then head_ok[i] = true end
      else
        for len = 1, math.min(6, i - 1) do
          local raw_piece = s:sub(i - len, i - 1)
          if raw_piece:find("'", 1, true) then break end
          if head_ok[i - len] and not raw_piece:find("%u") and SYLLABLES[lower:sub(i - len, i - 1)] then
            head_ok[i] = true
            break
          end
        end
      end
    end
  end
  load_words()
  local whole_is_chinese = (not s:find("%u")) and whole_cn_with_seps(lower, dp) or false
  local max_plen = math.min(MAX_COMPLETION_PREFIX, n - 2)
  for plen = max_plen, MIN_COMPLETION_PREFIX, -1 do
    local cut = n - plen
    if head_ok[cut + 1] and lower:sub(1, cut):find("[^']") ~= nil then
      local en_raw = s:sub(cut + 1)
      local en_lower = lower:sub(cut + 1)
      if en_raw:match("^%a+$") then
        local has_upper = en_raw:find("%u") ~= nil
        local cuts_syllable = false
        if not dp and not has_upper and lower:sub(cut, cut) ~= "'" then
          local left = lower:sub(1, cut):match("[^']+$") or ""
          if #left > 0 then
            for _, syl in ipairs(last_syllables(left)) do
              if absorbs(syl, en_lower) then
                cuts_syllable = true
                break
              end
            end
          end
        end
        if not cuts_syllable then
          local looks_chinese = false
          if not has_upper then
            if whole_is_chinese then
              looks_chinese = true
            elseif dp then
              if full_dp(en_lower, dp)[1] then
                looks_chinese = true
              elseif plen == 3 and dp.codes[en_lower:sub(1, 2)] and dp.firsts[en_lower:sub(3, 3)] then
                looks_chinese = true
              elseif plen > 3 and plen % 2 == 1 and full_dp(en_lower:sub(1, plen - 1), dp)[1] and dp.firsts[en_lower:sub(plen, plen)] then
                looks_chinese = true
              end
            else
              if full_pinyin_prefix(en_lower) then
                looks_chinese = true
              end
            end
          end
          if not looks_chinese or plen >= 4 then
            local hits, seen = {}, {}
            local excl = exclude_word and exclude_word:lower() or nil
            for _, mw in ipairs(mem.list) do
              local ml = mw:lower()
              if #ml > plen and ml:sub(1, plen) == en_lower and ml ~= excl and not seen[ml] then
                seen[ml] = true
                hits[#hits + 1] = has_upper and match_case(en_raw, mw) or mw
                if #hits >= (looks_chinese and 1 or MAX_COMPLETIONS) then break end
              end
            end
            if not looks_chinese and #hits < MAX_COMPLETIONS then
              local bucket = prefix3 and prefix3[en_lower:sub(1, 3)]
              if bucket then
                for key in bucket:gmatch("%S+") do
                  if #key > plen and key:sub(1, plen) == en_lower and key ~= excl and not seen[key]
                      and (has_upper or not (mem.demoted and mem.demoted[key])) then
                    local dw = words[key]
                    if dw then
                      seen[key] = true
                      hits[#hits + 1] = has_upper and match_case(en_raw, dw) or dw
                      if #hits >= MAX_COMPLETIONS then break end
                    end
                  end
                end
              end
            end
            if #hits > 0 then
              return lower:sub(1, cut), s:sub(1, cut), en_raw, hits, looks_chinese
            end
          end
        end
      end
    end
  end
  return nil
end

-- First candidate of the pinyin translator that covers the whole piece, its type, and its formatted preedit.
local function convert(env, piece, seg)
  local segment = Segment(0, #piece)
  segment.tags = seg.tags
  local translation = env.pinyin:query(piece, segment)
  if not translation then return nil, false, nil end
  local seen = 0
  for cand in translation:iter() do
    if cand._end - cand._start == #piece then
      local pe = cand.preedit
      if not pe or pe == "" then pe = piece else pe = pe:match("^%s*(.-)%s*$") end
      return cand.text, cand.type, pe
    end
    seen = seen + 1
    if seen >= 8 then break end
  end
  return nil, false, nil
end

local function convert_cached(env, piece, seg)
  local text = env.converted[piece]
  local kind = env.converted["\0" .. piece]
  local preedit = env.converted["\1" .. piece]
  if text == nil then
    local t, k, p = convert(env, piece, seg)
    text, kind, preedit = t or false, k or false, p or false
    if env.cached >= 64 then env.converted, env.cached = {}, 0 end
    env.converted[piece], env.converted["\0" .. piece], env.converted["\1" .. piece], env.cached =
        text, kind, preedit, env.cached + 1
  end
  return text or nil, kind or false, preedit or nil
end

local function make_pinyin(env)
  if env.pinyin then return end
  env.pinyin = Component.ScriptTranslator(env.engine, "translator", "script_translator")
  if env.pinyin then env.pinyin:set_memorize_callback(function() return true end) end
end

local function init(env)
  env.converted, env.cached = {}, 0
  local schema = env.engine.schema
  local cfg = schema.config
  local id = schema.schema_id
  env.skip_schema = id == "cyime_zhuyin" or id == "double_pinyin_lxsq17"
  env.double_pinyin = cfg:get_bool("cyime_mixed_double_pinyin")
      or cfg:get_bool("cyime_rare_double_pinyin")
      or cfg:get_string("schema/input_scheme") == "double_pinyin"
      or false
  env.merged = (not env.skip_schema) and get_merged_info(schema, env.double_pinyin) or nil
  -- Custom merged-key schemas (17/18/custom layouts) lack built-in 14-key's static k14_english/cn_en_k14
  -- tables; serve dynamic merged-key English & cn_en lookup unconditionally so they match 26-key/14-key.
  local k14_en = cfg:get_string("k14_english/dictionary")
  env.custom_merged_standalone = (env.merged ~= nil)
      and (not k14_en or k14_en == "")
  local context = env.engine.context
  if not env.skip_schema and (context:get_option(OPTION) or env.custom_merged_standalone) then make_pinyin(env) end
  env.option = context.option_update_notifier:connect(function(ctx, name)
    if not env.skip_schema and name == OPTION and ctx:get_option(OPTION) then make_pinyin(env) end
  end)
  env.commit = context.commit_notifier:connect(function()
    env.converted, env.cached = {}, 0
    if context:get_property(META_PROP) ~= "" then context:set_property(META_PROP, "") end
  end)
end

local function fini(env)
  if env.option then env.option:disconnect() end
  if env.commit then env.commit:disconnect() end
end

local function render_parts(env, parts, seg)
  local out, rendered_parts = {}, {}
  local demote = false
  local has_explicit_upper = false
  for idx, part in ipairs(parts) do
    local raw = part.raw or part.text
    if part.check then
      -- Even when memorized (`from_mem`), if an all-lowercase span inside a valid Chinese sentence
      -- matches a real Chinese dictionary phrase (e.g. `name` -> 那么, `women` -> 我们, `like` -> 立刻),
      -- cap the mixed candidate at #2 so it never hijacks the natural Chinese sentence (#1).
      local _, kind = convert_cached(env, part.check, seg)
      if kind ~= "sentence" and kind ~= "completion" and kind ~= false then
        local dp_mid_short_phrase = env.double_pinyin and not part.from_mem and #part.check <= 4 and #parts >= 3
        if not dp_mid_short_phrase and (part.from_mem or env.double_pinyin or (#part.check >= 6 and kind == "user_phrase")) then
          demote = true
        else
          return nil
        end
      end
      if raw:find("%u") then has_explicit_upper = true end
      out[#out + 1] = part.text
      rendered_parts[#rendered_parts + 1] = { kind = "e", raw = raw, text = part.text, preedit = part.preedit or raw }
    elseif part.kind == "en" then
      if raw:find("%u") then has_explicit_upper = true end
      out[#out + 1] = part.text
      rendered_parts[#rendered_parts + 1] = { kind = "e", raw = raw, text = part.text, preedit = part.preedit or raw }
    else
      local trailing_seps = (idx == #parts) and (raw:match("('+)$") or "") or ""
      local query_piece = part.text:gsub("^'+", ""):gsub("'+$", "")
      if query_piece == "" then return nil end
      local text, _, cn_preedit = convert_cached(env, query_piece, seg)
      if not text then return nil end
      local disp_preedit = cn_preedit or query_piece
      if trailing_seps ~= "" and disp_preedit:sub(-1) ~= "'" then
        disp_preedit = disp_preedit .. trailing_seps
      end
      out[#out + 1] = text
      rendered_parts[#rendered_parts + 1] = { kind = "p", raw = raw, text = text, preedit = disp_preedit }
    end
  end
  return table.concat(out), demote, rendered_parts, has_explicit_upper
end

-- Check whether a merged-key signature string can be completely parsed as valid merged Chinese.
local function full_merged_cn(sig, merged, is_dp)
  local n = #sig
  local ok = { [n + 1] = true }
  if is_dp then
    local codes = merged.dp_codes
    for i = n - 1, 1, -1 do
      if ok[i + 2] and codes[sig:sub(i, i + 1)] then ok[i] = true end
    end
  else
    local syls = merged.cn_syls
    for i = n, 1, -1 do
      for len = 1, 6 do
        if i + len - 1 <= n and ok[i + len] and syls[sig:sub(i, i + len - 1)] then
          ok[i] = true
          break
        end
      end
    end
  end
  return ok
end

-- Safe mixed Chinese-English translation for merged-key schemas (built-in 14-key and custom 17/16/18-key):
-- 1) Never interrupts a valid full-span Chinese dictionary word (e.g. shibushi -> 是不是).
-- 2) Never matches 2-3 letter dictionary words (eliminates random collisions like hiv/hi).
-- 3) Matches >=5 letter dictionary words or >=4 letter user-memorized words by merged-key signature,
--    enforcing exact matches on any long-pressed / non-merged letters.
local function translate_merged(input, seg, env, merged, is_dp, mem, emit)
  local n = #input
  if n < 5 or n > MAX_INPUT or not input:match("^[%a;]+$") then return end
  -- Guard 1: if the entire input is already a Chinese dictionary phrase/user_phrase, yield nothing.
  local full_cn, full_kind = convert_cached(env, input, seg)
  if full_cn and full_kind ~= "sentence" and full_kind ~= false then return end

  ensure_merged_en_index(merged, env.engine.schema)
  local sig = encode_with_map(input, merged.map)

  -- Valid Chinese prefix / suffix split points in merged-key space.
  local head_ok = { [1] = true }
  local tail_ok = { [n + 1] = true }
  if is_dp then
    local codes, firsts = merged.dp_codes, merged.dp_firsts
    for i = 3, n + 1, 2 do
      if head_ok[i - 2] and codes[sig:sub(i - 2, i - 1)] then head_ok[i] = true end
    end
    if firsts[sig:sub(n, n)] then tail_ok[n] = true end
    for i = n - 1, 1, -1 do
      if tail_ok[i + 2] and codes[sig:sub(i, i + 1)] then tail_ok[i] = true end
    end
  else
    local syls, prefs = merged.cn_syls, merged.cn_prefixes
    for i = 2, n + 1 do
      for len = 1, math.min(6, i - 1) do
        if head_ok[i - len] and syls[sig:sub(i - len, i - 1)] then head_ok[i] = true; break end
      end
    end
    for i = n, 1, -1 do
      for len = 1, 6 do
        local j = i + len - 1
        if j > n then break end
        local piece = sig:sub(i, j)
        if (syls[piece] and tail_ok[j + 1]) or (j == n and prefs[piece]) then tail_ok[i] = true; break end
      end
    end
  end

  -- Build dynamic signature map for user-memorized English words (>=4 letters, newest first).
  local mem_sig = {}
  for _, mw in ipairs(mem.list) do
    local ml = mw:lower()
    if #ml >= 4 and ml:match("^%l+$") then
      local ms = encode_lower_with_map(ml, merged.map)
      local slot = mem_sig[ms]
      if not slot then mem_sig[ms] = { mw } else slot[#slot + 1] = mw end
    end
  end

  local best = nil
  local function consider(i, j, en_text, from_mem, span_is_cn, demote)
    local len = j - i + 1
    local score = (span_is_cn and 0 or 100) + (from_mem and 50 or 0) + len
    if not best or score > best.score then
      best = { i = i, j = j, text = en_text, from_mem = from_mem, demote = demote, score = score }
    end
  end

  for i = 1, n - 3 do
    if head_ok[i] then
      for j = math.min(n, i + MAX_WORD - 1), i + 3, -1 do
        if tail_ok[j + 1] and (i > 1 or j < n) then
          local raw_span = input:sub(i, j)
          if not raw_span:find(";", 1, true) then
            local sig_span = sig:sub(i, j)
            local len = j - i + 1
            local matched_text, from_mem = nil, false
            local mlist = mem_sig[sig_span]
            if mlist then
              for _, mw in ipairs(mlist) do
                if matches_merged_exact(mw:lower(), raw_span, merged) then
                  matched_text, from_mem = mw, true
                  break
                end
              end
            end
            if not matched_text and len >= 5 then
              local dlist = merged.en_index[sig_span]
              if dlist then
                for _, key in ipairs(dlist) do
                  if matches_merged_exact(key, raw_span, merged) then
                    matched_text = words[key]
                    break
                  end
                end
              end
            end
            if matched_text then
              if not merged.uses_upper and raw_span:find("%u") then
                matched_text = match_case(raw_span, matched_text)
              end
              local span_is_cn = full_merged_cn(sig_span, merged, is_dp)[1] == true
              if not span_is_cn then
                consider(i, j, matched_text, from_mem, false, false)
              elseif from_mem then
                local _, kind = convert_cached(env, raw_span, seg)
                local demote = (kind ~= "sentence" and kind ~= false)
                consider(i, j, matched_text, true, true, demote)
              elseif len >= 6 then
                local _, kind = convert_cached(env, raw_span, seg)
                if kind == "sentence" or kind == false then
                  consider(i, j, matched_text, false, true, true)
                end
              end
            end
          end
        end
      end
    end
  end

  local matched_tail_word = nil
  if best then
    local out, rparts = {}, {}
    local ok_render = true
    if best.i > 1 then
      local p_raw = input:sub(1, best.i - 1)
      local p_cn, _, p_pe = convert_cached(env, p_raw, seg)
      if not p_cn then ok_render = false else
        out[#out + 1] = p_cn
        rparts[#rparts + 1] = { kind = "p", raw = p_raw, text = p_cn, preedit = p_pe or p_raw }
      end
    end
    if ok_render then
      local e_raw = input:sub(best.i, best.j)
      out[#out + 1] = best.text
      rparts[#rparts + 1] = { kind = "e", raw = e_raw, text = best.text, preedit = e_raw }
      if best.j < n then
        local q_raw = input:sub(best.j + 1)
        local q_cn, _, q_pe = convert_cached(env, q_raw, seg)
        if not q_cn then ok_render = false else
          out[#out + 1] = q_cn
          rparts[#rparts + 1] = { kind = "p", raw = q_raw, text = q_cn, preedit = q_pe or q_raw }
        end
      end
    end
    if ok_render then
      local q = best.demote and Q_EXACT_AMBIG_WEAK or Q_EXACT_NON_CN
      emit(table.concat(out), q, rparts)
      if best.j == n then matched_tail_word = best.text end
    end
  end

  -- Trailing 4+ letter English prefix completion on merged keys (e.g. 我想用feat -> 我想用feature).
  local max_plen = math.min(MAX_COMPLETION_PREFIX, n - 2)
  local excl = matched_tail_word and matched_tail_word:lower() or nil
  for plen = max_plen, MIN_MERGED_COMPLETION_PREFIX, -1 do
    local cut = n - plen
    if head_ok[cut + 1] then
      local en_raw = input:sub(cut + 1)
      if not en_raw:find(";", 1, true) then
        local en_sig = sig:sub(cut + 1)
        local span_is_cn = full_merged_cn(en_sig, merged, is_dp)[1] == true
        local hits, seen = {}, {}
        for _, mw in ipairs(mem.list) do
          local ml = mw:lower()
          if #ml > plen and ml ~= excl and not seen[ml]
              and encode_lower_with_map(ml:sub(1, plen), merged.map) == en_sig
              and matches_merged_exact(ml:sub(1, plen), en_raw, merged) then
            seen[ml] = true
            hits[#hits + 1] = (not merged.uses_upper and en_raw:find("%u")) and match_case(en_raw, mw) or mw
            if #hits >= (span_is_cn and 1 or MAX_COMPLETIONS) then break end
          end
        end
        if not span_is_cn and #hits < MAX_COMPLETIONS then
          local bucket = merged.prefix4 and merged.prefix4[en_sig:sub(1, 4)]
          if bucket then
            for _, key in ipairs(bucket) do
              if #key > plen and key ~= excl and not seen[key]
                  and encode_lower_with_map(key:sub(1, plen), merged.map) == en_sig
                  and matches_merged_exact(key:sub(1, plen), en_raw, merged) then
                local dw = words[key]
                if dw then
                  seen[key] = true
                  hits[#hits + 1] = (not merged.uses_upper and en_raw:find("%u")) and match_case(en_raw, dw) or dw
                  if #hits >= MAX_COMPLETIONS then break end
                end
              end
            end
          end
        end
        if #hits > 0 then
          local p_raw = input:sub(1, cut)
          local cn, _, p_pe = convert_cached(env, p_raw, seg)
          if cn then
            local q = span_is_cn and Q_COMPLETION_AMBIG or Q_COMPLETION_CLEAR
            for idx = 1, math.min(MAX_COMPLETIONS, #hits) do
              local w = hits[idx]
              emit(cn .. w, q - (idx - 1) * 0.1, {
                { kind = "p", raw = p_raw, text = cn, preedit = p_pe or p_raw },
                { kind = "e", raw = en_raw, text = w, preedit = en_raw },
              })
            end
          end
          break
        end
      end
    end
  end
end

-- Build mixed preedit: Chinese parts keep their native syllable separators and boundaries adjacent
-- to English words use a single space as well, so pinyinPreviewText renders every segment boundary
-- with unified `'` separators while keeping each English word intact without internal `'`.
local function build_mixed_preedit(rendered_parts)
  if not rendered_parts or #rendered_parts == 0 then return nil end
  local buf = {}
  for i = 1, #rendered_parts do
    local rp = rendered_parts[i]
    local pe = rp.preedit or rp.raw
    if pe and pe ~= "" then
      pe = pe:match("^%s*(.-)%s*$")
      if pe ~= "" then
        if #buf > 0 then
          buf[#buf + 1] = " "
        end
        buf[#buf + 1] = pe
      end
    end
  end
  return #buf > 0 and table.concat(buf) or nil
end

-- Dynamic standalone English (good, nice, English, perfect) & cn_en (哆啦A梦, B站, T恤) lookup
-- for custom merged-key schemas that do not have static 14-key k14_english/cn_en_k14 tables.
local function translate_custom_merged_standalone(input, seg, env, merged, is_dp, mem, emit)
  if env.engine.context:get_option("cyime_english_candidates_off") then return end
  local n = #input
  if n < 2 or n > MAX_WORD or not input:match("^[%a;]+$") then return end
  ensure_merged_cn_en_index(merged, env.engine.schema)
  local sig = encode_with_map(input, merged.map)
  local full_cn, full_kind = convert_cached(env, input, seg)
  local has_cn_word = (full_cn ~= nil and full_kind ~= "sentence" and full_kind ~= "completion" and full_kind ~= false)
  local span_is_cn = full_merged_cn(sig, merged, is_dp)[1] == true
  local emitted_lower = {}

  -- 1) Mixed cn_en exact matches (哆啦A梦, B站, T恤, etc.).
  local cn_en_list = merged.cn_en_exact and merged.cn_en_exact[sig]
  if cn_en_list then
    local count = 0
    for _, entry in ipairs(cn_en_list) do
      if matches_merged_exact(entry.code, input, merged) then
        local q = (has_cn_word and Q_EXACT_AMBIG_STRONG or Q_EXACT_NON_CN) - count * 0.1
        emit(entry.text, q, nil)
        count = count + 1
        if count >= 2 then break end
      end
    end
  end

  if n < 3 or input:find(";", 1, true) then return end

  ensure_merged_en_index(merged, env.engine.schema)

  -- 2) Exact standalone English words (user memory first, then frequency-ranked cyime_english/en_dicts).
  local exact_hits = {}
  for _, mw in ipairs(mem.list) do
    local ml = mw:lower()
    if #ml == n and not emitted_lower[ml]
        and encode_lower_with_map(ml, merged.map) == sig
        and matches_merged_exact(ml, input, merged) then
      emitted_lower[ml] = true
      local disp = (not merged.uses_upper and input:find("%u")) and match_case(input, mw) or mw
      exact_hits[#exact_hits + 1] = { text = disp, from_mem = true }
      if #exact_hits >= 2 then break end
    end
  end
  if #exact_hits < 2 then
    local bucket = n >= 5 and merged.en_index[sig] or merged.en_short[sig]
    if bucket then
      for _, key in ipairs(bucket) do
        if not emitted_lower[key] and matches_merged_exact(key, input, merged) then
          local dw = en_display[key] or words[key]
          if dw then
            emitted_lower[key] = true
            local disp = (not merged.uses_upper and input:find("%u")) and match_case(input, dw) or dw
            exact_hits[#exact_hits + 1] = { text = disp, from_mem = false }
            if #exact_hits >= 2 then break end
          end
        end
      end
    end
  end
  for idx, hit in ipairs(exact_hits) do
    local q
    if not span_is_cn and not has_cn_word then
      q = Q_EXACT_NON_CN
    elseif hit.from_mem or (n >= 5 and not has_cn_word) then
      q = Q_EXACT_AMBIG_STRONG
    else
      q = Q_EXACT_AMBIG_WEAK
    end
    emit(hit.text, q - (idx - 1) * 0.1, nil)
  end

  -- 3) Prefix completions for 4+ typed keys (engl -> English, perf -> perfect), strictly capped behind #1.
  if n >= MIN_MERGED_COMPLETION_PREFIX and n <= MAX_COMPLETION_PREFIX then
    local comp_count = 0
    for _, mw in ipairs(mem.list) do
      local ml = mw:lower()
      if #ml > n and not emitted_lower[ml]
          and encode_lower_with_map(ml:sub(1, n), merged.map) == sig
          and matches_merged_exact(ml:sub(1, n), input, merged) then
        emitted_lower[ml] = true
        local disp = (not merged.uses_upper and input:find("%u")) and match_case(input, mw) or mw
        emit(disp, Q_COMPLETION_AMBIG - comp_count * 0.1, nil)
        comp_count = comp_count + 1
        if comp_count >= MAX_COMPLETIONS then break end
      end
    end
    if comp_count < MAX_COMPLETIONS then
      local bucket = merged.prefix4 and merged.prefix4[sig:sub(1, 4)]
      if bucket then
        for _, key in ipairs(bucket) do
          if #key > n and not emitted_lower[key]
              and encode_lower_with_map(key:sub(1, n), merged.map) == sig
              and matches_merged_exact(key:sub(1, n), input, merged) then
            local dw = en_display[key] or words[key]
            if dw then
              emitted_lower[key] = true
              local disp = (not merged.uses_upper and input:find("%u")) and match_case(input, dw) or dw
              emit(disp, Q_COMPLETION_AMBIG - comp_count * 0.1, nil)
              comp_count = comp_count + 1
              if comp_count >= MAX_COMPLETIONS then break end
            end
          end
        end
      end
    end
  end
end

-- Lossless fallback for double-pinyin schemas with direct/indirect auxiliary codes (e.g. Wanxiang Pro Shoudao):
-- Only called when standard 2-key split() already returned nil and the user explicitly typed uppercase letters
-- as English anchors (e.g. daklBvjxkfjv, daklBvj/xkfjv, daxklBvjxl -> 打开B站看番剧 / 打开B站).
-- Validates each non-uppercase Chinese chunk directly via env.pinyin:query(), leaving all built-in schemas untouched.
local function explicit_upper_english(s, lower, i, j, mem)
  local span = s:sub(i, j)
  if span:find("[^%a]") then return nil end
  if span:match("^%u%u+$") then return span end
  local key = lower:sub(i, j)
  local text, is_mixed, from_mem
  if #key == 2 then
    if mem.map[key] then
      text = mem.map[key]
      from_mem = true
    else
      text = SHORT_WORDS[key]
      from_mem = false
    end
  elseif #key >= 3 then
    text, is_mixed, from_mem = lookup_word(key, mem, true)
  end
  if not text then return nil end
  if #key == 3 and not THREE_LETTER[key] and not text:match("^%u%u%u$") and not is_mixed and not from_mem then
    return nil
  end
  if is_mixed then return text end
  if text:lower() == key then return span end
  return text
end

local function split_dp_with_explicit_upper_aux(s, mem, env, seg)
  local n = #s
  if n < 3 or n > MAX_INPUT then return nil end
  local first = s:sub(1, 1)
  if first == "/" or first == "`" or s:match("^U[0-9a-f]+$") then return nil end
  if not s:match("^[%w';/]+$") then return nil end
  if not s:find("%u") or not s:find("%l") then return nil end
  local lower = s:lower()
  local next_upper = {}
  local nu = n + 1
  for i = n, 1, -1 do
    if s:sub(i, i):match("%u") then nu = i end
    next_upper[i] = nu
  end
  -- Precompute positions that can legitimately start a Chinese chunk (start of string, after `'`,
  -- after an uppercase run, or after a capitalized English word) to avoid O(N) redundant Rime queries
  -- from every interior character of a lowercase suffix.
  local can_start_py = { [1] = true }
  for u = 1, n do
    local uch = s:sub(u, u)
    if uch == "'" then
      if u + 1 <= n then can_start_py[u + 1] = true end
    elseif uch:match("%u") then
      if u + 1 <= n then can_start_py[u + 1] = true end
      for j = u + 1, math.min(n, u + MAX_WORD - 1) do
        if not s:sub(j, j):match("%a") then break end
        if explicit_upper_english(s, lower, u, j, mem) then
          if j + 1 <= n then can_start_py[j + 1] = true end
        end
      end
    end
  end
  local best = { [n + 1] = { cost = { 0, 0 } } }
  local function better2(a, b)
    if a[1] ~= b[1] then return a[1] < b[1] end
    return a[2] < b[2]
  end
  for i = n, 1, -1 do
    local b = nil
    local function try(cost, step, tail)
      if not b or better2(cost, b.cost) then b = { cost = cost, step = step, tail = tail } end
    end
    local ch = s:sub(i, i)
    if ch == "'" then
      local nxt = best[i + 1]
      if nxt then
        try({ nxt.cost[1], nxt.cost[2] }, { kind = "sep", text = "'", raw = "'" }, i + 1)
      end
    elseif ch:match("%u") then
      -- 1) Maximal contiguous all-caps run (AI, DNA, CPU).
      if i + 1 <= n and s:sub(i + 1, i + 1):match("%u") then
        local u_end = i + 1
        while u_end < n and s:sub(u_end + 1, u_end + 1):match("%u") do u_end = u_end + 1 end
        local nxt = best[u_end + 1]
        if nxt then
          local span = s:sub(i, u_end)
          try({ nxt.cost[1] + 1, nxt.cost[2] - (u_end - i + 1) },
              { kind = "en", text = span, raw = span, key = lower:sub(i, u_end) }, u_end + 1)
        end
      end
      -- 2) Capitalized dictionary/memory English word (Code, Gemini, App).
      for j = i + 1, math.min(n, i + MAX_WORD - 1) do
        if not s:sub(j, j):match("%a") then break end
        local nxt = best[j + 1]
        if nxt then
          local text = explicit_upper_english(s, lower, i, j, mem)
          if text then
            try({ nxt.cost[1] + 1, nxt.cost[2] - (j - i + 1) },
                { kind = "en", text = text, raw = s:sub(i, j), key = lower:sub(i, j) }, j + 1)
          end
        end
      end
      -- 3) Single explicit uppercase letter (B, T, U, C, A); +2 tie-break lets real multi-letter words win.
      local nxt = best[i + 1]
      if nxt and not (nxt.step and nxt.step.kind == "en") then
        try({ nxt.cost[1] + 1, nxt.cost[2] + 2 },
            { kind = "en", text = ch, raw = ch, key = lower:sub(i, i) }, i + 1)
      end
    elseif can_start_py[i] then
      -- Non-uppercase chunk up to the next uppercase letter (or end): validate directly with active schema translator.
      local chunk_end = next_upper[i] - 1
      local nxt = best[chunk_end + 1]
      if nxt and chunk_end >= i then
        local raw_chunk = s:sub(i, chunk_end)
        local query_piece = raw_chunk:gsub("^'+", ""):gsub("'+$", "")
        if query_piece ~= "" and query_piece:find("%l") then
          local cn = convert_cached(env, query_piece, seg)
          if cn then
            try({ nxt.cost[1], nxt.cost[2] },
                { kind = "py", text = query_piece, raw = raw_chunk, whole = true }, chunk_end + 1)
          end
        end
      end
    end
    best[i] = b
  end
  if not best[1] or best[1].cost[1] == 0 then return nil end
  local parts, i, py_count = {}, 1, 0
  local pending_sep_raw = ""
  while i <= n do
    local step = best[i].step
    if step.kind == "sep" then
      if #parts > 0 and parts[#parts].kind == "py" then
        parts[#parts].text = parts[#parts].text .. "'"
        parts[#parts].raw = parts[#parts].raw .. "'"
      else
        pending_sep_raw = pending_sep_raw .. "'"
      end
    else
      if step.kind == "py" then py_count = py_count + 1 end
      if step.kind == "py" and #parts > 0 and parts[#parts].kind == "py" then
        parts[#parts].text = parts[#parts].text .. step.text
        parts[#parts].raw = parts[#parts].raw .. pending_sep_raw .. step.raw
        pending_sep_raw = ""
      else
        parts[#parts + 1] = {
          kind = step.kind,
          text = step.text,
          raw = pending_sep_raw .. step.raw,
          key = step.key,
        }
        pending_sep_raw = ""
      end
    end
    i = best[i].tail
  end
  if pending_sep_raw ~= "" and #parts > 0 then
    parts[#parts].raw = parts[#parts].raw .. pending_sep_raw
  end
  if py_count == 0 then return nil end
  return parts
end

local function translator(input, seg, env)
  if env.skip_schema then return end
  local mixed_on = env.engine.context:get_option(OPTION)
  if not mixed_on and not env.custom_merged_standalone then return end
  if not env.pinyin then return end
  local min_len = env.custom_merged_standalone and 2 or 3
  if #input < min_len or #input > MAX_INPUT then
    local ctx = env.engine.context
    if ctx:get_property(META_PROP) ~= "" then ctx:set_property(META_PROP, "") end
    return
  end
  env.engine.context:set_property(META_PROP, "")
  local mem = load_memory(env.engine.context)
  local yielded, meta_entries = {}, {}
  local function emit(text, quality, rendered_parts)
    if not text or yielded[text] then return end
    yielded[text] = true
    if rendered_parts and #rendered_parts > 0 then
      local specs = {}
      for i = 1, #rendered_parts do
        local rp = rendered_parts[i]
        specs[i] = rp.kind .. ":" .. tostring(#rp.raw) .. ":" .. tostring(#rp.text)
      end
      meta_entries[#meta_entries + 1] = text .. "\30" .. table.concat(specs, ",")
      -- Publish metadata BEFORE yield(cand) so lazy first-screen fetches immediately see
      -- the yielded candidate's segment spans even when the coroutine pauses inside yield().
      env.engine.context:set_property(META_PROP, input .. "\29" .. table.concat(meta_entries, "\28"))
    end
    local cand = Candidate("mixed", seg.start, seg._end, text, "")
    local pe = build_mixed_preedit(rendered_parts)
    if pe then cand.preedit = pe end
    cand.quality = quality
    yield(cand)
  end

  if env.merged then
    if env.custom_merged_standalone then
      translate_custom_merged_standalone(input, seg, env, env.merged, env.double_pinyin, mem, emit)
    end
    if mixed_on then
      translate_merged(input, seg, env, env.merged, env.double_pinyin, mem, emit)
    end
    if #meta_entries == 0 then env.engine.context:set_property(META_PROP, "") end
    return
  end

  local dp = env.double_pinyin and get_dp_table(env.engine.schema) or nil
  active_schema_mixed = env.double_pinyin and get_schema_mixed_words(env.engine.schema) or nil
  local parts = split(input, dp, mem)
  local base_quality = Q_EXACT_NON_CN
  if not parts and dp and input:find("%u") then
    parts = split_dp_with_explicit_upper_aux(input, mem, env, seg)
  end
  if not parts then
    if dp then
      parts, base_quality = dp_pinyin_word(input, dp, mem)
    else
      parts, base_quality = pinyin_word(input, mem)
    end
  end

  local matched_tail_word = nil
  if parts then
    local rendered, demote, rparts, has_explicit_upper = render_parts(env, parts, seg)
    if rendered then
      local q = has_explicit_upper and Q_EXPLICIT_UPPER or (demote and Q_EXACT_AMBIG_WEAK or base_quality)
      emit(rendered, q, rparts)
      local last = parts[#parts]
      if last and last.kind == "en" then
        matched_tail_word = last.text
        -- When the matched English word starts with "de" + another word (e.g. debug = de + bug),
        -- also offer "...的bug" right below so both "我要debug" and "我的bug" are immediately selectable.
        -- Skip if the user explicitly capitalized the leading 'D' (e.g. woDebug -> keep 我Debug clearly ahead).
        local lk = last.key or last.text:lower()
        local last_raw = last.raw or last.text
        if #parts >= 2 and #lk >= 5 and lk:sub(1, 2) == "de" and not last_raw:sub(1, 1):match("%u") then
          local rest_w = lookup_word(lk:sub(3), mem)
          local prev = parts[#parts - 1]
          if rest_w and prev.kind == "py" then
            local alt_parts = {}
            for k = 1, #parts - 2 do alt_parts[#alt_parts + 1] = parts[k] end
            alt_parts[#alt_parts + 1] = { kind = "py", text = prev.text .. "de", raw = (prev.raw or prev.text) .. last_raw:sub(1, 2) }
            alt_parts[#alt_parts + 1] = { kind = "en", text = rest_w, raw = last_raw:sub(3) }
            local alt_text, _, alt_rparts = render_parts(env, alt_parts, seg)
            if alt_text then emit(alt_text, q - 0.2, alt_rparts) end
          end
        end
      end
    end
  end

  -- Trailing English prefix completion (e.g. woxxydvegefeat -> 我想要这个feature; wodegemi -> 我的Gemini).
  -- Skip when split() already matched a sentence ending in Chinese pinyin (e.g. zhegeBUGnihao).
  local skip_trailing_completion = parts ~= nil and #parts > 0 and parts[#parts].kind == "py"
  local py_prefix, py_raw, en_raw, completions, ambiguous_cn = nil, nil, nil, nil, nil
  if not skip_trailing_completion then
    py_prefix, py_raw, en_raw, completions, ambiguous_cn = trailing_completions(input, dp, mem, matched_tail_word)
  end
  if py_prefix and completions then
    local query_prefix = py_prefix:gsub("^'+", ""):gsub("'+$", "")
    local cn, _, cn_preedit = query_prefix ~= "" and convert_cached(env, query_prefix, seg) or nil
    if cn then
      local limit = MAX_COMPLETIONS
      local q = ambiguous_cn and Q_COMPLETION_AMBIG or Q_COMPLETION_CLEAR
      for idx = 1, math.min(limit, #completions) do
        local w = completions[idx]
        emit(cn .. w, q - (idx - 1) * 0.1, {
          { kind = "p", raw = py_raw, text = cn, preedit = cn_preedit or query_prefix },
          { kind = "e", raw = en_raw, text = w, preedit = en_raw },
        })
      end
    end
  end

  if #meta_entries == 0 then env.engine.context:set_property(META_PROP, "") end
end

return { init = init, func = translator, fini = fini }
