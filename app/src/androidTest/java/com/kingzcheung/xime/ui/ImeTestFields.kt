package com.kingzcheung.xime.ui

import android.view.View
import android.widget.EditText

/**
 * 测试输入框不参与自动填充，避免设备上装有全局自动填充服务时候选栏被建议占用而找不到工具栏按钮。
 * 测自动填充建议栏本身的用例不要使用此辅助函数。
 */
internal fun EditText.withoutAutofill(): EditText = apply {
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
}
