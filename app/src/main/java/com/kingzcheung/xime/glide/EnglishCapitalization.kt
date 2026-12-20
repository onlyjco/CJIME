package com.kingzcheung.xime.glide

/**
 * 确定性的英文必大写词表（仅收无歧义的固定大写写法）：
 * - 独立代词 `i -> I`（直输自动转大写时由调用方配合边界守卫排除邮箱/域名/引号内等场景）
 * - 星期与无歧义月份（跳过 `may`/`march`/`august` 等常用小写动词/形容词）
 * - 无歧义语言/国籍/常见节日与通用专名（跳过 `polish`/`turkey` 等多义词）
 */
internal object EnglishCapitalization {
    private val CANONICAL: Map<String, String> = mapOf(
        // Pronoun
        "i" to "I",
        // Weekdays
        "monday" to "Monday",
        "tuesday" to "Tuesday",
        "wednesday" to "Wednesday",
        "thursday" to "Thursday",
        "friday" to "Friday",
        "saturday" to "Saturday",
        "sunday" to "Sunday",
        // Unambiguous months (skip may, march, august)
        "january" to "January",
        "february" to "February",
        "april" to "April",
        "june" to "June",
        "july" to "July",
        "september" to "September",
        "october" to "October",
        "november" to "November",
        "december" to "December",
        // Unambiguous languages & nationalities (skip polish, turkey)
        "english" to "English",
        "chinese" to "Chinese",
        "japanese" to "Japanese",
        "korean" to "Korean",
        "french" to "French",
        "german" to "German",
        "spanish" to "Spanish",
        "italian" to "Italian",
        "russian" to "Russian",
        "portuguese" to "Portuguese",
        "arabic" to "Arabic",
        "hindi" to "Hindi",
        "thai" to "Thai",
        "vietnamese" to "Vietnamese",
        "dutch" to "Dutch",
        "greek" to "Greek",
        "swedish" to "Swedish",
        "norwegian" to "Norwegian",
        "danish" to "Danish",
        "finnish" to "Finnish",
        "hebrew" to "Hebrew",
        "latin" to "Latin",
        "american" to "American",
        "british" to "British",
        "canadian" to "Canadian",
        "australian" to "Australian",
        "european" to "European",
        "asian" to "Asian",
        "african" to "African",
        "indian" to "Indian",
        "taiwanese" to "Taiwanese",
        "cantonese" to "Cantonese",
        "mandarin" to "Mandarin",
        // Holidays
        "christmas" to "Christmas",
        "halloween" to "Halloween",
        "thanksgiving" to "Thanksgiving",
        "easter" to "Easter",
        // Unambiguous global platforms & common proper nouns
        "google" to "Google",
        "android" to "Android",
        "windows" to "Windows",
        "linux" to "Linux",
        "microsoft" to "Microsoft",
        "amazon" to "Amazon",
        "nvidia" to "Nvidia",
        "wikipedia" to "Wikipedia",
        "github" to "GitHub",
        "youtube" to "YouTube",
        "facebook" to "Facebook",
        "instagram" to "Instagram",
        "whatsapp" to "WhatsApp",
        "telegram" to "Telegram",
        "reddit" to "Reddit",
        "twitter" to "Twitter",
        "openai" to "OpenAI",
        "chatgpt" to "ChatGPT",
        "gemini" to "Gemini",
        "claude" to "Claude",
        "gboard" to "Gboard",
        "cjime" to "CJIME",
        "cyime" to "CyIME",
    )

    /** 若 [word]（纯小写匹配）属于必大写词，返回标准大写写法；否则返回 null。 */
    fun canonical(word: String): String? = CANONICAL[word]

    /** 对 [word] 应用必大写规范；保留原词非命中情形。 */
    fun apply(word: String): String = CANONICAL[word] ?: word
}
