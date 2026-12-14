package app.absentmotion.effects

import app.absentmotion.audio.PcmChunk
import app.absentmotion.audio.PcmSource
import app.absentmotion.audio.decodeMonoPcm
import app.absentmotion.audio.sceneHasAudioSpectrum
import app.absentmotion.audio.spectrumAudioUris
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ParticularAndAudioSpectrumTest {
    private val pack = File("../shared/assets/effects")
    private val catalog = EffectCatalog.parse { File(pack, it).inputStream() }

    private class SyntheticPcmSource(
        private val sampleRate: Int,
        private val totalFrames: Int,
        private val amplitude: Short = 16384,
    ) : PcmSource {
        private var readFrames = 0
        override val durationUs: Long = totalFrames * 1_000_000L / sampleRate
        override fun seek(us: Long) {
            readFrames = ((us * sampleRate) / 1_000_000L).toInt().coerceIn(0, totalFrames)
        }

        override fun next(): PcmChunk? {
            if (readFrames >= totalFrames) return null
            val n = minOf(1024, totalFrames - readFrames)
            val data = ShortArray(n * 2) { idx -> if (idx % 2 == 0) amplitude else (-amplitude / 2).toShort() }
            val chunk = PcmChunk().apply {
                pcm = data
                frames = n
                rate = sampleRate
                ptsUs = readFrames * 1_000_000L / sampleRate
            }
            readFrames += n
            return chunk
        }

        override fun close() {}
    }

    @Test fun particularPresetsAndShapeVisibilityWork() {
        val particular = catalog.find("absent.particular")
        assertNotNull(particular)
        particular!!
        assertEquals("procedural", particular.category)
        assertTrue(particular.native)
        assertEquals(11, particular.presets.size)

        val base = particular.instance()
        fun visibleIds(instance: XmlNode) = particular.params.filter { particular.shown(it, instance, 0f) }.map { it.id }.toSet()

        val circleVisible = visibleIds(base)
        assertFalse("shapeRoundness hidden for Circle", "shapeRoundness" in circleVisible)
        assertFalse("starPoints hidden for Circle", "starPoints" in circleVisible)
        assertFalse("ringThickness hidden for Circle", "ringThickness" in circleVisible)
        assertFalse("lineThickness hidden for Circle", "lineThickness" in circleVisible)

        val starInstance = base.copy(children = base.children.map { if (it["name"] == "shape") it.with("value", "5") else it })
        val starVisible = visibleIds(starInstance)
        assertTrue("starPoints shown for Star", "starPoints" in starVisible)
        assertTrue("starInner shown for Star", "starInner" in starVisible)
        assertFalse("ringThickness hidden for Star", "ringThickness" in starVisible)

        for (preset in particular.presets) {
            val inst = particular.instance(preset, 4000)
            assertEquals("absent.particular", inst["id"])
            assertTrue("${preset.name} thumbnail exists", File(pack, particular.thumbnail(preset)).isFile)
        }
    }

    @Test fun audioSpectrumPresetsAndPcmDetectionWork() {
        val spectrum = catalog.find("absent.audiospectrum")
        assertNotNull(spectrum)
        spectrum!!
        assertEquals("procedural", spectrum.category)
        assertTrue(spectrum.native)
        assertEquals(10, spectrum.presets.size)

        for (preset in spectrum.presets) {
            val inst = spectrum.instance(preset, 4000)
            assertEquals("absent.audiospectrum", inst["id"])
            assertTrue("${preset.name} thumbnail exists", File(pack, spectrum.thumbnail(preset)).isFile)
        }

        val withAudioAndSpectrum = Scene.parse(
            """
            <scene width="1080" height="1080" fps="30" totalTime="5000">
              <audio id="10" src="file:///tmp/music.mp3" startTime="0" endTime="5000" />
              <shape id="20" s=".rect" startTime="0" endTime="5000" fillType="color">
                <effect id="absent.audiospectrum" hidden="false" />
              </shape>
            </scene>
            """.trimIndent(),
        )
        assertTrue(sceneHasAudioSpectrum(withAudioAndSpectrum))
        assertEquals(setOf("file:///tmp/music.mp3"), spectrumAudioUris(withAudioAndSpectrum))

        val hiddenSpectrum = Scene.parse(
            """
            <scene width="1080" height="1080" fps="30" totalTime="5000">
              <audio id="10" src="file:///tmp/music.mp3" startTime="0" endTime="5000" />
              <shape id="20" s=".rect" startTime="0" endTime="5000" fillType="color">
                <effect id="absent.audiospectrum" hidden="true" />
              </shape>
            </scene>
            """.trimIndent(),
        )
        assertFalse(sceneHasAudioSpectrum(hiddenSpectrum))
        assertTrue(spectrumAudioUris(hiddenSpectrum).isEmpty())
    }

    @Test fun decodeMonoPcmAveragesChannelsAndCapsLength() {
        val decoded = decodeMonoPcm(SyntheticPcmSource(sampleRate = 48000, totalFrames = 48000 * 3, amplitude = 16384), maxSeconds = 2)
        assertNotNull(decoded)
        val (rate, mono) = decoded!!
        assertEquals(48000, rate)
        assertEquals(48000 * 2, mono.size)
        // L = +16384, R = -8192 -> avg = +4096 -> 4096 / 32768 = 0.125f
        assertEquals(0.125f, mono[0], 1e-4f)
        assertEquals(0.125f, mono[mono.lastIndex], 1e-4f)
    }
}
