package pl.vashats.retrotracker.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import pl.vashats.retrotracker.R
import pl.vashats.retrotracker.audio.PlaybackService
import pl.vashats.retrotracker.audio.Radio
import pl.vashats.retrotracker.music.Serial
import pl.vashats.retrotracker.music.Station
import pl.vashats.retrotracker.music.WavWriter
import java.io.File
import kotlin.concurrent.thread

class MainActivity : ComponentActivity(), Radio.Listener {
    private lateinit var background: RetroBackgroundView
    private lateinit var logo: LogoView
    private lateinit var scope: ScopeView
    private lateinit var scroller: ScrollerView
    private lateinit var window: LinearLayout
    private lateinit var titleBar: TextView
    private lateinit var status: TextView
    private lateinit var info: TextView
    private lateinit var progress: TextView
    private lateinit var footer: TextView
    private lateinit var volumeLabel: TextView
    private lateinit var volume: SeekBar
    private lateinit var buttons: List<TextView>
    private lateinit var playButton: TextView
    private lateinit var prevButton: TextView
    private lateinit var liveButton: TextView
    private lateinit var colorsButton: TextView
    private lateinit var backdropButton: TextView
    private lateinit var shareButton: TextView

    private var font: Typeface? = null
    private var palette = Palettes.all[0]
    private var backdrop = Backdrop.PLASMA
    private val handler = Handler(Looper.getMainLooper())
    private var exporting = false
    private val prefs by lazy { getSharedPreferences("settings", Context.MODE_PRIVATE) }

    private val ticker = object : Runnable {
        override fun run() {
            updateProgress()
            handler.postDelayed(this, 250)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        font = ResourcesCompat.getFont(this, R.font.vt323)

        background = findViewById(R.id.background)
        logo = findViewById(R.id.logo)
        scope = findViewById(R.id.scope)
        scroller = findViewById(R.id.scroller)
        window = findViewById(R.id.window)
        titleBar = findViewById(R.id.title_bar)
        status = findViewById(R.id.status)
        info = findViewById(R.id.info)
        progress = findViewById(R.id.progress)
        footer = findViewById(R.id.footer)
        volumeLabel = findViewById(R.id.volume_label)
        volume = findViewById(R.id.volume)
        prevButton = findViewById(R.id.btn_prev)
        playButton = findViewById(R.id.btn_play)
        liveButton = findViewById(R.id.btn_live)
        colorsButton = findViewById(R.id.btn_colors)
        backdropButton = findViewById(R.id.btn_backdrop)
        shareButton = findViewById(R.id.btn_share)
        buttons = listOf(
            prevButton, playButton, findViewById(R.id.btn_next), liveButton,
            findViewById(R.id.btn_copy), findViewById(R.id.btn_enter), colorsButton, backdropButton, shareButton,
        )

        val root = findViewById<FrameLayout>(R.id.root)
        val content = findViewById<View>(R.id.content)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val pad = (12 * resources.displayMetrics.density).toInt()
            content.setPadding(bars.left + pad, bars.top + pad, bars.right + pad, bars.bottom + pad)
            insets
        }

        fitWindowWidth()
        for (tv in listOf(titleBar, status, info, progress, footer, volumeLabel) + buttons) tv.typeface = font
        logo.typeface = font
        scope.typeface = font
        scroller.typeface = font
        scroller.message = getString(R.string.scroller)

        palette = Palettes.byName(prefs.getString("palette", null))
        backdrop = runCatching { Backdrop.valueOf(prefs.getString("backdrop", "PLASMA")!!) }.getOrDefault(Backdrop.PLASMA)
        Radio.volume = prefs.getInt("volume", 80) / 100f
        volume.progress = (Radio.volume * 100).toInt()
        volume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                Radio.volume = value / 100f
                volumeLabel.text = getString(R.string.volume, value)
                if (fromUser) prefs.edit().putInt("volume", value).apply()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        volumeLabel.text = getString(R.string.volume, volume.progress)

        playButton.setOnClickListener { togglePlay() }
        findViewById<View>(R.id.btn_next).setOnClickListener { generate() }
        prevButton.setOnClickListener { if (!Radio.previous()) toast(R.string.no_previous) }
        liveButton.setOnClickListener { Radio.goLive() }
        findViewById<View>(R.id.btn_copy).setOnClickListener { copySerial() }
        findViewById<View>(R.id.btn_enter).setOnClickListener { enterSerial() }
        colorsButton.setOnClickListener {
            palette = Palettes.all[(Palettes.all.indexOf(palette) + 1) % Palettes.all.size]
            prefs.edit().putString("palette", palette.name).apply()
            applyPalette()
        }
        backdropButton.setOnClickListener {
            backdrop = Backdrop.entries[(backdrop.ordinal + 1) % Backdrop.entries.size]
            prefs.edit().putString("backdrop", backdrop.name).apply()
            background.backdrop = backdrop
            applyPalette()
        }
        shareButton.setOnClickListener { shareWav() }

        background.backdrop = backdrop
        applyPalette()
        Radio.ensureCued()
        Radio.addListener(this)
        onTrackChanged(Radio.current)
        onPlayingChanged(Radio.playing)
        intent?.let { handleIntent(it) }

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !prefs.getBoolean("asked_notifications", false)
        ) {
            prefs.edit().putBoolean("asked_notifications", true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        fitWindowWidth()
    }

    /** On tablets and in landscape the window stays a readable column instead of stretching. */
    private fun fitWindowWidth() {
        val maxW = (540 * resources.displayMetrics.density).toInt()
        val lp = window.layoutParams
        lp.width = if (resources.displayMetrics.widthPixels > maxW * 1.1) maxW else LinearLayout.LayoutParams.MATCH_PARENT
        window.layoutParams = lp
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Accepts a serial shared as plain text from another app. */
    private fun handleIntent(intent: Intent) {
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
            val seed = Regex("[0-9A-Za-z]{5}-[0-9A-Za-z]{5}-[0-9A-Za-z]{5}").find(text)?.value?.let(Serial::decode)
            if (seed != null) { Radio.playSerial(seed); play() } else toast(R.string.bad_serial)
        }
    }

    override fun onResume() {
        super.onResume()
        setAnimating(true)
        handler.post(ticker)
    }

    override fun onPause() {
        setAnimating(false)
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    override fun onDestroy() {
        Radio.removeListener(this)
        super.onDestroy()
    }

    private fun setAnimating(on: Boolean) {
        background.animating = on
        logo.animating = on
        scope.animating = on
        scroller.animating = on
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> togglePlay()
            KeyEvent.KEYCODE_G, KeyEvent.KEYCODE_MEDIA_NEXT -> generate()
            KeyEvent.KEYCODE_L -> Radio.goLive()
            KeyEvent.KEYCODE_LEFT_BRACKET -> volume.progress = (volume.progress - 10).coerceAtLeast(0)
            KeyEvent.KEYCODE_RIGHT_BRACKET -> volume.progress = (volume.progress + 10).coerceAtMost(100)
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    private fun play() = PlaybackService.send(this, PlaybackService.ACTION_PLAY)

    private fun togglePlay() {
        if (Radio.playing) PlaybackService.send(this, PlaybackService.ACTION_STOP) else play()
    }

    private fun generate() {
        Radio.next()
        if (!Radio.playing) play()
    }

    private fun copySerial() {
        val track = Radio.current ?: return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.serial), track.song.serial))
        if (Build.VERSION.SDK_INT < 33) toast(R.string.copied)
    }

