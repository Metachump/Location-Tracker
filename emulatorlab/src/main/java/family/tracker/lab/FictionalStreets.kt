package family.tracker.lab

/** An invented neighborhood in local drawing units. No geographic input or URL sources. */
internal object FictionalStreets {
    const val UNIT = 0.00001
    val labels = listOf(
        Triple("Willow Avenue", 0, 0),
        Triple("Lantern Park", -60, 60),
        Triple("Mill Way", 60, -120),
        Triple("Birch Lane", 60, 120),
        Triple("Canal Walk", 144, -60),
        Triple("Orchard Green", 60, -180),
        Triple("Iris Street", -56, 240)
    )

    private fun point(x: Int, y: Int) = "[${x * UNIT},${y * UNIT}]"
    private fun block(x: Int, y: Int, w: Int, h: Int) =
        "[[${point(x,y)},${point(x+w,y)},${point(x+w,y+h)},${point(x,y+h)},${point(x,y)}]]"

    fun style(): String {
        val streets = buildList {
            for (i in -600..600 step 120) {
                add("[${point(-720,i)},${point(720,i)}]")
                add("[${point(i,-720)},${point(i,720)}]")
            }
        }
        val houses = buildList {
            for (x in -600 until 600 step 120) for (y in -600 until 600 step 120) {
                if ((x == -120 && y == 0) || (x == 0 && y == -240) || x == 120) continue
                val variant = Math.floorMod(x / 120 + 2 * (y / 120), 3)
                if (variant == 0) {
                    add(block(x+16, y+14, 87, 31))
                    add(block(x+15, y+62, 36, 42))
                    add(block(x+62, y+64, 32, 27))
                } else {
                    for (dx in listOf(15, 65)) for (dy in listOf(16, 67)) {
                        add(block(x+dx, y+dy, if (dy == 16) 39 else 31, if (variant == 1) 33 else 22))
                    }
                }
            }
        }
        val bank = listOf(158, 170, 152, 142, 155, 177, 145, 154, 162)
        val water = bank.indices.map { point(bank[it], it * 240 - 960) } +
            bank.indices.reversed().map { point(bank[it] + 42, it * 240 - 960) } + point(bank.first(), -960)
        val parks = listOf(block(-111,9,102,102), block(9,-231,102,102), block(129,-720,102,1440))
        val paths = listOf("[${point(-111,14)},${point(-12,108)}]", "[${point(-110,108)},${point(-14,14)}]",
            "[${point(10,-180)},${point(109,-180)}]")
        fun source(type: String, geometry: String) =
            """{"type":"geojson","data":{"type":"Feature","properties":{},"geometry":{"type":"$type","coordinates":$geometry}}}"""
        return """
        {
          "version":8,
          "sources":{
            "park":${source("MultiPolygon", parks.joinToString(",", "[", "]"))},
            "canal":${source("Polygon", water.joinToString(",", "[[", "]]"))},
            "paths":${source("MultiLineString", paths.joinToString(",", "[", "]"))},
            "homes":${source("MultiPolygon", houses.joinToString(",", "[", "]"))},
            "streets":${source("MultiLineString", streets.joinToString(",", "[", "]"))},
            "avenue":${source("LineString", "[${point(-720,0)},${point(720,0)}]")}
          },
          "layers":[
            {"id":"ground","type":"background","paint":{"background-color":"#f4f1e9"}},
            {"id":"park","type":"fill","source":"park","paint":{"fill-color":"#a4d6ad"}},
            {"id":"water","type":"fill","source":"canal","paint":{"fill-color":"#91cde2"}},
            {"id":"paths","type":"line","source":"paths","paint":{"line-color":"#fbfff1","line-width":2,"line-dasharray":[3,1]}},
            {"id":"buildings","type":"fill","source":"homes","paint":{"fill-color":"#dfd6c9","fill-outline-color":"#c8bfaf"}},
            {"id":"curb","type":"line","source":"streets","paint":{"line-color":"#c3bfb5","line-width":["interpolate",["exponential",2],["zoom"],15,4,19,76]}},
            {"id":"paving","type":"line","source":"streets","paint":{"line-color":"#ffffff","line-width":["interpolate",["exponential",2],["zoom"],15,3,19,72]}},
            {"id":"main","type":"line","source":"avenue","paint":{"line-color":"#f7c975","line-width":["interpolate",["exponential",2],["zoom"],15,4,19,80]}}
          ]
        }
        """.trimIndent()
    }
}
