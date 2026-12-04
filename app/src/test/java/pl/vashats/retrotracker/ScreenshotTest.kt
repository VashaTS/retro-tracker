package pl.vashats.retrotracker

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ActivityScenario
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import pl.vashats.retrotracker.audio.Radio
import pl.vashats.retrotracker.music.SongGenerator
import pl.vashats.retrotracker.music.SongRenderer
import pl.vashats.retrotracker.ui.MainActivity
import java.io.File
import java.time.Duration

/**
 * Renders the real MainActivity (real layout, real custom views, real fonts) with Robolectric's native
 * graphics and saves PNGs for the store listing. The scope and VU meters show audio rendered by the real
 * synth for the displayed song. Run with: SCREENSHOTS=1 ./gradlew :app:testReleaseUnitTest --tests '*ScreenshotTest*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w432dp-h864dp-400dpi")
class ScreenshotTest {
    private val outDir = File(System.getenv("SHOT_DIR") ?: "/tmp/shots").apply { mkdirs() }

    private fun setField(name: String, value: Any?) {
        val f = Radio::class.java.getDeclaredField(name)
        f.isAccessible = true
        f.set(Radio, value)
    }

    /** Feeds the scope/VU buffers with real synth output of [seed] around [seconds], as playback would. */
    private fun feedAudio(seed: Long, seconds: Double) {
        val renderer = SongRenderer(SongGenerator.generate(seed), 44100)
        renderer.seek((seconds * 44100).toLong())
        val buf = FloatArray(1024 * 2)
        repeat(40) { renderer.render(buf, 1024) }
        val n = renderer.render(buf, 1024)
        for (i in 0 until 1024) Radio.scope[i] = if (i < n) (buf[i * 2] + buf[i * 2 + 1]) * 0.5f else 0f
        for (c in renderer.levels.indices) Radio.levels[c] = renderer.levels[c]
        setField("scopeWrite", 0)
        setField("level", renderer.levels.max())
    }

    private fun capture(view: View, name: String) {
        val w = view.width; val h = view.height
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val out = Bitmap.createScaledBitmap(bmp, 1080, 2160, true)
        File(outDir, name).outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun clock(ms: Long) = ShadowSystemClock.advanceBy(Duration.ofMillis(ms))

    private fun shot(name: String, seed0: Long, seconds: Double, palette: String, backdrop: String, playing: Boolean, taps: List<Int> = emptyList()) {
        val prefs = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
            .getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
        prefs.edit().putString("palette", palette).putString("backdrop", backdrop).putInt("volume", 80)
            .putBoolean("asked_notifications", true).commit()
        val seed = pl.vashats.retrotracker.music.Rng.mix(seed0 * 7919) and pl.vashats.retrotracker.music.Serial.SEED_MASK
        val song = SongGenerator.generate(seed)
        setField("current", Radio.Track(song, Radio.Mode.OWN))
        setField("positionSeconds", seconds)
        setField("playing", playing)
        if (playing) feedAudio(seed, seconds) else {
            Radio.scope.fill(0f); Radio.levels.fill(0f); setField("level", 0f)
        }
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            sc.onActivity { act ->
                val root = act.findViewById<View>(R.id.root)
                // let the backdrop animation develop (fire/rain/stars need many frames)
                val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                repeat(300) { clock(40); root.draw(Canvas(bmp)) }
                capture(root, name)
            }
        }
    }

    @Test
    fun storeScreenshots() {
        assumeTrue(System.getenv("SCREENSHOTS") == "1")
        shot("1-playing-cobalt-plasma.png", 3L, 40.0, "Cobalt", "PLASMA", true)
        shot("2-phosphor-tunnel.png", 5L, 75.0, "Phosphor", "TUNNEL", true)
        shot("3-amber-fire.png", 11L, 60.0, "Amber", "FIRE", true)
        shot("4-ultraviolet-stars.png", 21L, 90.0, "Ultraviolet", "STARS", true)
        shot("5-ember-rain.png", 42L, 55.0, "Ember", "RAIN", true)
        shot("6-crimson-stopped.png", 2026L, 0.0, "Crimson", "PLASMA", false)
    }
}
