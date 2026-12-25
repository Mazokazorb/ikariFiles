package com.mazokazorb.ikarifiles.ftp

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import java.net.URI

object QrHelper {

    fun generateQrBitmap(content: String, sizePx: Int = 640): Bitmap? {
        if (content.isBlank()) return null
        return runCatching {
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888)
        }.getOrNull()
    }

    fun decodeFromBitmap(bitmap: Bitmap): String? {
        return runCatching {
            val w = bitmap.width
            val h = bitmap.height
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val bb = BinaryBitmap(HybridBinarizer(source))
            MultiFormatReader().decode(bb).text
        }.getOrNull()
    }

    fun decodeFromYPlane(data: ByteArray, width: Int, height: Int): String? {
        return runCatching {
            val source = PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)
            val bb = BinaryBitmap(HybridBinarizer(source))
            MultiFormatReader().decode(bb).text
        }.getOrNull()
    }

    fun parseFtpUrl(raw: String): FtpConnectionParams? {
        val text = raw.trim()
        if (text.isBlank()) return null
        return runCatching {
            val useFtps = text.startsWith("ftps://", ignoreCase = true)
            val normalized = when {
                useFtps -> text
                text.startsWith("ftp://", ignoreCase = true) -> text
                else -> "ftp://$text"
            }
            val uri = URI(normalized)
            val host = uri.host ?: return null
            val port = if (uri.port > 0) uri.port else 21
            val userInfo = uri.userInfo
            val isAnon = userInfo.isNullOrBlank()
            val (user, pass) = if (userInfo != null && userInfo.isNotBlank()) {
                val idx = userInfo.indexOf(':')
                if (idx >= 0) {
                    userInfo.substring(0, idx) to userInfo.substring(idx + 1)
                } else {
                    userInfo to ""
                }
            } else {
                "anonymous" to "anonymous@"
            }
            val initialPath = uri.path?.takeIf { it.isNotBlank() } ?: "/"
            FtpConnectionParams(
                host = host,
                port = port,
                username = user,
                password = pass,
                useFtps = useFtps,
                anonymous = isAnon,
                initialPath = initialPath
            )
        }.getOrNull()
    }
}
