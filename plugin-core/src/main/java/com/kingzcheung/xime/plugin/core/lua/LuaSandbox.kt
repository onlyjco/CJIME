package com.kingzcheung.xime.plugin.core.lua

import org.luaj.vm2.Globals
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaString
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.compiler.LuaC
import org.luaj.vm2.lib.BaseLib
import org.luaj.vm2.lib.Bit32Lib
import org.luaj.vm2.lib.CoroutineLib
import org.luaj.vm2.lib.DebugLib
import org.luaj.vm2.lib.PackageLib
import org.luaj.vm2.lib.StringLib
import org.luaj.vm2.lib.TableLib
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.jse.JseMathLib

/**
 * 插件 Lua 状态的白名单构造（结合上游 LuaSandbox 与本地 SEC-05 加固）。
 *
 * 只装纯计算的标准库；文件、系统、Java 反射一类的库一个都不装，
 * 并移除全局 `package` / `loadstring` / `loadfile` / `dofile` / `debug`。
 * 插件和宿主之间唯一的通道是 [LuaScriptRuntime] 注入的 `host` 表。
 */
internal object LuaSandbox {

    /** 装库时顺带出现、插件不该看到的全局。 */
    private val REMOVED_GLOBALS = listOf("loadfile", "dofile", "loadstring", "debug", "package")

    private val TEXT_ONLY: LuaValue = LuaValue.valueOf("t")

    /**
     * 全进程字符串共用的元表：__index 是宿主私有的一份 string 表，插件拿不到；
     * getmetatable("") 只返回 false，防止跨插件污染字符串方法。
     */
    private val PROTECTED_STRING_METATABLE: LuaValue = run {
        val scratch = Globals()
        scratch.load(PackageLib())
        scratch.load(StringLib())
        LuaValue.tableOf(
            arrayOf(
                LuaValue.INDEX, scratch.get("string"),
                LuaValue.METATABLE, LuaValue.FALSE,
            )
        )
    }

    /**
     * 新建一个插件用的 Lua 状态。
     *
     * @param instructionHook 执行预算钩子（宿主私有，装完后从插件可见处移除）
     */
    fun newGlobals(instructionHook: DebugLib): Globals {
        val g = Globals()
        g.load(BaseLib())
        g.load(PackageLib())
        g.load(Bit32Lib())
        g.load(TableLib())
        g.load(StringLib())
        // StringLib 只在静态字段为空时写它（写成这个插件自己的 string 表）；每次都改回私有的那份
        LuaString.s_metatable = PROTECTED_STRING_METATABLE
        g.load(CoroutineLib())
        g.load(JseMathLib())
        LuaC.install(g)
        g.load(instructionHook)

        // 先清空 package.loaded 中的 debug 再移除全局 package（SEC-05）
        val pkgLoaded = g.get("package").get("loaded")
        if (pkgLoaded.istable()) pkgLoaded.set("debug", LuaValue.NIL)
        for (name in REMOVED_GLOBALS) g.set(name, LuaValue.NIL)

        // load 只允许文本模式 "t"，显式传入其他模式时抛出 LuaError（SEC-05）
        val baseLoad = g.get("load")
        g.set("load", object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                val modeArg = args.arg(3)
                if (!modeArg.isnil()) {
                    val mode = modeArg.checkjstring()
                    if (mode != "t") {
                        throw LuaError("load only allows text mode 't', got '$mode'")
                    }
                }
                val forwarded = if (args.narg() >= 4 && !args.isnil(4)) {
                    arrayOf(args.arg(1), args.arg(2), TEXT_ONLY, args.arg(4))
                } else {
                    arrayOf(args.arg(1), args.arg(2), TEXT_ONLY)
                }
                return baseLoad.invoke(LuaValue.varargsOf(forwarded))
            }
        })
        return g
    }
}
