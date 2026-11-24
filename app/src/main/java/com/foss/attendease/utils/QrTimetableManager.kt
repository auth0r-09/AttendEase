package com.foss.attendease.utils

import android.graphics.Bitmap
import android.graphics.Color
import com.foss.attendease.data.*
import com.google.zxing.*
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import org.json.JSONArray
import org.json.JSONObject

object QrTimetableManager {
    fun encodeTimetableToQr(subjects: List<Subject>, slots: List<TimetableSlot>, sizePx: Int = 512): Bitmap {
        val root = JSONObject()
        val subArr = JSONArray()
        subjects.forEach { s ->
            subArr.put(JSONObject().apply {
                put("i", s.id); put("n", s.name); put("c", s.code); put("t", s.type.name.take(1)); put("p", s.targetPercentage); put("cr", s.credits)
            })
        }
        val slotArr = JSONArray()
        slots.forEach { sl ->
            slotArr.put(JSONObject().apply {
                put("s", sl.subjectId); put("d", sl.dayOfWeek); put("st", sl.startTime); put("et", sl.endTime); put("r", sl.roomOrLab); put("w", sl.weight)
            })
        }
        root.put("sub", subArr)
        root.put("sl", slotArr)

        val matrix: BitMatrix = MultiFormatWriter().encode(root.toString(), BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
        return bmp
    }

    suspend fun decodeQrBitmapAndImport(bitmap: Bitmap, dao: AcademicDao): Int {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val source = RGBLuminanceSource(w, h, pixels)
        val binary = BinaryBitmap(HybridBinarizer(source))
        val text = MultiFormatReader().decode(binary).text

        val root = JSONObject(text)
        val idMap = mutableMapOf<Int, Int>()
        val subArr = root.getJSONArray("sub")
        for (i in 0 until subArr.length()) {
            val o = subArr.getJSONObject(i)
            val t = if (o.optString("t") == "P") SubjectType.PRACTICAL else SubjectType.THEORY
            val newId = dao.insertSubject(
                Subject(name = o.getString("n"), code = o.optString("c", ""), type = t, targetPercentage = o.optInt("p", 75), credits = o.optInt("cr", 3))
            ).toInt()
            idMap[o.getInt("i")] = newId
        }
        val slotArr = root.getJSONArray("sl")
        var count = 0
        for (i in 0 until slotArr.length()) {
            val o = slotArr.getJSONObject(i)
            val mapped = idMap[o.getInt("s")] ?: continue
            dao.insertSlot(
                TimetableSlot(subjectId = mapped, dayOfWeek = o.getInt("d"), startTime = o.getString("st"), endTime = o.getString("et"), roomOrLab = o.optString("r", ""), weight = o.optInt("w", 1))
            )
            count++
        }
        return count
    }
}
