package family.tracker.lab

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import org.json.JSONObject

/** Only the reviewed public extract can reach the native decoder. No user-supplied URLs. */
internal object MonacoArchive {
    const val NAME = "monaco.pmtiles"
    private const val SIZE = 761425L
    private const val SHA256 = "61d9fb6f16e561d865cce0ec2bad6aa208f06ab5098b9401fce25508586acf0a"

    data class Region(val west: Double, val south: Double, val east: Double, val north: Double)

    fun verify(file: File): Region? {
        if (!file.isFile || file.length() != SIZE) return null
        val bytes = file.inputStream().use { input ->
            ByteArray(SIZE.toInt()).also { java.io.DataInputStream(input).readFully(it) }
        }
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
        if (hash.joinToString("") { "%02x".format(it) } != SHA256) return null
        // PMTiles v3 stores signed little-endian bounds in units of 1e-7 degrees.
        val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fun bound(offset: Int) = header.getInt(offset) / 1e7
        return Region(bound(102), bound(106), bound(110), bound(114))
    }

    fun style(directory: File): String {
        val local = JSONObject.quote("pmtiles://file://" + File(directory, NAME).absolutePath)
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
