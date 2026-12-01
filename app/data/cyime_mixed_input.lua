--[[
  CyIME：中文 26 键全拼 & 内置双拼（含首道/小鹤/自然码等）整句中英混输（开关 cyime_mixed_input）。
  - 全拼：woxiangyaozhegefeature → 我想要这个feature；nihaohelloshijie → 你好hello世界。
  - 双拼（方案带 cyime_mixed_double_pinyin: true）：按当前方案 speller/algebra 动态算出合法双拼编码表，
    woxxydvegefeature（首道双拼）→ 我想要这个feature。
  - 支持末尾英文 3 字母以上前缀补全（woxxydvegefeat → 1.我想要这个feat / 2.我想要这个feature；
    woxxydvegefeatu → 1.我想要这个feature），优先命中个人英文记忆库 cyime_en_memory.txt。
  - 修复复数（features/bugs/apps）与高频 de-/re- 英文词（debug/review/design/default/return…）被误拦的问题。
  - 混输候选只覆盖整段输入；拼音段用不学习的主翻译器副本查询，选中混输候选不污染中文用户词库。
--]]
local OPTION = "cyime_mixed_input"
local MAX_INPUT = 48
local MAX_WORD = 20
local MIN_COMPLETION_PREFIX = 3
local MAX_COMPLETION_PREFIX = 12
local MAX_COMPLETIONS = 2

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
  local forms = {}
  for syllable in pairs(SYLLABLES) do forms[#forms + 1] = syllable end
  local algebra = schema.config:get_list("speller/algebra")
  for i = 0, (algebra and algebra.size or 0) - 1 do
    local rule = algebra:get_value_at(i).value
    local kind, parts, tagged = rule_parts(rule)
    local merged_key = kind == "derive" and parts[2] and parts[2]:match("%u")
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
    if #code == 2 and not code:find("[%s'%u]") then
      dp.codes[code] = true
      dp.firsts[code:sub(1, 1)] = true
      if code:find(";", 1, true) then dp.uses_semicolon = true end
    end
  end
  dp_cache[id] = dp
  return dp
end

-- User English memory (cyime_en_memory.txt): reloaded when file content changes.
local mem_cache = { raw = nil, map = {}, list = {} }
local function load_memory()
  local dir = rime_api and rime_api.get_user_data_dir and rime_api.get_user_data_dir()
  if not dir then return mem_cache end
  local f = io.open(dir .. "/cyime_en_memory.txt", "r")
  if not f then
    mem_cache.raw, mem_cache.map, mem_cache.list = nil, {}, {}
    return mem_cache
  end
  local raw = f:read("*a") or ""
  f:close()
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
  return mem_cache
end

local words        -- lowercase spelling → dictionary text; loaded once per Lua state
local mixed_words = {}  -- the cn_en part of words
local prefix3      -- 3-letter prefix → space-separated candidate keys (short first)
local function load_words()
  if words then return words end
  words = {}
  local dir = rime_api.get_shared_data_dir() .. "/en_dicts/"
  local user = rime_api.get_user_data_dir() .. "/en_dicts/"
  local buckets = {}
  local bucket_seen = {}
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
            if #key >= 4 and not bucket_seen[key] then
              bucket_seen[key] = true
              local p3 = key:sub(1, 3)
              local b = buckets[p3]
              if not b then b = {}; buckets[p3] = b end
              b[#b + 1] = key
            end
          end
        elseif line == "..." or line == "...\r" then
          body = true
        end
      end
      f:close()
    end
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
  -- Mixed words of the cn_en table (打call, DNA检测) also count as one English word inside a sentence.
  local f = io.open(dir .. "cn_en.txt", "r") or io.open(user .. "cn_en.txt", "r")
  if f then
    for line in f:lines() do
      local text, code = line:match("^([^\t#][^\t]*)\t(%a+)$")
      if text and #code <= MAX_WORD and not words[code:lower()] then
        words[code:lower()] = text
        mixed_words[code:lower()] = true
      end
    end
    f:close()
  end
  return words
end

local function lookup_word(key, mem)
  local mw = mem.map[key]
  if mw then return mw, false, true end
  local dw = load_words()[key]
  if dw then return dw, mixed_words[key] == true, false end
  return nil, false, false
end

-- English span s:sub(i, j): a dictionary/memory word, or a run of capitals typed on purpose (DNA).
-- Words that are themselves valid full Chinese codes in the active scheme are left to pinyin_word / dp_pinyin_word.
local function english(s, lower, i, j, n, full_from, dp, mem)
  local span = s:sub(i, j)
  if span:find(";", 1, true) then return nil end
  if span:match("^%u%u+$") then return span, false end
  local key = lower:sub(i, j)
  local text, is_mixed, from_mem
  if #key == 2 then
    text = mem.map[key] or SHORT_WORDS[key]
    from_mem = mem.map[key] ~= nil
  elseif #key >= 3 then
    text, is_mixed, from_mem = lookup_word(key, mem)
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

-- Best split of the input into Chinese (full pinyin or double pinyin) and English words.
local function split(s, dp, mem)
  local n, lower = #s, s:lower()
  local pat = (dp and dp.uses_semicolon) and "^[%a;]+$" or "^%a+$"
  if n < 3 or n > MAX_INPUT or not s:match(pat) then return nil end
  local whole_cn = dp and full_dp(lower, dp) or full_pinyin(lower)
  if whole_cn[1] and not s:find("%u") then return nil end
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
    if dp then
      -- Double pinyin: 2 keys per syllable, optional 1-key unfinished initial at end.
      if i + 1 <= n then
        local pair, nxt = lower:sub(i, i + 1), best[i + 2]
        if nxt and not s:sub(i, i + 1):find("%u") and dp.codes[pair] then
          local c = nxt.cost
          try({ c[1], c[2], c[3] }, { kind = "py", text = pair, whole = true }, i + 2)
        end
      end
      if i == n then
        local ch = lower:sub(i, i)
        if not s:sub(i, i):find("%u") and dp.firsts[ch] then
          try({ 1, 0, 0 }, { kind = "py", text = ch, whole = false }, n + 1)
        end
      end
    else
      for len = 1, 6 do
        local j = i + len - 1
        if j > n then break end
        local syl, nxt = lower:sub(i, j), best[j + 1]
        if nxt and not s:sub(i, j):find("%u") and (SYLLABLES[syl] or (j == n and PREFIXES[syl])) then
          local c = nxt.cost
          local zero = SYLLABLES[syl] and syl:match("^[aoe]") and nxt.step and nxt.step.kind == "en"
          try({ c[1] + (SYLLABLES[syl] and 0 or len), c[2], c[3] + (zero and ZERO_INITIAL or 0) },
              { kind = "py", text = syl, whole = SYLLABLES[syl], zero = zero and true }, j + 1)
        end
      end
    end
    for j = i + 1, math.min(n, i + MAX_WORD - 1) do
      local nxt = best[j + 1]
      if nxt then
        local text = english(s, lower, i, j, n, full_from, dp, mem)
        if text then
          local c = nxt.cost
          local zero = (not dp) and nxt.step and nxt.step.kind == "py" and nxt.step.whole and nxt.step.text:match("^[aoe]")
          try({ c[1], c[2] + 1, c[3] - (j - i + 1) + (zero and ZERO_INITIAL or 0) },
              { kind = "en", text = text, key = lower:sub(i, j) }, j + 1)
        end
      end
    end
    best[i] = b
  end
  if not best[1] or best[1].cost[2] == 0 then return nil end
  local parts, i, whole = {}, 1, 0
  while i <= n do
    local step = best[i].step
    if step.kind == "py" and step.whole and (dp or not step.text:match("^[aoe]")) then whole = whole + 1 end
    if step.kind == "py" and #parts > 0 and parts[#parts].kind == "py" then
      parts[#parts].text = parts[#parts].text .. step.text
    else
      parts[#parts + 1] = { kind = step.kind, text = step.text, key = step.key }
    end
    i = best[i].tail
  end
  if whole == 0 then return nil end
  return parts
end

-- Full-pinyin sentence that happens to contain an English word that is also valid full pinyin (meeting = me'e'ting).
local function pinyin_word(s, mem)
  local n, lower = #s, s:lower()
  if n < 6 or n > MAX_INPUT or not s:match("^%l+$") then return nil end
  local head = { [1] = true }
  for i = 2, n + 1 do
    for len = 1, math.min(6, i - 1) do
      if head[i - len] and SYLLABLES[lower:sub(i - len, i - 1)] then head[i] = true; break end
    end
  end
  local tail = { [n + 1] = true }
  for i = n, 1, -1 do
    for len = 1, 6 do
      local j = i + len - 1
      if j > n then break end
      local syl = lower:sub(i, j)
      if (SYLLABLES[syl] and tail[j + 1]) or (j == n and PREFIXES[syl]) then tail[i] = true; break end
    end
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
  local function cuts(i, j, key)
    if i > 1 then
      for _, syl in ipairs(last_syllables(lower, i - 1)) do
        if absorbs(syl, key) then return true end
      end
    end
    if j < n then
      for _, syl in ipairs(last_syllables(key)) do
        if absorbs(syl, lower:sub(j + 1)) then return true end
      end
    end
    return false
  end
  local best = nil
  for i = 1, n do
    if head[i] then
      for j = n, i + 3, -1 do
        local key = lower:sub(i, j)
        local text, is_mixed, from_mem = lookup_word(key, mem)
        if j - i + 1 <= MAX_WORD and tail[j + 1] and (i > 1 or j < n) and text and not is_mixed
            and SYLLABLES[key] == nil and full_pinyin(key)[1] and (not best or #key > #best.key)
            and not cuts(i, j, key) then
          best = { i = i, j = j, key = key, text = text, from_mem = from_mem }
          break
        end
      end
    end
  end
  if not best then return nil end
  local parts = {}
  if best.i > 1 then parts[#parts + 1] = { kind = "py", text = lower:sub(1, best.i - 1) } end
  parts[#parts + 1] = { kind = "en", text = best.text, check = best.key, from_mem = best.from_mem }
  if best.j < n then parts[#parts + 1] = { kind = "py", text = lower:sub(best.j + 1) } end
  return parts, 1000
end

-- Double-pinyin sentence that happens to be 100% valid 2-key DP pairs, yet contains a real English word
-- (e.g. wodegemini, woxxydvegemodule, woxxydvegedemo). 6+ letters (or user-memorized 4+ letter words)
-- take #1 (quality 1000); non-memorized 4-letter trailing words stay at #2 (quality 0) so 2-char Chinese
-- phrases like ta+ll (他来 = tall) never lose #1.
local function dp_pinyin_word(s, dp, mem)
  local n, lower = #s, s:lower()
  local pat = dp.uses_semicolon and "^[%l;]+$" or "^%l+$"
  if n < 6 or n > MAX_INPUT or not s:match(pat) then return nil end
  local head = { [1] = true }
  for i = 3, n + 1, 2 do
    if head[i - 2] and dp.codes[lower:sub(i - 2, i - 1)] then head[i] = true end
  end
  local tail = { [n + 1] = true }
  if dp.firsts[lower:sub(n, n)] then tail[n] = true end
  for i = n - 1, 1, -1 do
    if tail[i + 2] and dp.codes[lower:sub(i, i + 1)] then tail[i] = true end
  end
  local best_long, best_short = nil, nil
  for i = 1, n - 3, 2 do
    if head[i] then
      for j = math.min(n, i + MAX_WORD - 1), i + 3, -1 do
        local key = lower:sub(i, j)
        if not key:find(";", 1, true) and tail[j + 1] and (i > 1 or j < n) then
          local text, is_mixed, from_mem = lookup_word(key, mem)
          if text and not is_mixed and full_dp(key, dp)[1] then
            if #key >= 6 then
              if not best_long or #key > #best_long.key then
                best_long = { i = i, j = j, key = key, text = text, from_mem = from_mem }
              end
              break
            elseif #key >= 4 then
              if not best_short or #key > #best_short.key then
                best_short = { i = i, j = j, key = key, text = text, from_mem = from_mem }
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
  if chosen.i > 1 then parts[#parts + 1] = { kind = "py", text = lower:sub(1, chosen.i - 1) } end
  parts[#parts + 1] = { kind = "en", text = chosen.text, check = chosen.key, from_mem = chosen.from_mem }
  if chosen.j < n then parts[#parts + 1] = { kind = "py", text = lower:sub(chosen.j + 1) } end
  local high = best_long ~= nil or chosen.from_mem
  return parts, (high and 1000 or 0)
end

-- Apply typed leading capitalization to a completion word (e.g. Featu -> Feature, FEATU -> FEATURE).
local function match_case(typed, word)
  if typed:match("^%u+$") then return word:upper() end
  if typed:sub(1, 1):match("%u") and word:sub(1, 1):match("%l") then
    return word:sub(1, 1):upper() .. word:sub(2)
  end
  return word
end

-- Trailing English prefix completion for incomplete English words at the end of a Chinese sentence
-- (e.g. woxxydvegefeat / woxxydvegefeatu -> 我想要这个feature).
local function trailing_completions(s, dp, mem, exclude_word)
  local n, lower = #s, s:lower()
  local pat = (dp and dp.uses_semicolon) and "^[%a;]+$" or "^%a+$"
  if n < 5 or n > MAX_INPUT or not s:match(pat) then return nil end
  local head_ok
  if dp then
    head_ok = { [1] = true }
    for i = 3, n + 1, 2 do
      if head_ok[i - 2] and not s:sub(i - 2, i - 1):find("%u") and dp.codes[lower:sub(i - 2, i - 1)] then
        head_ok[i] = true
      end
    end
  else
    head_ok = { [1] = true }
    for i = 2, n + 1 do
      for len = 1, math.min(6, i - 1) do
        if head_ok[i - len] and not s:sub(i - len, i - 1):find("%u") and SYLLABLES[lower:sub(i - len, i - 1)] then
          head_ok[i] = true
          break
        end
      end
    end
  end
  load_words()
  local max_plen = math.min(MAX_COMPLETION_PREFIX, n - 2)
  for plen = max_plen, MIN_COMPLETION_PREFIX, -1 do
    local cut = n - plen
    if head_ok[cut + 1] then
      local en_raw = s:sub(cut + 1)
      local en_lower = lower:sub(cut + 1)
      if en_raw:match("^%a+$") then
        local has_upper = en_raw:find("%u") ~= nil
        local looks_chinese = false
        if not has_upper then
          if dp then
            if full_dp(en_lower, dp)[1] then
              looks_chinese = true
            elseif plen == 3 and dp.codes[en_lower:sub(1, 2)] and dp.firsts[en_lower:sub(3, 3)] then
              looks_chinese = true
            elseif plen > 3 and plen % 2 == 1 and full_dp(en_lower:sub(1, plen - 1), dp)[1] and dp.firsts[en_lower:sub(plen, plen)] then
              looks_chinese = true
            end
          else
            if full_pinyin(en_lower)[1] or PREFIXES[en_lower] then
              looks_chinese = true
            end
          end
        end
        if not looks_chinese or plen >= 4 then
          local hits, seen = {}, {}
          local excl = exclude_word and exclude_word:lower() or nil
          -- 1. User memory words first (newest first); allowed even when prefix looks Chinese (4+ chars, e.g. wodegemi -> 我的Gemini)
          for _, mw in ipairs(mem.list) do
            local ml = mw:lower()
            if #ml > plen and ml:sub(1, plen) == en_lower and ml ~= excl and not seen[ml] then
              seen[ml] = true
              hits[#hits + 1] = has_upper and match_case(en_raw, mw) or mw
              if #hits >= (looks_chinese and 1 or MAX_COMPLETIONS) then break end
            end
          end
          -- 2. Built-in English dictionary bucket (only when prefix does NOT look like valid Chinese)
          if not looks_chinese and #hits < MAX_COMPLETIONS then
            local bucket = prefix3 and prefix3[en_lower:sub(1, 3)]
            if bucket then
              for key in bucket:gmatch("%S+") do
                if #key > plen and key:sub(1, plen) == en_lower and key ~= excl and not seen[key] then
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
            return lower:sub(1, cut), hits, looks_chinese
          end
        end
      end
    end
  end
  return nil
end

-- First candidate of the pinyin translator that covers the whole piece, and its type.
local function convert(env, piece, seg)
  local segment = Segment(0, #piece)
  segment.tags = seg.tags
  local translation = env.pinyin:query(piece, segment)
  if not translation then return nil end
  local seen = 0
  for cand in translation:iter() do
    if cand._end - cand._start == #piece then return cand.text, cand.type end
    seen = seen + 1
    if seen >= 8 then break end
  end
  return nil
end

local function convert_cached(env, piece, seg)
  local text = env.converted[piece]
  if text == nil then
    text = convert(env, piece, seg) or false
    if env.cached >= 64 then env.converted, env.cached = {}, 0 end
    env.converted[piece], env.cached = text, env.cached + 1
  end
  return text or nil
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
  env.skip_schema = cfg:get_bool("cyime_rare_merged_keys") or schema.schema_id == "double_pinyin_lxsq17"
      or schema.schema_id:find("_custom_pinyin_", 1, true) ~= nil
  env.double_pinyin = cfg:get_bool("cyime_mixed_double_pinyin") or cfg:get_bool("cyime_rare_double_pinyin") or false
  local context = env.engine.context
  if not env.skip_schema and context:get_option(OPTION) then make_pinyin(env) end
  env.option = context.option_update_notifier:connect(function(ctx, name)
    if not env.skip_schema and name == OPTION and ctx:get_option(OPTION) then make_pinyin(env) end
  end)
  env.commit = context.commit_notifier:connect(function()
    env.converted, env.cached = {}, 0
  end)
end

local function fini(env)
  if env.option then env.option:disconnect() end
  if env.commit then env.commit:disconnect() end
end

local function render_parts(env, parts, seg)
  local out = {}
  local demote = false
  for _, part in ipairs(parts) do
    if part.check then
      if not part.from_mem then
        local kind = env.converted["\0" .. part.check]
        if kind == nil then
          local _, k = convert(env, part.check, seg)
          kind = k or false
          env.converted["\0" .. part.check], env.cached = kind, env.cached + 1
        end
        if kind ~= "sentence" and kind ~= false then
          -- In double pinyin, many common 4-letter English words collide with obscure 2-char
          -- Chinese dictionary words (e.g. love = lo+ve = 裸着/落着 in Shoudao). Keep Chinese #1,
          -- and offer the mixed candidate right behind it (quality = 0) instead of dropping it.
          if env.double_pinyin or (#part.check >= 6 and kind == "user_phrase") then
            demote = true
          else
            return nil
          end
        end
      end
      out[#out + 1] = part.text
    elseif part.kind == "en" then
      out[#out + 1] = part.text
    else
      local text = convert_cached(env, part.text, seg)
      if not text then return nil end
      out[#out + 1] = text
    end
  end
  return table.concat(out), demote
end

local function translator(input, seg, env)
  if env.skip_schema or not env.engine.context:get_option(OPTION) then return end
  if not env.pinyin then return end
  local dp = env.double_pinyin and get_dp_table(env.engine.schema) or nil
  local mem = load_memory()
  local yielded = {}
  local function emit(text, quality)
    if not text or yielded[text] then return end
    yielded[text] = true
    local cand = Candidate("mixed", seg.start, seg._end, text, "")
    cand.quality = quality
    yield(cand)
  end

  local parts = split(input, dp, mem)
  local base_quality = 1000
  if not parts then
    if dp then
      parts, base_quality = dp_pinyin_word(input, dp, mem)
    else
      parts, base_quality = pinyin_word(input, mem)
    end
  end

  local matched_tail_word = nil
  if parts then
    local rendered, demote = render_parts(env, parts, seg)
    if rendered then
      local q = demote and 0 or base_quality
      emit(rendered, q)
      local last = parts[#parts]
      if last and last.kind == "en" then
        matched_tail_word = last.text
        -- When the matched English word starts with "de" + another word (e.g. debug = de + bug),
        -- also offer "...的bug" right below so both "我要debug" and "我的bug" are immediately selectable.
        local lk = last.key or last.text:lower()
        if #parts >= 2 and #lk >= 5 and lk:sub(1, 2) == "de" then
          local rest_w = lookup_word(lk:sub(3), mem)
          local prev = parts[#parts - 1]
          if rest_w and prev.kind == "py" then
            local alt_parts = {}
            for k = 1, #parts - 2 do alt_parts[#alt_parts + 1] = parts[k] end
            alt_parts[#alt_parts + 1] = { kind = "py", text = prev.text .. "de" }
            alt_parts[#alt_parts + 1] = { kind = "en", text = rest_w }
            local alt_text = render_parts(env, alt_parts, seg)
            if alt_text then emit(alt_text, q - 2) end
          end
        end
      end
    end
  end

  -- Trailing English prefix completion (e.g. woxxydvegefeat -> 我想要这个feature; wodegemi -> 我的Gemini).
  local py_prefix, completions, ambiguous_cn = trailing_completions(input, dp, mem, matched_tail_word)
  if py_prefix and completions then
    local cn = convert_cached(env, py_prefix, seg)
    if cn then
      local limit = MAX_COMPLETIONS
      local q = ambiguous_cn and 0 or (matched_tail_word and 999 or 1000)
      for idx = 1, math.min(limit, #completions) do
        emit(cn .. completions[idx], q - (idx - 1))
      end
    end
  end
end

return { init = init, func = translator, fini = fini }
