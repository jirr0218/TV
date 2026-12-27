package com.shieldstream.tv.model

/**
 * De dónde sale el vídeo de una release, por su nombre. A igual resolución y HDR, es lo que más se nota en la imagen:
 * un REMUX es el disco sin recomprimir y un WEBRip, una copia de una copia.
 */
enum class ReleaseType(val rank: Int) {
    REMUX(5),
    BLURAY(4),
    WEB_DL(3),
    WEB_RIP(2),
    /** El nombre no lo dice: a media tabla, ni por delante de lo bueno conocido ni por detrás de lo malo conocido. */
    UNKNOWN(2),
    TV(1),
    CAM(0),
    ;

    companion object {
        private const val L = """(?<![\p{L}\p{N}])"""
        private const val R = """(?![\p{L}\p{N}])"""
        private const val S = """[ ._-]*"""

        private val cam = Regex("""(?i)$L(cam${S}rip|hd${S}cam|hd${S}ts|telesync|telecine|hdtc|(ts|web)${S}screener)$R""")
        private val remux = Regex("""(?i)$L(bd|uhd|br|bluray|dvd)?${S}remux$R""")
        /** Recompresiones pequeñas: aunque digan BluRay, no son como un BluRay normal. */
        private val smallRip = Regex("""(?i)$L(micro${S}hd|br${S}rip|web${S}rip)$R""")
        private val bluray = Regex("""(?i)$L(blu${S}ray(${S}rip)?|bd${S}rip|bd(720|1080|2160)p?|uhd${S}rip)$R""")
        private val webDl = Regex("""(?i)${L}web${S}dl$R""")
        /** «WEB» a secas solo junto a la resolución o al códec: suelta puede ser del título («Charlotte's Web»). */
        private val web = Regex("""(?i)\d{3,4}p[ ._-]+web$R|${L}web[ ._-]+([hx][ ._]?26[45]|hevc|avc)$R""")
        private val tv = Regex("""(?i)$L(hd${S}tv|hdtv${S}rip|tv${S}rip|dvb${S}rip|sat${S}rip|dvd${S}rip|pdtv)$R""")

        fun parse(name: String): ReleaseType = when {
            cam.containsMatchIn(name) -> CAM
            remux.containsMatchIn(name) -> REMUX
            smallRip.containsMatchIn(name) -> WEB_RIP
            bluray.containsMatchIn(name) -> BLURAY
            webDl.containsMatchIn(name) || web.containsMatchIn(name) -> WEB_DL
            tv.containsMatchIn(name) -> TV
            else -> UNKNOWN
        }

        /**
         * Orden para elegir entre [sources][StreamSource] iguales en resolución y HDR. En 4K un REMUX cuenta como un
         * BluRay: casi no se distinguen y pesa tanto que en muchos aparatos va a tirones.
         */
        fun rankOf(source: StreamSource): Int {
            val rank = parse(source.title + " " + source.fileName.orEmpty()).rank
            return if (source.quality == Quality.UHD_2160) rank.coerceAtMost(BLURAY.rank) else rank
        }
    }
}
