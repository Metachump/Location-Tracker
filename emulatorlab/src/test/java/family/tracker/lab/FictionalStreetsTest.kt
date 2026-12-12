package family.tracker.lab

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FictionalStreetsTest {
    private val style = JSONObject(FictionalStreets.style())

    @Test fun styleIsSelfContained() {
        assertEquals(8, style.getInt("version"))
        assertEquals(setOf("version", "sources", "layers"), style.keys().asSequence().toSet())
        assertFalse(style.toString().contains("://"))
        val sources = style.getJSONObject("sources")
        for (key in sources.keys().asSequence().toSet()) {
            val source = sources.getJSONObject(key)
            assertEquals(setOf("type", "data"), source.keys().asSequence().toSet())
            assertEquals("geojson", source.getString("type"))
            val data = source.getJSONObject("data")
            assertEquals("Feature", data.getString("type"))
            assertTrue(data.getJSONObject("geometry").getJSONArray("coordinates").length() > 0)
        }
    }

    @Test fun layersResolveToLocalGeometry() {
        val sources = style.getJSONObject("sources")
        val layers = style.getJSONArray("layers")
        val ids = mutableSetOf<String>()
        for (i in 0 until layers.length()) {
            val layer = layers.getJSONObject(i)
            assertTrue(ids.add(layer.getString("id")))
            if (layer.getString("type") != "background") assertTrue(sources.has(layer.getString("source")))
        }
        assertTrue(ids.containsAll(listOf("park", "water", "buildings", "paving", "main")))
    }

    @Test fun polygonRingsAreClosed() {
        val sources = style.getJSONObject("sources")
        for (name in listOf("park", "canal", "homes")) {
            val geometry = sources.getJSONObject(name).getJSONObject("data").getJSONObject("geometry")
            val coords = geometry.getJSONArray("coordinates")
            val polygons = if (geometry.getString("type") == "Polygon") listOf(coords)
                else (0 until coords.length()).map { coords.getJSONArray(it) }
            for (polygon in polygons) {
                val ring = polygon.getJSONArray(0)
                assertTrue(ring.length() >= 4)
                assertEquals(ring.getJSONArray(0).toString(), ring.getJSONArray(ring.length()-1).toString())
            }
        }
    }
}
