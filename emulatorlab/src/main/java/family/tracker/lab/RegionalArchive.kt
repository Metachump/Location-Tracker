package family.tracker.lab

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import org.json.JSONObject

/** Only the reviewed public extract can reach the native decoder. No user-supplied URLs. */
internal enum class RegionalArchive(val fileName: String, private val size: Long,
    private val sha256: String, val title: Int, val button: Int, val x: Double = 0.5, val y: Double = 0.5) {
    MONACO("monaco.pmtiles", 761425, "61d9fb6f16e561d865cce0ec2bad6aa208f06ab5098b9401fce25508586acf0a",
        R.string.monaco_title, R.string.monaco_open, 0.385, 0.625),
    ALEXANDRIA_14("alexandria-z14.pmtiles", 1891214, "e63c1ce19be6fa243e07f26e19e144723a3563419928722d02497df8bafd83f6",
        R.string.alex14_title, R.string.alex14_title),
    ALEXANDRIA_15("alexandria-z15.pmtiles", 4572733, "9542ff55307f13eb5db73e2518008981e6692e33f921f1ff5c8848da4245eb83",
        R.string.alex15_title, R.string.alex15_title);


    data class Region(val west: Double, val south: Double, val east: Double, val north: Double)

    fun verify(file: File): Region? {
        if (!file.isFile || file.length() != size) return null
        val bytes = file.inputStream().use { input ->
            ByteArray(size.toInt()).also { java.io.DataInputStream(input).readFully(it) }
        }
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
        if (hash.joinToString("") { "%02x".format(it) } != sha256) return null
        // PMTiles v3 stores signed little-endian bounds in units of 1e-7 degrees.
        val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fun bound(offset: Int) = header.getInt(offset) / 1e7
        return Region(bound(102), bound(106), bound(110), bound(114))
    }

    fun style(directory: File): String {
        val local = JSONObject.quote("pmtiles://file://" + File(directory, fileName).absolutePath)
        return """
        {
          "version":8,
          "sources":{"region":{"type":"vector","url":$local}},
          "layers":[
            {"id":"land","type":"background","paint":{"background-color":"#f6f2e9"}},
            {"id":"green","type":"fill","source":"region","source-layer":"landcover","paint":{"fill-color":"#cee4c5"}},
            {"id":"parks","type":"fill","source":"region","source-layer":"landuse",
             "filter":["in","kind","park","garden","forest","nature_reserve"],"paint":{"fill-color":"#b7dbb0"}},
            {"id":"sea","type":"fill","source":"region","source-layer":"water","paint":{"fill-color":"#9ecfde"}},
            {"id":"blocks","type":"fill","source":"region","source-layer":"buildings",
             "paint":{"fill-color":"#dfd3c5","fill-outline-color":"#cfc2b3"}},
            {"id":"edges","type":"line","source":"region","source-layer":"roads",
             "paint":{"line-color":"#c7bfae","line-width":["interpolate",["exponential",2],["zoom"],12,0.8,18,17]}},
            {"id":"streets","type":"line","source":"region","source-layer":"roads",
             "paint":{"line-color":"#ffffff","line-width":["interpolate",["exponential",2],["zoom"],12,0.4,18,15]}},
            {"id":"routes","type":"line","source":"region","source-layer":"roads",
             "filter":["in","kind","highway","major_road"],
             "paint":{"line-color":"#f4bf6b","line-width":["interpolate",["exponential",2],["zoom"],12,1.2,18,22]}}
          ]
        }
        """.trimIndent()
    }
}
