package com.kruz.app.util

/**
 * Standard ISO/IEC 15417 Code 128B barcode encoder for Kruz Pass IDs.
 * Outputs exact module positions and widths for borderless crisp rendering.
 */
object KruzBarcodeEncoder {

    data class BarRun(val x: Int, val width: Int)

    data class EncodedBarcode(
        val totalModules: Int,
        val bars: List<BarRun>,
    )

    // Standard ISO/IEC 15417 module-width table (indices 0..106)
    private val PATTERNS = arrayOf(
        "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312", "132212", "221213",
        "221312", "231212", "112232", "122132", "122231", "113222", "123122", "123221", "223211", "221132",
        "221231", "213212", "223112", "312131", "311222", "321122", "321221", "312212", "322112", "322211",
        "212123", "212321", "232121", "111323", "131123", "131321", "112313", "132113", "132311", "211313",
        "231113", "231311", "112133", "112331", "132131", "113123", "113321", "133121", "313121", "211331",
        "231131", "213113", "213311", "213131", "311123", "311321", "331121", "312113", "312311", "332111",
        "314111", "221411", "431111", "111224", "111422", "121124", "121421", "141122", "141221", "112214",
        "112412", "122114", "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111",
        "111242", "121142", "121241", "114212", "124112", "124211", "411212", "421112", "421211", "212141",
        "214121", "412121", "111143", "111341", "131141", "114113", "114311", "411113", "411311", "113141",
        "114131", "311141", "411131", "211412", "211214", "211232", "2331112",
    )

    fun encodeCode128B(text: String): EncodedBarcode {
        val safe = text.ifBlank { "KRZ-00000000" }
        val codes = ArrayList<Int>(safe.length + 3)
        codes.add(104) // Start Code B
        var checksum = 104
        for (i in safe.indices) {
            val cc = safe[i].code
            val value = if (cc in 32..126) cc - 32 else 0
            codes.add(value)
            checksum += value * (i + 1)
        }
        codes.add(checksum % 103)
        codes.add(106) // Stop pattern

        val bars = ArrayList<BarRun>(codes.size * 3 + 1)
        var x = 0
        for (code in codes) {
            val pattern = PATTERNS[code]
            for (i in pattern.indices) {
                val w = pattern[i] - '0'
                if (i % 2 == 0) {
                    bars.add(BarRun(x = x, width = w))
                }
                x += w
            }
        }
        return EncodedBarcode(totalModules = x, bars = bars)
    }
}