    private fun enterSerial() {
        val input = EditText(this).apply {
            hint = "XXXXX-XXXXX-XXXXX"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            typeface = font
            textSize = 24f
            setSingleLine()
        }
        val frame = FrameLayout(this).apply {
            val p = (20 * resources.displayMetrics.density).toInt()
            setPadding(p, p / 2, p, 0)
            addView(input)
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.enter_serial_title)
            .setMessage(R.string.enter_serial_message)
            .setView(frame)
            .setPositiveButton(R.string.play) { _, _ ->
                val seed = Serial.decode(input.text.toString())
                if (seed == null) toast(R.string.bad_serial) else { Radio.playSerial(seed); play() }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun shareWav() {
        val track = Radio.current ?: return
        if (exporting) return
        exporting = true
        shareButton.text = getString(R.string.rendering, 0)
        val song = track.song
        thread(name = "wav-export") {
            val dir = File(cacheDir, "wav").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val safe = song.info.title.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().replace(' ', '_').ifEmpty { "song" }
            val file = File(dir, "${safe}_${song.serial}.wav")
            var lastPct = -1
            val ok = runCatching {
                WavWriter.write(song, file) { p ->
                    val pct = (p * 100).toInt()
                    if (pct != lastPct) { lastPct = pct; handler.post { shareButton.text = getString(R.string.rendering, pct) } }
                }
            }.isSuccess
            handler.post {
                exporting = false
                shareButton.text = getString(R.string.share_wav)
                if (!ok) { toast(R.string.export_failed); return@post }
                val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "audio/wav"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TEXT, "${song.info.title} - ${song.info.group} (${song.serial})")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(send, getString(R.string.share_wav)))
            }
        }
    }

