package com.kingzcheung.xime.calculator

import net.objecthunter.exp4j.ExpressionBuilder
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * 计算器引擎
 *
 * 状态机：维护原始表达式输入（支持混合四则运算、半/全角括号、嵌套括号与括号内负号）→ 实时候选。
 * [calculate] 二操作数用 BigDecimal 保证精度。
 * [evaluate] 完整表达式用 exp4j 支持混合运算/括号/优先级。
 */
class CalculatorEngine {

    companion object {
        /**
         * 运算符的写法（用户 11-13：× 不算，只认 *）：× ✕ ＊ 当乘，÷ ／ 当除，全角加减和减号 − 也认。
         * 上屏的仍是按的那个字；算的时候换成 + - * /。
         */
        fun operatorOf(c: Char): Char? = when (c) {
            '+', '＋' -> '+'
            '-', '－', '−', '‐', '‑', '﹣' -> '-'
            '*', '＊', '×', '✕', '✖' -> '*'
            '/', '／', '÷' -> '/'
            else -> null
        }

        /** 数字和小数点，全角的也认（日文数字面板全角时上屏的是 １２．５）。 */
        fun digitOf(c: Char): Char? = when (c) {
            in '0'..'9', '.' -> c
            in '０'..'９' -> '0' + (c - '０')
            '．' -> '.'
            else -> null
        }

        /** 半角与全角圆括号。 */
        fun parenthesisOf(c: Char): Char? = when (c) {
            '(', '（' -> '('
            ')', '）' -> ')'
            else -> null
        }

        /** 半角与全角百分号。 */
        fun percentOf(c: Char): Char? = when (c) {
            '%', '％' -> '%'
            else -> null
        }

        /** 一个按键是不是算式里的字：数字、小数点、运算符、百分号或半/全角圆括号。 */
        fun isCalculatorKey(key: String): Boolean =
            key.length == 1 && (
                digitOf(key[0]) != null ||
                    operatorOf(key[0]) != null ||
                    parenthesisOf(key[0]) != null ||
                    percentOf(key[0]) != null
                )

        /**
         * 上屏的「算式 = 结果」里，小数点开头的数补上 0（打的 1000+.1 写成 1000+0.1=1000.1，#332）。
         * 只改上屏和候选里的写法，打字时输入框里照打的字；全角的小数点补全角的 ０。
         */
        fun withLeadingZeros(expression: String): String = buildString {
            expression.forEachIndexed { i, c ->
                val prev = expression.getOrNull(i - 1)
                if ((c == '.' || c == '．') &&
                    (prev == null || operatorOf(prev) != null || parenthesisOf(prev) == '(')
                ) {
                    append(if (c == '．') '０' else '0')
                }
                append(c)
            }
        }

        /** 换成 exp4j 认的写法。 */
        fun normalized(expression: String): String =
            expression.map { digitOf(it) ?: operatorOf(it) ?: parenthesisOf(it) ?: percentOf(it) ?: it }.joinToString("")

        /**
         * 将百分号改写为 exp4j 可执行的算术表达式（避免 exp4j 把 `%` 当取余）：
         * - 单独或乘除右侧：`50%` -> `(50/100)`，`100*20%` -> `100*(20/100)`，`100/20%` -> `100/(20/100)`
         * - 加减右侧（二元）：`100+10%` -> `((100)*(1+(10/100)))`，`100-15%` -> `((100)*(1-(15/100)))`
         * - 一元负号：`-10%` -> `-(10/100)`
         */
        internal fun expandPercentages(expression: String): String {
            if (!expression.contains('%')) return expression
            val stack = ArrayDeque<Pair<StringBuilder, Int>>()
            stack.addLast(StringBuilder() to 0)
            var prevIsNumber = false
            for (c in expression) {
                val (buf, atomStart) = stack.removeLast()
                when {
                    c == '(' -> {
                        stack.addLast(buf to atomStart)
                        stack.addLast(StringBuilder() to 0)
                        prevIsNumber = false
                    }
                    c == ')' -> {
                        if (stack.isEmpty()) return expression
                        val (parent, _) = stack.removeLast()
                        val groupStart = parent.length
                        parent.append('(').append(buf).append(')')
                        stack.addLast(parent to groupStart)
                        prevIsNumber = false
                    }
                    c == '%' -> {
                        if (atomStart < 0 || atomStart >= buf.length) return expression
                        val term = buf.substring(atomStart)
                        val opIdx = atomStart - 1
                        if (opIdx > 0 && (buf[opIdx] == '+' || buf[opIdx] == '-')) {
                            val op = buf[opIdx]
                            val lhs = buf.substring(0, opIdx)
                            buf.clear()
                            buf.append("((").append(lhs).append(")*(1").append(op).append('(').append(term).append("/100)))")
                        } else {
                            buf.delete(atomStart, buf.length)
                            buf.append('(').append(term).append("/100)")
                        }
                        stack.addLast(buf to -1)
                        prevIsNumber = false
                    }
                    c in '0'..'9' || c == '.' -> {
                        val nextStart = if (prevIsNumber) atomStart else buf.length
                        buf.append(c)
                        stack.addLast(buf to nextStart)
                        prevIsNumber = true
                    }
                    else -> {
                        buf.append(c)
                        stack.addLast(buf to -1)
                        prevIsNumber = false
                    }
                }
            }
            return if (stack.size == 1) stack.last().first.toString() else expression
        }

        /**
         * 光标前最后一段算式（用户 11-13：算式断一会再接着打，要能和前面的接上）。
         * 从末尾往前取数字、小数点、运算符、百分号与圆括号，去掉开头多余的运算符、百分号与右括号；
         * 紧挨着字母、@、下划线、冒号的不算（abc12、v1.2、10:30、foo(1+2)）。取不到返回空串。
         */
        fun trailingExpression(before: String): String {
            var start = before.length
            while (start > 0 && before[start - 1].let {
                    digitOf(it) != null || operatorOf(it) != null || parenthesisOf(it) != null || percentOf(it) != null
                }
            ) {
                start--
            }
            val prev = before.getOrNull(start - 1)
            if (prev != null && (prev.isLetter() && prev.code < 0x2E80 || prev in "@_:＠＿：")) return ""
            var tail = before.substring(start)
            tail = tail.dropWhile { operatorOf(it) != null || parenthesisOf(it) == ')' || percentOf(it) != null }
            return if (tail.any { digitOf(it).let { d -> d != null && d != '.' } }) tail else ""
        }
    }

