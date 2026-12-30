--[[
  CyIME：记住自己打的英文词（Obsidian）。
  中文 26 键里回车上屏的英文字母串由输入法记到用户目录的 cyime_en_memory.txt（一行一个，按打的大小写，新的在后，
  见 EnglishWordMemory.kt）；空格或点选上屏、拼写与所打字母相同（不分大小写）且带大写的英文词（打 Obsidian 选了
  词库的 Obsidian）由这里记下，无痕时不记。词库里没有也能再打出来：
  - 输入与记住的词相同（打了大写时大小写也要相同）：打了大写或首选本来就是英文时放第一位，否则放第五位，
    前四个候选不动（回车也会上屏拼音字母，nihao、shi 被记住后不能挤到你好、是前面）。
  - 输入是记住的词的开头（3 个字母起；英文单词方案只打英文，2 个字母起，#465）：同样的规则放第三位或前四个之后，最近打过的优先，最多两个。
  输入不是纯字母或文件里没有对应词时不做任何事。
  字母后面接着点的数字（Abc123，2026-11-25 他问）由输入法连起来记（EnglishWordMemory.kt），打 abc 照样补全出来；选它上屏时
  这里把它挪到最新。
  打了大写、前四个候选里有和所打一模一样的（打 Abc，词库是 ABC、Abc）：第一次打也把它放第一位，空格、数字上屏不再变成 ABC。
  长按删除过的词库英文词（cyime_en_demoted.txt，小写一行一个，见 EnglishWordMemory.kt；2026-11-13 删不掉的英文首选）：
  只打小写时排到前四个候选之后；打了大写照常。再选它上屏就从文件里去掉，回到原位。
--]]
local FILE = "/cyime_en_memory.txt"
local FREQ_FILE = "/cyime_en_memory_freq.txt"
local DEMOTED_FILE = "/cyime_en_demoted.txt"
local MAX_PREFIX = 2
local MAX_ENCODED_EXACT = 2
-- Same limit and compaction as EnglishWordMemory.kt: past twice the limit the file is rewritten with the
-- latest spelling of each word, the newest MAX_WORDS kept.
local MAX_WORDS = 2000

local T9_MAP = {
    a = "2", b = "2", c = "2", d = "3", e = "3", f = "3", g = "4", h = "4", i = "4",
    j = "5", k = "5", l = "5", m = "6", n = "6", o = "6", p = "7", q = "7", r = "7", s = "7",
    t = "8", u = "8", v = "8", w = "9", x = "9", y = "9", z = "9",
    ["0"] = "0", ["1"] = "1", ["2"] = "2", ["3"] = "3", ["4"] = "4",
    ["5"] = "5", ["6"] = "6", ["7"] = "7", ["8"] = "8", ["9"] = "9",
}

local K14_MAP = {
    q = "Q", w = "Q", e = "E", r = "E", t = "T", y = "T", u = "U", i = "U", o = "O", p = "O",
    a = "A", s = "A", d = "D", f = "D", g = "G", h = "G", j = "J", k = "J", l = "l",
    z = "Z", x = "Z", c = "C", v = "C", b = "B", n = "B", m = "m",
}

local function schema_mode(schema_id)
    if not schema_id then return "qwerty" end
    if schema_id == "t9_pinyin" or schema_id:sub(-3) == "_t9" then return "t9" end
    if schema_id == "pinyin_14jian" or schema_id:sub(-7) == "_14jian" then return "k14" end
    return "qwerty"
end

local function match_encoded_prefix(word, code, mode)
    if #word < #code then return false end
    local wl = word:lower()
    if mode == "t9" then
        for i = 1, #code do
            if T9_MAP[wl:sub(i, i)] ~= code:sub(i, i) then return false end
        end
        return true
    elseif mode == "k14" then
        for i = 1, #code do
            local cc = code:sub(i, i)
            local wc = wl:sub(i, i)
            if cc >= "a" and cc <= "z" then
                if wc ~= cc then return false end
            else
                if K14_MAP[wc] ~= cc then return false end
            end
        end
        return true
    end
    return false
end

