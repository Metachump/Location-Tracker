package family.tracker.lab

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MonacoArchiveTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun missingAndTruncatedArchivesFailClosed() {
        val file = File(temp.root, MonacoArchive.NAME)
        assertNull(MonacoArchive.verify(file))
        file.writeText("PMTiles")
        assertNull(MonacoArchive.verify(file))
    }

    @Test fun matchingSizeDoesNotBypassVerification() {
        val file = temp.newFile(MonacoArchive.NAME)
        file.writeBytes(ByteArray(761425))
        assertNull(MonacoArchive.verify(file))
    }

    @Test fun styleHasOneLocalSourceAndNoRemoteAssets() {
        val directory = File("/private/maps")
        val style = JSONObject(MonacoArchive.style(directory))
        assertEquals(setOf("version", "sources", "layers"), style.keys().asSequence().toSet())
        val sources = style.getJSONObject("sources")
        assertEquals(1, sources.length())
        val source = sources.getJSONObject("region")
        assertEquals("vector", source.getString("type"))
        assertEquals("pmtiles://file://" + File(directory, MonacoArchive.NAME).absolutePath, source.getString("url"))
        val layers = style.getJSONArray("layers")
        for (i in 0 until layers.length()) {
            val layer = layers.getJSONObject(i)
            if (layer.getString("type") != "background") assertEquals("region", layer.getString("source"))
        }
    }
}
