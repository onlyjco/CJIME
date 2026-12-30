package com.kingzcheung.xime.ui.keyboard

/**
 * 几根手指交叠时，按键按按下的先后生效。
 *
 * 每个键各管各的手势，抬手时才出字。两只拇指打快了会交叠：按着 n 还没抬，又按了 i 并先抬起，以前出来的是 in；
 * 按着空格没抬就点了下一个字母，字母先进了正在打的拼音；按着删除没抬就点了下一个字母，删掉的是刚打的这个字母。
 * 现在一个键要生效时，比它早按下、还没结算的键先按点按生效，自己再生效。
 *
 * 只排按下的先后，不改每个键自己的判定：早按下的那个键已经不是点按（长按到点了、滑出方向了、拖走了）时不提前生效，
 * 照旧等它自己抬手。只在主线程（手势所在的线程）上用。
 */
internal object KeyPressOrder {
    /** 一次还没结算的按下。[settleNow] 让它现在就按点按生效；已经不是点按、或者已经生效过时什么都不做。 */
    class Press internal constructor(private val settleNow: () -> Unit) {
        internal var ended = false
        internal var whenOldest: (() -> Unit)? = null
        internal fun settle() { if (!ended) settleNow() }
    }

    private val pending = ArrayList<Press>(4)

    /** 按下回调里登记、等紧跟着的 [begin] 领走的那件事。 */
    private var whenNextOldest: (() -> Unit)? = null

    /**
     * 按下回调里调（在这一下的 [begin] 之前）：比这一下早按的键都结算完、只剩这一下还按着时，叫一次 [action]。
     * 前面没有还没结算的键时返回 false、什么都不登记，调用方当场做就行。
     */
    fun whenOlderSettled(action: () -> Unit): Boolean {
        whenNextOldest = null
        if (pending.isEmpty()) return false
        whenNextOldest = action
        return true
    }

    /** 不会紧跟 [begin] 的合成按下路径（如滑到即放）调完后清掉临时回调，避免误挂到下一次按下。 */
    fun clearWhenNextOldest() {
        whenNextOldest = null
    }

    /** 前一个键的动作做完了：轮到唯一剩下的按下。几根手指都还没结算时先不叫，免得算了又被冲掉。 */
    private fun tellOldest() {
        val press = pending.singleOrNull() ?: return
        val action = press.whenOldest ?: return
        press.whenOldest = null
        action()
    }

    /** 手指按下：排到最后。这次按下结束时（生效没生效都算）必须调 [end]。 */
    fun begin(settleNow: () -> Unit): Press = Press(settleNow).also {
        it.whenOldest = whenNextOldest
        whenNextOldest = null
        pending.add(it)
    }

    /** 这次按下结束了：出队，之后不会再被结算。 */
    fun end(press: Press) {
        press.ended = true
        press.whenOldest = null
        pending.remove(press)
        tellOldest()
    }

    /** [press] 要生效了：它自己出队，比它早按下的先结算（按按下的先后）。之后仍要调 [end]。 */
    fun settleOlderThan(press: Press) {
        val index = pending.indexOf(press)
        if (index < 0) return
        if (index == 0) { pending.removeAt(0); return }
        val older = ArrayList(pending.subList(0, index))
        pending.subList(0, index + 1).clear()
        older.forEach { it.settle() }
    }

    /** 不排队的键（回车、Shift）要生效了：还按着没结算的都先结算。 */
    fun settleAll() {
        if (pending.isEmpty()) return
        val all = ArrayList(pending)
        pending.clear()
        all.forEach { it.settle() }
    }

    /** 还在排队的按下有几个（测试用）。 */
    internal val pendingCount: Int get() = pending.size
}
