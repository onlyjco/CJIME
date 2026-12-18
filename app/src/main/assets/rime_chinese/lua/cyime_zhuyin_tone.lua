-- 注音方案的声调：词库不分声调，打了声调的字要对得上。
-- 候选的 preedit 按音节分好（ㄕㄨㄟˋ ㄈㄨˊ），一个音节对一个字；打了第一到第四声的音节，
-- 字的读音里没有这个声调（稅負 的 負 没有 ˊ）就排到声调都对得上的候选后面。轻声、没打声调的音节不管；
-- 字的声调表（cyime_zhuyin_tones.lua，小麦注音 BPMFBase 生成）里没有的字也不管。
-- 只重排前 100 个候选，后面的照原样跟上；字数和音节数对不上（英文、符号）的候选不动。
local LIMIT = 100
local TONES = require("cyime_zhuyin_tones")
local MARKS = { ["ˉ"] = "1", ["ˊ"] = "2", ["ˇ"] = "3", ["ˋ"] = "4" }

-- 一简多繁且各正体声调不同的 79 个简体字声调并集（由 OpenCC STCharacters.txt 与 cyime_zhuyin_tones.lua 导出）。
-- 简体输出时用户实际看到的是原简体字（如「我干的」），不能因 OpenCC 误转成无四声的「我乾的」而误杀声调。
local SIMP_MULTI_TONES = {
  ["12"] = "于仆厘吃哗夫折挨苔蝎跖",
  ["123"] = "卜只曲",
  ["124"] = "亘佣呆夹干糊",
  ["13"] = "发征杆膻里钫",
  ["134"] = "哄当恶绷钻",
  ["14"] = "具冲占吁咽坯并庵戚扇据杠症纤背胜脏赝适",
  ["23"] = "沈蒙虫",
  ["234"] = "卷种累",
  ["24"] = "借划别叶同宁旋术朴檗玩腊蚝镎闲",
  ["34"] = "了尽斗柜耇舍谷采",
}

local allowed = {}
for tones, chars in pairs(TONES) do
  for _, cp in utf8.codes(chars) do allowed[utf8.char(cp)] = tones end
end

local simp_allowed = {}
for tones, chars in pairs(SIMP_MULTI_TONES) do
  for _, cp in utf8.codes(chars) do simp_allowed[utf8.char(cp)] = tones end
end

-- 简体模式优先保留词库原词（计划 → 計畫），避免从台湾写法往返转换成「计画」。
-- 若词库原词就是繁体，后续的简体滤镜会转换。声调筛选始终看正体候选。
-- 只退回转正体那一层：表情、符号（开心 → 😄、加号 → +）也是 simplified 类型，退回去就又变成「开心」「加号」了。
-- 转正体是一字对一字，原词是汉字的位置还是汉字；表情、符号不是。
local function is_han(cp)
  return (cp >= 0x3400 and cp <= 0x9FFF) or (cp >= 0xF900 and cp <= 0xFAFF) or (cp >= 0x20000 and cp <= 0x323AF)
end

local function from_zh_tw(cand, genuine)
  if utf8.len(cand.text) ~= utf8.len(genuine.text) then return false end
  local shown = {}
  for _, cp in utf8.codes(cand.text) do shown[#shown + 1] = cp end
  local i = 0
  for _, cp in utf8.codes(genuine.text) do
    i = i + 1
    if is_han(cp) and not is_han(shown[i]) then return false end
  end
  return true
end

local function fits(cand, simplified)
  local preedit = cand.preedit
  if not preedit or preedit == "" then return true end
  local typed = {}
  for syllable in preedit:gmatch("[^ ']+") do typed[#typed + 1] = MARKS[syllable:sub(-2)] or "" end
  if utf8.len(cand.text) ~= #typed then return true end
  local gen_chars = nil
  if simplified and cand.type == "simplified" then
    local genuine = cand:get_genuine()
    if genuine and from_zh_tw(cand, genuine) then
      gen_chars = {}
      for _, cp in utf8.codes(genuine.text) do gen_chars[#gen_chars + 1] = utf8.char(cp) end
    end
  end
  local i = 0
  for _, cp in utf8.codes(cand.text) do
    i = i + 1
    local tone = typed[i]
    if tone ~= "" then
      local ch = utf8.char(cp)
      local tones = (gen_chars and simp_allowed[gen_chars[i]]) or allowed[ch]
      if tones and not tones:find(tone, 1, true) then return false end
    end
  end
  return true
end

local function yield_source(cand)
  if cand.type == "simplified" then
    local genuine = cand:get_genuine()
    if genuine and from_zh_tw(cand, genuine) then
      yield(genuine)
      return
    end
  end
  yield(cand)
end

return function(input, env)
  local simplified = env.engine.context:get_option("zhuyin_simplified")
  local emit = simplified and yield_source or yield
  local later = {}
  local current_end = nil
  local count = 0
  local function flush_later()
    if #later == 0 then return end
    for _, held in ipairs(later) do emit(held) end
    later = {}
  end
  for cand in input:iter() do
    if count >= LIMIT then
      flush_later()
      later = nil
      emit(cand)
      break
    end
    -- 按候选覆盖长度（_end）分段筛选：声调不匹配只在同一长度内延后，
    -- 绝不让更短前缀（如 2 字或 1 字单音）插队到完整整句前面。
    local cand_end = cand._end
    if current_end ~= nil and cand_end ~= current_end then
      flush_later()
    end
    current_end = cand_end
    count = count + 1
    if fits(cand, simplified) then emit(cand) else later[#later + 1] = cand end
  end
  if later then
    flush_later()
  else
    for cand in input:iter() do emit(cand) end
  end
end
