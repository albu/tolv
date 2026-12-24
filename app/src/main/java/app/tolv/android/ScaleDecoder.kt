package app.tolv.android

import java.util.Locale

object ScaleDecoder {
    fun decode(data: ByteArray?): ScaleReading? {
        if (data == null || data.size < 13) return null

        val flag0 = data[0].toInt() and 0xFF
        val flag1 = data[1].toInt() and 0xFF

        val isLbs = (flag0 and 0x01) != 0
        val isCatty = (flag0 and 0x10) != 0

        val hasImpedance = (flag1 and 0x02) != 0
        val isStabilized = (flag1 and 0x20) != 0
        val isWeightRemoved = (flag1 and 0x80) != 0

        val year = ((data[3].toInt() and 0xFF) shl 8) or (data[2].toInt() and 0xFF)
        val month = data[4].toInt() and 0xFF
        val day = data[5].toInt() and 0xFF
        val hour = data[6].toInt() and 0xFF
        val minute = data[7].toInt() and 0xFF
        val second = data[8].toInt() and 0xFF

        val timestamp = String.format(
            Locale.US, "%04d-%02d-%02d %02d:%02d:%02d",
            year, month, day, hour, minute, second
        )

        val rawImpedance = ((data[10].toInt() and 0xFF) shl 8) or (data[9].toInt() and 0xFF)
        val impedanceOhm = if (hasImpedance && rawImpedance in 1..2999) rawImpedance else null

        val rawWeight = ((data[12].toInt() and 0xFF) shl 8) or (data[11].toInt() and 0xFF)
        val weightKg = when {
            isCatty -> rawWeight / 200.0
            isLbs -> (rawWeight / 100.0) * 0.45359237
            else -> rawWeight / 200.0
        }.let { Math.round(it * 100.0) / 100.0 }

        return ScaleReading(
            weightKg = weightKg,
            impedanceOhm = impedanceOhm,
            isStabilized = isStabilized,
            hasImpedance = hasImpedance,
            isWeightRemoved = isWeightRemoved,
            timestamp = timestamp
        )
    }
}