    private fun toast(res: Int) = Toast.makeText(this, res, Toast.LENGTH_SHORT).show()

    override fun onTrackChanged(track: Radio.Track?) {
        val song = track?.song ?: return
        val sb = SpannableStringBuilder()
        fun row(label: String, value: String) {
            val start = sb.length
            sb.append(label.padEnd(10, '.')).append(' ')
            sb.setSpan(ForegroundColorSpan(palette.dim), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val vStart = sb.length
            sb.append(value).append('\n')
            sb.setSpan(ForegroundColorSpan(palette.text), vStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        row(getString(R.string.row_title), song.info.title)
        row(getString(R.string.row_by), song.info.group)
        row(getString(R.string.row_release), song.info.release)
        row(getString(R.string.row_year), song.info.year.toString())
        row(getString(R.string.row_key), song.info.key)
        row(getString(R.string.row_tempo), getString(R.string.bpm, song.bpm))
        row(getString(R.string.row_channels), song.activeChannels.toString())
        row(getString(R.string.row_style), song.info.style)
        row(getString(R.string.row_form), song.info.form)
        row(getString(R.string.row_serial), song.serial)
        sb.delete(sb.length - 1, sb.length)
        info.text = sb
        prevButton.alpha = if (Radio.hasPrevious) 1f else 0.5f
        updateStatus()
        updateProgress()
    }

    override fun onPlayingChanged(playing: Boolean) {
        playButton.text = getString(if (playing) R.string.stop_button else R.string.play_button)
        updateStatus()
    }

    private fun updateStatus() {
        val track = Radio.current
        status.text = when {
            track == null -> getString(R.string.status_tuning)
            track.mode == Radio.Mode.LIVE && Radio.playing -> getString(R.string.status_live)
            track.mode == Radio.Mode.LIVE -> getString(R.string.status_live_off)
            Radio.playing -> getString(R.string.status_own)
            else -> getString(R.string.status_stopped)
        }
        liveButton.alpha = if (track?.mode == Radio.Mode.LIVE) 0.55f else 1f
    }

    private fun fmt(s: Double): String { val t = s.toInt().coerceAtLeast(0); return "%d:%02d".format(t / 60, t % 60) }

    private var lastLiveCheck = 0L

    private fun updateProgress() {
        val track = Radio.current ?: return
        // while the live station is cued but stopped, keep following the station clock
        if (!Radio.playing && track.mode == Radio.Mode.LIVE && android.os.SystemClock.uptimeMillis() - lastLiveCheck > 1000) {
            lastLiveCheck = android.os.SystemClock.uptimeMillis()
            if (Station.at(System.currentTimeMillis()).seed != track.song.seed) { Radio.goLive(); return }
        }
        val song = track.song
        val pos = (if (!Radio.playing && track.mode == Radio.Mode.LIVE) Station.at(System.currentTimeMillis()).offsetSeconds
        else Radio.positionSeconds).coerceAtMost(song.durationSeconds)
        val total = song.durationSeconds
        val cells = 20
        val filled = ((pos / total) * cells).toInt().coerceIn(0, cells)
        progress.text = "${fmt(pos)} [${"#".repeat(filled)}${"-".repeat(cells - filled)}] ${fmt(total)}"
    }

    private fun applyPalette() {
        val p = palette
        val d = resources.displayMetrics.density
        background.palette = p
        logo.palette = p
        scope.palette = p
        scroller.palette = p
        window.background = GradientDrawable().apply {
            setColor(p.panel)
            setStroke((2 * d).toInt(), p.accent)
        }
        titleBar.setBackgroundColor(p.accent)
        titleBar.setTextColor(p.bg)
        status.setTextColor(p.accent2)
        progress.setTextColor(p.accent)
        footer.setTextColor(p.dim)
        volumeLabel.setTextColor(p.dim)
        info.setTextColor(p.text)
        volume.progressTintList = android.content.res.ColorStateList.valueOf(p.accent)
        volume.thumbTintList = android.content.res.ColorStateList.valueOf(p.accent2)
        for (b in buttons) {
            b.setTextColor(p.text)
            b.gravity = Gravity.CENTER
            b.background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), GradientDrawable().apply {
                    setColor(p.accent); setStroke((2 * d).toInt(), p.accent2)
                })
                addState(intArrayOf(), GradientDrawable().apply {
                    setColor(0xCC000000.toInt()); setStroke((1.5f * d).toInt(), p.accent)
                })
            }
        }
        colorsButton.text = getString(R.string.colors_button, p.name.lowercase())
        backdropButton.text = getString(R.string.backdrop_button, backdrop.label)
        onTrackChanged(Radio.current)
    }
}
