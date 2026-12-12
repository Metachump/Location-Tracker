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
        val file = File(temp.root, RegionalArchive.MONACO.fileName)
        assertNull(RegionalArchive.MONACO.verify(file))
        file.writeText("PMTiles")
        assertNull(RegionalArchive.MONACO.verify(file))
    }

    @Test fun matchingSizeDoesNotBypassVerification() {
        val file = temp.newFile(RegionalArchive.MONACO.fileName)
        file.writeBytes(ByteArray(761425))
        assertNull(RegionalArchive.MONACO.verify(file))
    }

    @Test fun styleHasOneLocalSourceAndNoRemoteAssets() {
        val directory = File("/private/maps")
        val style = JSONObject(RegionalArchive.MONACO.style(directory))
        assertEquals(setOf("version", "sources", "layers"), style.keys().asSequence().toSet())
        val sources = style.getJSONObject("sources")
        assertEquals(1, sources.length())
        val source = sources.getJSONObject("region")
        assertEquals("vector", source.getString("type"))
        assertEquals("pmtiles://file://" + File(directory, RegionalArchive.MONACO.fileName).absolutePath, source.getString("url"))
        val layers = style.getJSONArray("layers")
        for (i in 0 until layers.length()) {
            val layer = layers.getJSONObject(i)
            if (layer.getString("type") != "background") assertEquals("region", layer.getString("source"))
        }
    }
}