local cache = {
    key = nil,
    words = {},
    idx = { exact_exact = {}, exact_lower = {}, prefix2_exact = {}, prefix2_lower = {}, prefix3_exact = {}, prefix3_lower = {} },
    checked_at = -1,
    rev = nil,
}
local freq_cache = { key = nil, counts = {}, order = {}, checked_at = -1, rev = nil }
local current_rev = ""

local function build_word_index(words)
    local idx = {
        exact_exact = {}, exact_lower = {},
        prefix2_exact = {}, prefix2_lower = {},
        prefix3_exact = {}, prefix3_lower = {},
    }
    local seen = {}
    for i = #words, 1, -1 do
        local w = words[i]
        if not seen[w] then
            seen[w] = true
            idx.exact_exact[w] = true
            local lw = w:lower()
            if not idx.exact_lower[lw] then idx.exact_lower[lw] = w end
            if #w >= 2 then
                local p2e = w:sub(1, 2)
                local b2e = idx.prefix2_exact[p2e]
                if not b2e then b2e = {}; idx.prefix2_exact[p2e] = b2e end
                b2e[#b2e + 1] = w
                local p2l = lw:sub(1, 2)
                local b2l = idx.prefix2_lower[p2l]
                if not b2l then b2l = {}; idx.prefix2_lower[p2l] = b2l end
                b2l[#b2l + 1] = w
            end
            if #w >= 3 then
                local p3e = w:sub(1, 3)
                local b3e = idx.prefix3_exact[p3e]
                if not b3e then b3e = {}; idx.prefix3_exact[p3e] = b3e end
                b3e[#b3e + 1] = w
                local p3l = lw:sub(1, 3)
                local b3l = idx.prefix3_lower[p3l]
                if not b3l then b3l = {}; idx.prefix3_lower[p3l] = b3l end
                b3l[#b3l + 1] = w
            end
        end
    end
    return idx
end

local function cache_fresh(c)
    local now = (os and os.time and os.time()) or 0
    return c.rev == current_rev and c.checked_at >= 0 and now >= c.checked_at and (now - c.checked_at) < 2
end

local function mark_checked(c)
    c.rev = current_rev
    c.checked_at = (os and os.time and os.time()) or 0
end

local function read_all(path)
    local f = io.open(path, "r")
    if not f then return nil end
    local raw = f:read("*a") or ""
    f:close()
    return raw
end

local function write_atomic(path, write_fn)
    local tmp = path .. "." .. tostring(math.floor(os.clock() * 1000000)) .. ".tmp"
    local f = io.open(tmp, "w")
    if not f then return false end
    local ok = write_fn(f)
    local closed = f:close()
    if not ok or not closed then
        os.remove(tmp)
        return false
    end
    if not os.rename(tmp, path) then
        os.remove(tmp)
        return false
    end
    return true
end

local function load_words(force)
    if not force and cache_fresh(cache) then return cache.words end
    local dir = rime_api and rime_api.get_user_data_dir and rime_api.get_user_data_dir()
    if not dir then return {} end
    -- 全量内容对比缓存：文件上限 2000 词（~16KB），原地改大小写（如 gemini -> Gemini）字节数和末尾不变时也能可靠重载。
    local raw = read_all(dir .. FILE)
    mark_checked(cache)
    if not raw then
        cache.key, cache.words = nil, {}
        cache.idx = build_word_index(cache.words)
        return cache.words
    end
    if raw ~= cache.key then
        local words = {}
        for line in raw:gmatch("[^\r\n]+") do
            local w = line:match("^%s*(%a+%d*)%s*$")
            if w then words[#words + 1] = w end
        end
        cache.key, cache.words = raw, words
        cache.idx = build_word_index(words)
    end
    return cache.words
end

local demoted_cache = { key = nil, words = {}, checked_at = -1, rev = nil }

-- Lowercase words the user pushed back; re-read on _cyime_en_mem_rev bump or every 2s.
local function load_demoted(force)
    if not force and cache_fresh(demoted_cache) then return demoted_cache.words end
    local dir = rime_api and rime_api.get_user_data_dir and rime_api.get_user_data_dir()
    if not dir then return {} end
    local raw = read_all(dir .. DEMOTED_FILE)
    mark_checked(demoted_cache)
    if not raw then
        demoted_cache.key, demoted_cache.words = nil, {}
        return demoted_cache.words
    end
    if raw ~= demoted_cache.key then
        local words = {}
        for line in raw:gmatch("[^\r\n]+") do
            local w = line:match("^%s*(%a+)%s*$")
            if w then words[w:lower()] = true end
        end
        demoted_cache.key, demoted_cache.words = raw, words
    end
    return demoted_cache.words
end

-- A pushed-back word picked again comes back: it leaves the file.
local function undemote(word)
    local dir = rime_api and rime_api.get_user_data_dir and rime_api.get_user_data_dir()
    if not dir or not load_demoted(true)[word:lower()] then return end
    local f = io.open(dir .. DEMOTED_FILE, "r")
    if not f then return end
    local kept = {}
    for line in f:lines() do
        local w = line:match("^%s*(%a+)%s*$")
        if w and w:lower() ~= word:lower() then kept[#kept + 1] = w end
    end
    f:close()
    local written = write_atomic(dir .. DEMOTED_FILE, function(out)
        for _, w in ipairs(kept) do
            if not out:write(w, "\n") then return false end
        end
        return true
    end)
    if written then
        demoted_cache.key = nil
        demoted_cache.checked_at = -1
    end
end

-- Typed capitals, or an English first candidate, mean English is wanted: the word may lead. Otherwise the first
-- four candidates (Chinese words, the date for rq, …) keep their places.
local function english_first(cand, upper)
    return upper or (cand ~= nil and cand.text:match("^%a[%a%p ]*$") ~= nil)
end

-- A committed English word the user typed with capitals is remembered as spelled (Obsidian), so typing obsidian
-- offers it again. Enter on raw letters is remembered by the app (EnglishWordMemory.kt).
local function remember(word)
    local dir = rime_api and rime_api.get_user_data_dir and rime_api.get_user_data_dir()
    if not dir then return end
    local words = load_words(true)
    if words[#words] == word then return end
    if #words < MAX_WORDS * 2 then
        local f = io.open(dir .. FILE, "a")
        if f then
            local ok = f:write(word, "\n")
            local closed = f:close()
            if ok and closed then
                cache.key = nil
                cache.checked_at = -1
            end
        end
        return
    end
    local kept, seen = {}, {}
    for i = #words + 1, 1, -1 do
        local w = words[i] or word
        if not seen[w] and #kept < MAX_WORDS then
            seen[w] = true
            kept[#kept + 1] = w
        end
    end
    local written = write_atomic(dir .. FILE, function(f)
        for i = #kept, 1, -1 do
            if not f:write(kept[i], "\n") then return false end
        end
        return true
    end)
    if written then
        cache.key = nil
        cache.checked_at = -1
    end
end

local function load_freq(force)
    if not force and cache_fresh(freq_cache) then return freq_cache.counts end
    local dir = rime_api and rime_api.get_user_data_dir and rime_api.get_user_data_dir()
    if not dir then return freq_cache.counts end
    local raw = read_all(dir .. FREQ_FILE)
    mark_checked(freq_cache)
    if not raw then
        freq_cache.key, freq_cache.counts, freq_cache.order = nil, {}, {}
        return freq_cache.counts
    end
    if raw ~= freq_cache.key then
        local counts, order = {}, {}
        for line in raw:gmatch("[^\r\n]+") do
            local w, c = line:match("^%s*(%a+%d*)%s+(%d+)%s*$")
            if w and c then
                local lw = w:lower()
                if not counts[lw] then order[#order + 1] = lw end
                counts[lw] = math.min(999, tonumber(c) or 0)
            end
        end
        freq_cache.key, freq_cache.counts, freq_cache.order = raw, counts, order
    end
    return freq_cache.counts
end

local function bump_freq(word)
    local dir = rime_api and rime_api.get_user_data_dir and rime_api.get_user_data_dir()
    if not dir then return end
    local lw = word:lower()
    if not lw:match("^%a+%d*$") then return end
    local counts = load_freq(true)
    local next_count = math.min(999, (counts[lw] or 0) + 1)
    local order = {}
    for _, k in ipairs(freq_cache.order) do
        if k ~= lw and counts[k] and counts[k] > 0 then order[#order + 1] = k end
    end
    order[#order + 1] = lw
    if #order > MAX_WORDS then
        local trimmed = {}
        for i = #order - MAX_WORDS + 1, #order do trimmed[#trimmed + 1] = order[i] end
        order = trimmed
    end
    local written = write_atomic(dir .. FREQ_FILE, function(f)
        for _, k in ipairs(order) do
            local c = (k == lw) and next_count or counts[k]
            if c and c > 0 then
                if not f:write(k, "\t", c, "\n") then return false end
            end
        end
        return true
    end)
    if not written then return end
    counts[lw] = next_count
    freq_cache.order = order
    freq_cache.key = nil
    freq_cache.checked_at = -1
    return next_count
end

local function has_exact_word(word)
    for _, w in ipairs(load_words()) do
        if w == word then return true end
    end
    return false
end

local function has_word_ignore_case(word)
    local lw = word:lower()
    for _, w in ipairs(load_words()) do
        if w:lower() == lw then return true end
    end
    return false
end

local function init(env)
    local mode = schema_mode(env.engine.schema and env.engine.schema.schema_id)
    env.commit_connection = env.engine.context.commit_notifier:connect(function(ctx)
        -- 全局无痕/私密会话不得改写任何永久偏好（包括撤销降权），必须在最前面拦截。
        if ctx:get_option("_cyime_incognito") then return end
        local text, input = ctx:get_commit_text(), ctx.input
        if mode ~= "qwerty" then
            -- 九键 / 14 键再次选到被降权的内置英文词时恢复原位（个人大写变体不顺带撤销内置小写词降权）。
            if text:match("^%a+$") and not (text:find("%u") and has_exact_word(text)) then
                undemote(text)
            end
            -- 九键 / 14 键点选个人记忆里的英文词后刷新顺位与频次，越用越靠前。
            if #text >= 2 and #text <= 52 and text:match("^%a+%d*$") and #input >= 2 and
                has_exact_word(text) and match_encoded_prefix(text, input, mode) then
                remember(text)
                bump_freq(text)
            end
            return
        end
        -- 删过的内置小写词再选它就回到原位；但选个人记忆里带大写的变体（如 Gemini）
        -- 不顺带撤销内置小写词（如 gemini）的降权。
        if text:match("^%a+$") and not (text:find("%u") and has_exact_word(text)) then
            undemote(text)
        end
        if #text >= 2 and #text <= 40 and text:match("^%a+$") and text:find("%u") and #input >= 2 and input:match("^%a+$") and text:lower():sub(1, #input) == input:lower() then
            -- 大写字母已经直接上屏、这里只是后半截（如 P 后面的 ayPal）：不是一个词，不写入个人记忆也不计频。
            local before = ctx:get_property("cyime_left_context") or ""
            if not (before:match("%u$") and not before:match("%w%u$") and text:match("^%l")) then
                remember(text)
                bump_freq(text)
            end
        elseif #text >= 2 and #text <= 52 and text:match("^%a+%d*$") then
            local tl = text:lower()
            local il = input:lower()
            -- 仅精确拼写命中个人记忆时刷新顺位与频次，避免误选内置小写 gemini 覆写个人大写 Gemini。
            if #il >= 2 and tl:sub(1, #il) == il and has_exact_word(text) then
                remember(text)
                bump_freq(text)
            elseif #text >= 4 and #text <= 40 and text:match("^%l+$") and text == input and not has_word_ignore_case(text) then
                -- 高频点选的内置小写英文词（如 neon）：累计精确点选 2 次后转正进入个人记忆，便于整句混输优先识别。
                local count = bump_freq(text)
                if count and count >= 2 then
                    remember(text)
                end
            end
        end
    end)
end

local function fini(env)
    if env.commit_connection then env.commit_connection:disconnect() end
end

local function emit_remembered_encoded(input, env, yield, mode)
    local ctx = env.engine.context
    if ctx:get_option("cyime_english_candidates_off") then
        for cand in input:iter() do yield(cand) end
        return
    end
    local comp = ctx.composition
    local seg = comp and not comp:empty() and comp:back() or nil
    if seg and seg.start > 0 then
        for cand in input:iter() do yield(cand) end
        return
    end
    local code = ctx.input
    local valid = (mode == "t9" and #code >= 2 and #code <= 40 and code:match("^[2-9][0-9]*$") ~= nil) or
        (mode == "k14" and #code >= 2 and #code <= 40 and code:match("^[a-zQETUOADGJZCB]+$") ~= nil)
    if not valid then
        for cand in input:iter() do yield(cand) end
        return
    end
    local words = load_words()
    if #words == 0 then
        for cand in input:iter() do yield(cand) end
        return
    end
    local exacts, prefixes, seen = {}, {}, {}
    for i = #words, 1, -1 do
        local w = words[i]
        if not seen[w] and match_encoded_prefix(w, code, mode) then
            seen[w] = true
            if #w == #code then
                if #exacts < MAX_ENCODED_EXACT then exacts[#exacts + 1] = w end
            elseif #code >= 4 and #prefixes < MAX_PREFIX then
                prefixes[#prefixes + 1] = w
            end
        end
    end
    if #exacts == 0 and #prefixes == 0 then
        for cand in input:iter() do yield(cand) end
        return
    end

    local freq = load_freq()
    local head, rest_started = {}, false
    local function emit_head()
        local chinese_partial = (head[1] == nil) or ((head[1]._end or #code) < #code)
        local chinese_sentence = head[1] ~= nil and head[1].type == "sentence"
        local out, inserted = {}, {}
        local function add(text)
            if inserted[text] then return end
            inserted[text] = true
            out[#out + 1] = Candidate("cyime_en", 0, #code, text, "")
        end
        local slots = {}
        local exact_slot = nil
        if #exacts > 0 then
            local exact_count = freq[exacts[1]:lower()] or 0
            if #code >= 4 then
                if exact_count >= 2 or chinese_partial or (exact_count >= 1 and chinese_sentence) then
                    exact_slot = 1
                elseif exact_count >= 1 then
                    exact_slot = 2
                else
                    exact_slot = 5
                end
            else
                if exact_count >= 5 then
                    exact_slot = 2
                else
                    exact_slot = 5
                end
            end
            slots[exact_slot] = exacts
        end
        if #prefixes > 0 then
            local top_prefix_count = freq[prefixes[1]:lower()] or 0
            local prefix_slot = top_prefix_count >= 3 and 4 or 7
            if exact_slot and prefix_slot >= exact_slot and prefix_slot < exact_slot + #exacts then
                prefix_slot = exact_slot + #exacts
            end
            slots[prefix_slot] = prefixes
        end
        local pos, i = 1, 1
        while i <= #head or next(slots) do
            if slots[pos] then
                for _, text in ipairs(slots[pos]) do add(text) end
                slots[pos] = nil
            elseif i <= #head then
                if not inserted[head[i].text] then out[#out + 1] = head[i] end
                i = i + 1
            else
                local keys = {}
                for k in pairs(slots) do keys[#keys + 1] = k end
                table.sort(keys)
                for _, k in ipairs(keys) do
                    for _, text in ipairs(slots[k]) do add(text) end
                    slots[k] = nil
                end
            end
            pos = #out + 1
        end
        for _, cand in ipairs(out) do yield(cand) end
        return inserted
    end

    local inserted
    for cand in input:iter() do
        if rest_started then
            if not inserted[cand.text] then yield(cand) end
        else
            head[#head + 1] = cand
            if #head >= 4 then
                inserted = emit_head()
                rest_started = true
            end
        end
    end
    if not rest_started then emit_head() end
end

local function remembered_order(input, env, yield)
    local mode = schema_mode(env.engine.schema and env.engine.schema.schema_id)
    if mode ~= "qwerty" then
        emit_remembered_encoded(input, env, yield, mode)
        return
    end
    local code = env.engine.context.input
    if #code < 2 or #code > 40 or not code:match("^%a+$") then
        for cand in input:iter() do yield(cand) end
        return
    end
    load_words()
    local freq = load_freq()
    local idx = cache.idx
    local lower = code:lower()
    -- Typed capitals spell the word: KFC does not bring back a remembered lowercase kfc.
    local upper = code:find("%u") ~= nil
    local typed = upper and code or lower
    local exact = upper and (idx.exact_exact[code] and code or nil) or idx.exact_lower[lower]
    local prefixes = {}
    -- Chinese 26 keys wait for 3 letters (two are mostly pinyin); the English words schema only types English.
    local min_prefix = env.engine.schema.schema_id == "cyime_english" and 2 or 3
    if #lower >= min_prefix then
        local bucket
        if min_prefix == 2 then
            bucket = upper and idx.prefix2_exact[typed:sub(1, 2)] or idx.prefix2_lower[lower:sub(1, 2)]
        else
            bucket = upper and idx.prefix3_exact[typed:sub(1, 3)] or idx.prefix3_lower[lower:sub(1, 3)]
        end
        if bucket then
            for i = 1, #bucket do
                local w = bucket[i]
                local lw = upper and w or w:lower()
                if lw ~= typed and lw:sub(1, #typed) == typed then
                    prefixes[#prefixes + 1] = w
                    if #prefixes >= MAX_PREFIX then break end
                end
            end
        end
    end
    -- Typed capitals: a candidate spelled exactly as typed may still lead (below), remembered or not.
    if not exact and #prefixes == 0 and not upper then
        for cand in input:iter() do yield(cand) end
        return
    end

    local head, rest_started = {}, false
    local function emit_head()
        local en_first = english_first(head[1], upper)
        -- 中文首候选没能覆盖全部字母（例如双拼输入 astra 时首候选只匹配了前 1~2 个字母）：
        -- 说明这不是有效中文整词，命中已记忆的英文词可直接提前。
        local chinese_partial = (head[1] == nil) or ((head[1]._end or #code) < #code)
        -- Abc typed, the dictionary has ABC before Abc: the one spelled as typed goes first, first time too.
        local own
        if not exact and upper and #code >= 2 then
            for _, cand in ipairs(head) do
                if cand.text == code then exact, own = code, cand break end
            end
        end
        local out, inserted = {}, {}
        local function add(text)
            if inserted[text] then return end
            inserted[text] = true
            out[#out + 1] = (own and own.text == text) and own or Candidate("cyime_en", 0, #code, text, "")
        end
        local slots = {}
        local exact_slot = nil
        if exact then
            local exact_count = freq[exact:lower()] or 0
            if en_first then
                exact_slot = 1
            elseif #code >= 4 then
                local chinese_sentence = head[1] ~= nil and head[1].type == "sentence"
                if exact_count >= 2 or chinese_partial or (exact_count >= 1 and chinese_sentence) then
                    exact_slot = 1
                elseif exact_count >= 1 then
                    exact_slot = 2
                else
                    exact_slot = 5
                end
            else
                -- 2~3 字母短串极易撞中文常用编码：高频或中文不完整匹配时放第 2 位，不抢空格首位。
                if exact_count >= 5 or chinese_partial then
                    exact_slot = 2
                else
                    exact_slot = 5
                end
            end
            slots[exact_slot] = { exact }
        end
        if #prefixes > 0 then
            local top_prefix_count = freq[prefixes[1]:lower()] or 0
            local prefix_slot
            if en_first then
                prefix_slot = 3
            elseif #lower >= 3 and top_prefix_count >= 3 then
                prefix_slot = 3
            else
                prefix_slot = 7
            end
            if slots[prefix_slot] then prefix_slot = prefix_slot + 1 end
            slots[prefix_slot] = prefixes
        end
        local pos, i = 1, 1
        while i <= #head or next(slots) do
            if slots[pos] then
                for _, text in ipairs(slots[pos]) do add(text) end
                slots[pos] = nil
            elseif i <= #head then
                if not inserted[head[i].text] then out[#out + 1] = head[i] end
                i = i + 1
            else
                -- Fewer candidates than the slot: the remaining words follow.
                local keys = {}
                for k in pairs(slots) do keys[#keys + 1] = k end
                table.sort(keys)
                for _, k in ipairs(keys) do
                    for _, text in ipairs(slots[k]) do add(text) end
                    slots[k] = nil
                end
            end
            pos = #out + 1
        end
        for _, cand in ipairs(out) do yield(cand) end
        return inserted
    end

    local inserted
    for cand in input:iter() do
        if rest_started then
            if not inserted[cand.text] then yield(cand) end
        else
            head[#head + 1] = cand
            if #head >= 4 then
                inserted = emit_head()
                rest_started = true
            end
        end
    end
    if not rest_started then emit_head() end
end

-- Pushed-back dictionary English words (lowercase input only) wait until four other candidates have gone out; when
-- the input itself is such a word (mean), its English completions (means, meaning) wait too, or one of them led.
local function cyime_en_memory(input, env)
    local ctx = env.engine and env.engine.context
    current_rev = (ctx and ctx.get_property and ctx:get_property("_cyime_en_mem_rev")) or ""
    local schema_id = env.engine.schema and env.engine.schema.schema_id
    local mode = schema_mode(schema_id)
    local code = env.engine.context.input
    local check_demoted = schema_id ~= "cyime_english" and (
        (mode == "qwerty" and code:match("^%l+$") ~= nil) or
        (mode == "t9" and code:match("^[2-9][0-9]*$") ~= nil) or
        (mode == "k14" and code:match("^[a-zQETUOADGJZCB]+$") ~= nil)
    )
    local demoted = check_demoted and load_demoted() or nil
    if not demoted or next(demoted) == nil then
        remembered_order(input, env, yield)
        return
    end
    local held, emitted = {}, 0
    local typed_demoted = mode == "qwerty" and demoted[code] == true
    local function emit(cand)
        -- 个人记忆注入的候选（type == "cyime_en"，例如个人大写 Gemini）不受内置词降权列表压制。
        local lower = cand.type ~= "cyime_en" and cand.text:match("^%a+$") and cand.text:lower()
        if emitted < 4 and lower and (demoted[lower] or (typed_demoted and lower:sub(1, #code) == code)) then
            held[#held + 1] = cand
            return
        end
        yield(cand)
        emitted = emitted + 1
        if emitted == 4 then
            for _, h in ipairs(held) do yield(h) end
            held = {}
        end
    end
    remembered_order(input, env, emit)
    for _, h in ipairs(held) do yield(h) end
end

local function tags_match(seg, env)
    local ctx = env.engine and env.engine.context
    current_rev = (ctx and ctx.get_property and ctx:get_property("_cyime_en_mem_rev")) or ""
    local schema_id = env.engine.schema and env.engine.schema.schema_id
    local mode = schema_mode(schema_id)
    if mode ~= "qwerty" then return true end
    local code = ctx and ctx.input or ""
    if schema_id ~= "cyime_english" and code:match("^%l+$") ~= nil then
        local demoted = load_demoted()
        if demoted and next(demoted) ~= nil then return true end
    end
    if #code < 2 or #code > 40 or not code:match("^%a+$") then return false end
    if code:find("%u") ~= nil then return true end
    load_words()
    local idx = cache.idx
    if idx.exact_lower[code] then return true end
    local min_prefix = schema_id == "cyime_english" and 2 or 3
    if #code >= min_prefix then
        local bucket = min_prefix == 2 and idx.prefix2_lower[code:sub(1, 2)] or idx.prefix3_lower[code:sub(1, 3)]
        if bucket then
            if #code == min_prefix then return true end
            for i = 1, #bucket do
                local lw = bucket[i]:lower()
                if lw ~= code and lw:sub(1, #code) == code then return true end
            end
        end
    end
    return false
end

return { init = init, func = cyime_en_memory, tags_match = tags_match, fini = fini }