    /** 完整的用户原始输入，如 "44-70+35-70" 或 "(10+5)/3"，不受链式计算影响。 */
    private var rawInput = ""

    private fun trailingNumberSlice(): String {
        var i = rawInput.length
        while (i > 0 && digitOf(rawInput[i - 1]) != null) i--
        return rawInput.substring(i)
    }

    private fun trailingNumberHasDigit(): Boolean =
        trailingNumberSlice().any { digitOf(it).let { d -> d != null && d != '.' } }

    private fun openParenDepth(): Int {
        var depth = 0
        for (c in rawInput) {
            when (parenthesisOf(c)) {
                '(' -> depth++
                ')' -> depth--
            }
        }
        return depth
    }

    fun isActive(): Boolean {
        if (rawInput.isEmpty()) return false
        var depth = 0
        var hasBinaryOperator = false
        var hasPercent = false
        var prevKind = 0 // 0=start, 1=digit, 2=op, 3=open, 4=close, 5=percent
        var numHasDigit = false
        var numHasDot = false
        for (c in rawInput) {
            val d = digitOf(c)
            if (d != null) {
                if (prevKind == 4 || prevKind == 5) return false
                if (d == '.') {
                    if (numHasDot) return false
                    numHasDot = true
                } else {
                    numHasDigit = true
                }
                prevKind = 1
                continue
            }
            if (prevKind == 1 && !numHasDigit) return false
            numHasDigit = false
            numHasDot = false

            val o = operatorOf(c)
            if (o != null) {
                when (prevKind) {
                    1, 4, 5 -> hasBinaryOperator = true
                    3 -> if (o != '-') return false // 仅允许左括号后一元负号，如 (-5+2)
                    else -> return false
                }
                prevKind = 2
                continue
            }

            if (percentOf(c) != null) {
                if (prevKind != 1 && prevKind != 4) return false
                hasPercent = true
                prevKind = 5
                continue
            }

            val p = parenthesisOf(c)
            if (p == '(') {
                if (prevKind == 5) return false
                depth++
                prevKind = 3
                continue
            }
            if (p == ')') {
                if (depth <= 0 || (prevKind != 1 && prevKind != 4 && prevKind != 5)) return false
                depth--
                prevKind = 4
                continue
            }
            return false
        }
        if (prevKind == 1 && !numHasDigit) return false
        return depth == 0 && (hasBinaryOperator || hasPercent) && (prevKind == 1 || prevKind == 4 || prevKind == 5)
    }

    fun getResult(): String {
        if (!isActive()) return ""
        return computeResult() ?: ""
    }

    /** 完整的用户原始输入。 */
    fun getExpression(): String = rawInput

    fun getFormulaResult(): String {
        if (!isActive()) return ""
        val result = getResult()
        if (result.isEmpty()) return ""
        return "${withLeadingZeros(rawInput)}=$result"
    }

    /** 完整原始表达式候选，如 "44-70+35-70 = -61"。 */
    fun getCandidate(): String? {
        if (!isActive()) return null
        val result = getResult()
        if (result.isEmpty()) return null
        return "${withLeadingZeros(rawInput)} = $result"
    }

    fun clear() {
        rawInput = ""
    }

    /** 统一处理单个计算器按键（数字、小数点、运算符、百分号或半/全角圆括号）。 */
    fun handleKey(key: String): Boolean {
        val c = key.singleOrNull() ?: return false
        return when {
            digitOf(c) != null -> handleDigit(key)
            operatorOf(c) != null -> handleOperator(key)
            percentOf(c) != null -> handlePercent(key)
            parenthesisOf(c) != null -> handleParenthesis(key)
            else -> false
        }
    }

