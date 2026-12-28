package com.kingzcheung.xime.ui.settings

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import com.kingzcheung.xime.ui.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.delay

@Composable
internal fun DeviceHostQrDialog(
    offer: String,
    name: String,
    onCloseCode: () -> Unit,
) {
    var remaining by remember(offer) { mutableIntStateOf(120) }
    LaunchedEffect(offer) {
        while (remaining > 0) { delay(1000); remaining-- }
        onCloseCode()
    }
    val bitmap = remember(offer) { qrBitmap(offer) }
    AlertDialog(
        onDismissRequest = onCloseCode,
        confirmButton = { TextButton(onClick = onCloseCode) { Text("关闭") } },
        title = { Text("扫码连接 $name") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Image(bitmap, "连接二维码", Modifier.size(240.dp).background(Color.White).testTag("device-host-qr"),
                    filterQuality = FilterQuality.None)
                Text("$remaining 秒内有效，只能使用一次", style = MaterialTheme.typography.bodyMedium)
            }
        },
    )
}

internal fun qrBitmap(text: String): ImageBitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0,
        mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 2))
    val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    for (x in 0 until matrix.width) for (y in 0 until matrix.height)
        bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    return bitmap.asImageBitmap()
}