    fun handleDigit(key: String): Boolean {
        // 全角数字照原样记进 rawInput（和屏幕上的对得上），算的时候换成半角。
        val d = key.singleOrNull()?.let { digitOf(it) } ?: return false
        val last = rawInput.lastOrNull()
        if (last != null && (parenthesisOf(last) == ')' || percentOf(last) != null)) return false
        if (d == '.' && trailingNumberSlice().any { digitOf(it) == '.' }) return false
        rawInput += key
        return isActive()
    }

    fun handleOperator(op: String): Boolean {
        val o = op.singleOrNull()?.let { operatorOf(it) } ?: return false
        if (rawInput.isEmpty()) return false
        val last = rawInput.last()
        val allowed = when {
            digitOf(last) != null -> trailingNumberHasDigit()
            parenthesisOf(last) == ')' || percentOf(last) != null -> true
            parenthesisOf(last) == '(' -> o == '-'
            else -> false
        }
        if (!allowed) return false
        rawInput += op
        return false
    }

    fun handlePercent(percent: String): Boolean {
        if (percent.singleOrNull()?.let { percentOf(it) } == null) return false
        val last = rawInput.lastOrNull() ?: return false
        val allowed = (digitOf(last) != null && trailingNumberHasDigit()) || parenthesisOf(last) == ')'
        if (!allowed) return false
        rawInput += percent
        return isActive()
    }

    fun handleParenthesis(paren: String): Boolean {
        val p = paren.singleOrNull()?.let { parenthesisOf(it) } ?: return false
        val last = rawInput.lastOrNull()
        if (p == '(') {
            if (last != null && ((digitOf(last) != null && !trailingNumberHasDigit()) || percentOf(last) != null)) return false
            rawInput += paren
            return false
        }
        if (openParenDepth() <= 0 || last == null) return false
        val canClose = (digitOf(last) != null && trailingNumberHasDigit()) ||
            parenthesisOf(last) == ')' || percentOf(last) != null
        if (!canClose) return false
        rawInput += paren
        return isActive()
    }

    fun handleDelete(): Boolean {
        if (rawInput.isNotEmpty()) {
            rawInput = rawInput.dropLast(1)
        }
        return isActive()
    }

    /**
     * 二操作数计算。用 BigDecimal 保证精度（避免 0.3/0.1=2.999…）。
     * 无限小数精确到 10 位显示。
     */
    fun calculate(left: String, op: String, right: String): String? {
        val l = left.toBigDecimalOrNull() ?: return null
        val r = right.toBigDecimalOrNull() ?: return null
        return try {
            val result = when (op) {
                "+" -> l + r
                "-" -> l - r
                "*" -> l * r
                "/" -> {
                    if (r.compareTo(BigDecimal.ZERO) == 0) return null
                    try {
                        l.divide(r)
                    } catch (_: ArithmeticException) {
                        l.divide(r, 10, RoundingMode.HALF_UP)
                    }
                }
                else -> return null
            }
            formatBigDecimal(result.stripTrailingZeros())
        } catch (_: Exception) {
            null
        }
    }

    /**
     * 完整表达式计算，支持混合运算、括号、优先级。
     * 使用 exp4j 引擎，适合 `2+3*4`、`(10+5)/3`、`2^10` 等。
     */
    fun evaluate(expression: String): String? {
        // 过滤连续运算符等 exp4j 容忍但非法输入
        if (expression.matches(Regex(".*[+\\-*/]{2,}.*")) &&
            !expression.matches(Regex(".*[eE].*"))) return null
        if (expression.contains('%') && expression.matches(Regex(".*%\\s*[%0-9.(].*"))) return null
        val prepared = expandPercentages(expression)
        return try {
            val raw = ExpressionBuilder(prepared).build().evaluate()
            if (raw.isInfinite() || raw.isNaN()) return null
            // 四舍五入到 10 位消除浮点误差
            val bd = BigDecimal(raw).setScale(10, RoundingMode.HALF_UP).stripTrailingZeros()
            bd.toPlainString()
        } catch (_: Exception) {
            null
        }
    }

    /** 用 exp4j 评估完整原始输入，尊重运算符优先级；× ÷、全角数字先换成半角写法。 */
    private fun computeResult(): String? =
        evaluate(normalized(rawInput))

    /**
     * 按屏幕上光标前的算式 [text] 重新开始（[trailingExpression] 取出来的），接着打的数字、运算符接在它后面算。
     * 逐字按原样重放，重放出来和 [text] 对不上（如 1.2.3）就清空，不给点了也换不掉的候选。
     */
    fun resume(text: String): Boolean {
        clear()
        for (c in text) {
            handleKey(c.toString())
        }
        if (rawInput != text) {
            clear()
            return false
        }
        return true
    }

    /** 格式化：整数去 .0，小数最多 10 位。 */
    private fun formatBigDecimal(value: BigDecimal): String {
        val rounded = value.setScale(10, RoundingMode.HALF_UP)
        if (rounded.scale() <= 0 || rounded.stripTrailingZeros().scale() <= 0) {
            return rounded.setScale(0, RoundingMode.HALF_UP).toPlainString()
        }
        return rounded.stripTrailingZeros().toPlainString()
    }
}
