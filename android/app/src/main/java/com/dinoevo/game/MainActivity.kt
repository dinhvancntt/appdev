package com.dinoevo.game

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.window.OnBackInvokedDispatcher
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** All screens are built in code: Home, Evolution, and the game with its result card. */
class MainActivity : Activity() {
    private lateinit var store: GameStore
    private lateinit var root: FrameLayout
    private var gameView: GameView? = null
    private var screen = Screen.HOME

    private enum class Screen { HOME, EVOLUTION, GAME }

    private val mono: Typeface = Typeface.MONOSPACE
    private val monoBold: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = GameStore(this)
        Sound.init(this, getSharedPreferences("dinoevo.settings", MODE_PRIVATE).getBoolean("muted", false))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        root = FrameLayout(this).apply { setBackgroundColor(Palette.sky) }
        setContentView(root)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android 13+ (and always on Android 16) sends Back here instead of onBackPressed.
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) {
                handleBack()
            }
        }
        // Re-show the open menu once ads are ready, so it gets its banner.
        Ads.onReady = { if (screen == Screen.HOME) showHome() else if (screen == Screen.EVOLUTION) showEvolution() }
        showHome()
        Ads.init(this)
    }

    override fun onDestroy() {
        Ads.onReady = null
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        gameView?.resumeLoop()
        Sound.setForeground(true)
    }

    override fun onPause() {
        gameView?.pauseLoop()
        Sound.setForeground(false)
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = handleBack()

    private fun handleBack() {
        if (screen == Screen.HOME) finish() else showHome()
    }

    @Suppress("DEPRECATION")
    private fun hideSystemBars() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
            )
    }

    // Home

    private fun showHome() {
        screen = Screen.HOME
        clearGame()
        root.removeAllViews()

        val left = column(Gravity.CENTER_HORIZONTAL).apply {
            addView(portrait(store.selected, 130), LinearLayout.LayoutParams(dp(130), dp(130)))
            addView(text("DINOEVO", 38f, monoBold).apply { setPadding(0, dp(10), 0, dp(4)) })
            addView(text("Kỷ lục ${store.bestMeters}m  ·  🧬 ${store.dna}", 14f, mono))
        }

        val right = column(Gravity.FILL_HORIZONTAL).apply {
            val selected = store.selected
            addView(
                menuButton("CHẠY", "Vô tận · ${selected.displayName} · ${selected.ability.title}", true) {
                    startGame(store.endlessConfig())
                },
            )
            addView(
                menuButton("THỬ THÁCH #${store.todayNumber}", dailySubtitle(), store.dailyAttemptsLeft > 0) {
                    store.startDailyAttempt()?.let { startGame(it) }
                },
                spaced(12, fillWidth = true),
            )
            addView(
                menuButton("TIẾN HÓA", "Dùng DNA mở khóa khủng long", true) { showEvolution() },
                spaced(12, fillWidth = true),
            )
            if (store.dailyAttemptsUsed > 0) {
                val share = text("↗ Chia sẻ kết quả hôm nay", 13f, monoBold).apply {
                    setPadding(0, dp(12), 0, dp(4))
                    gravity = Gravity.CENTER
                    setOnClickListener {
                        share(
                            DailyChallenge.shareText(store.todayNumber, store.dailyBestToday, store.dailyAttemptsUsed),
                        )
                    }
                }
                addView(share)
            }
            val sound = text(soundLabel(), 13f, monoBold).apply {
                setPadding(0, dp(10), 0, dp(4))
                gravity = Gravity.CENTER
            }
            sound.setOnClickListener {
                val muted = !Sound.muted
                Sound.setMuted(muted)
                getSharedPreferences("dinoevo.settings", MODE_PRIVATE).edit().putBoolean("muted", muted).apply()
                sound.text = soundLabel()
            }
            addView(sound)
            if (Ads.privacyOptionsRequired) {
                addView(text("🔒 Quyền riêng tư & quảng cáo", 12f, mono).apply {
                    setPadding(0, dp(8), 0, dp(4))
                    gravity = Gravity.CENTER
                    setOnClickListener { Ads.showPrivacyOptions(this@MainActivity) }
                })
            }
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(16), dp(24), dp(16))
            addView(left)
            addView(right, LinearLayout.LayoutParams(dp(340), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = dp(48)
            })
        }
        root.addView(withBanner(centeredScroll(row)))
    }

    private fun soundLabel() = if (Sound.muted) "🔇 Âm thanh: TẮT" else "🔊 Âm thanh: BẬT"

    private fun dailySubtitle(): String {
        val left = store.dailyAttemptsLeft
        if (left == 0) return "Hết lượt · tốt nhất ${store.dailyBestToday}m · mai quay lại"
        return "Cùng map với mọi người · còn $left/${DailyChallenge.ATTEMPTS_PER_DAY} lượt"
    }

    // Evolution

    private fun showEvolution() {
        screen = Screen.EVOLUTION
        clearGame()
        root.removeAllViews()

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(text("‹ Menu", 17f, monoBold).apply {
                setPadding(0, dp(8), dp(16), dp(8))
                setOnClickListener { showHome() }
            })
            addView(
                text("TIẾN HÓA", 22f, monoBold).apply { gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
            addView(text("🧬 ${store.dna} DNA", 17f, monoBold))
        }

        val cards = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(4))
            Species.entries.forEachIndexed { i, species ->
                addView(speciesCard(species), LinearLayout.LayoutParams(dp(168), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (i > 0) leftMargin = dp(14)
                })
            }
        }
        val scroller = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(cards)
        }

        val content = column(Gravity.FILL_HORIZONTAL).apply {
            setPadding(dp(44), dp(16), dp(44), dp(16))
            addView(header)
            addView(scroller, spaced(12))
        }
        root.addView(withBanner(ScrollView(this).apply { addView(content) }))
    }

    private fun speciesCard(species: Species): View {
        val unlocked = store.isUnlocked(species)
        val selected = store.selected == species

        return column(Gravity.CENTER_HORIZONTAL).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setStroke(dp(if (selected) 3 else 1), Palette.ink)
            }
            addView(portrait(species, 72, grayscale = !unlocked), LinearLayout.LayoutParams(dp(72), dp(72)))
            addView(text(species.displayName, 17f, monoBold), spaced(6))
            addView(text(species.ability.title.uppercase(), 12f, monoBold), spaced(6))
            addView(
                text(species.abilityDescription, 11f, Typeface.DEFAULT).apply { gravity = Gravity.CENTER_HORIZONTAL },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(60)).apply { topMargin = dp(6) },
            )
            val action: View = when {
                selected -> text("ĐANG DÙNG", 12f, monoBold).apply { setPadding(0, dp(8), 0, dp(8)) }
                unlocked -> pillButton("CHỌN", filled = false, enabled = true) {
                    store.select(species)
                    showEvolution()
                }
                else -> pillButton("MỞ · 🧬${species.cost}", filled = true, enabled = store.dna >= species.cost) {
                    store.unlock(species)
                    showEvolution()
                }
            }
            addView(action, spaced(6))
        }
    }

    // Game

    private fun startGame(config: RunConfig) {
        screen = Screen.GAME
        clearGame()
        root.removeAllViews()

        lateinit var view: GameView
        view = GameView(this, config) { result ->
            // Ignore late callbacks from a run the player already left.
            if (gameView === view) showResult(result, store.record(result))
        }
        gameView = view
        root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val close = TextView(this).apply {
            text = "✕"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = monoBold
            setTextColor(Palette.ink)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(150, 255, 255, 255))
            }
            setOnClickListener { showHome() }
        }
        root.addView(close, FrameLayout.LayoutParams(dp(46), dp(46)).apply {
            leftMargin = dp(24)
            topMargin = dp(12)
        })
        Sound.setRunning(true)
    }

    private fun showResult(result: RunResult, summary: GameStore.RunSummary) {
        val isDaily = result.config.mode is RunMode.Daily
        val canRetry = if (isDaily) store.dailyAttemptsLeft > 0 else true
        Ads.runFinished()

        val card = column(Gravity.CENTER_HORIZONTAL).apply {
            setPadding(dp(24), dp(20), dp(24), dp(20))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Palette.sky)
                setStroke(dp(2), Palette.ink)
            }
            addView(text(if (summary.isNewBest) "KỶ LỤC MỚI!" else "GAME OVER", 26f, monoBold))
            addView(text("${result.meters} m", 40f, monoBold))
            addView(text("🌵 ${result.cactiPassed}   🐦 ${result.birdsPassed}   ☄ ${result.rocksPassed}   🧬 +${summary.dnaEarned}", 16f, mono))
            if (result.goldOrbs > 0) addView(text("✨ ${result.goldOrbs} orb vàng", 13f, mono), spaced(4))
            summary.dailyBest?.let { addView(text("Tốt nhất hôm nay: $it m", 13f, mono), spaced(4)) }
            if (summary.dnaEarned > 0 && Ads.rewardedAvailable) {
                addView(rewardButton(summary.dnaEarned), spaced(12))
            }

            val buttons = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                if (canRetry) {
                    addView(pillButton("CHƠI LẠI", filled = true, enabled = true) {
                        Ads.maybeShowInterstitial(this@MainActivity) { retry(result.config) }
                    })
                }
                addView(
                    pillButton("↗ Chia sẻ", filled = false, enabled = true) { share(shareText(result, summary)) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        if (canRetry) leftMargin = dp(12)
                    },
                )
                addView(
                    pillButton("MENU", filled = false, enabled = true) {
                        Ads.maybeShowInterstitial(this@MainActivity) { showHome() }
                    },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        leftMargin = dp(12)
                    },
                )
            }
            addView(buttons, spaced(14))
            if (isDaily && !canRetry) {
                addView(text("Hết lượt hôm nay, mai quay lại nhé!", 12f, mono), spaced(10))
            }
        }

        val overlay = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(64, 0, 0, 0))
            isClickable = true // keep taps away from the game underneath
            addView(card, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ))
        }
        root.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** "Watch an ad to double your DNA" — pays out only once per run. */
    private fun rewardButton(earned: Int): View {
        lateinit var button: TextView
        button = text("🎬 Xem quảng cáo: x2 DNA (+$earned 🧬)", 14f, monoBold, Palette.ink).apply {
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(Color.rgb(255, 214, 92))
                setStroke(dp(2), Palette.ink)
            }
            setOnClickListener {
                button.isEnabled = false
                var rewardedNow = false
                Ads.showRewarded(
                    this@MainActivity,
                    onReward = {
                        rewardedNow = true
                        store.addBonusDna(earned)
                    },
                    onClosed = {
                        if (rewardedNow) {
                            button.text = "✓ Đã nhận thêm +$earned 🧬"
                            button.alpha = 0.7f
                        } else {
                            button.visibility = View.GONE
                        }
                    },
                )
            }
        }
        return button
    }

    private fun retry(previous: RunConfig) {
        val config = when (previous.mode) {
            is RunMode.Endless -> store.endlessConfig()
            is RunMode.Daily -> store.startDailyAttempt()
        } ?: return
        startGame(config)
    }

    private fun shareText(result: RunResult, summary: GameStore.RunSummary): String {
        val mode = result.config.mode
        if (mode is RunMode.Daily) {
            return DailyChallenge.shareText(mode.dayNumber, summary.dailyBest ?: result.meters, store.dailyAttemptsUsed)
        }
        return "🦖 Mình vừa chạy ${result.meters}m với ${result.config.species.displayName} trong DinoEvo!"
    }

    private fun clearGame() {
        gameView?.pauseLoop()
        Sound.setRunning(false)
        gameView = null
    }

    private fun share(message: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
        }
        startActivity(Intent.createChooser(intent, "Chia sẻ"))
    }

    // Building blocks

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun spaced(top: Int, fillWidth: Boolean = false) = LinearLayout.LayoutParams(
        if (fillWidth) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
    ).apply { topMargin = dp(top) }

    /** The menu content above a banner ad (when ads are ready and one loads). */
    private fun withBanner(content: View): View {
        val banner = Ads.banner(this) ?: return content
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(banner, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun column(gravity: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        this.gravity = gravity
    }

    private fun centeredScroll(content: View): View = ScrollView(this).apply {
        isFillViewport = true
        addView(FrameLayout(this@MainActivity).apply {
            addView(content, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ))
        })
    }

    private fun text(value: String, sizeSp: Float, face: Typeface, color: Int = Palette.ink) = TextView(this).apply {
        text = value
        typeface = face
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    }

    private fun portrait(species: Species, sizeDp: Int, grayscale: Boolean = false): ImageView {
        val bitmap = DinoTextures(resources, species).jump
        val drawable = BitmapDrawable(resources, bitmap).apply {
            isFilterBitmap = true
            setAntiAlias(true)
        }
        return ImageView(this).apply {
            setImageDrawable(drawable)
            scaleType = ImageView.ScaleType.FIT_CENTER
            minimumWidth = dp(sizeDp)
            minimumHeight = dp(sizeDp)
            if (grayscale) {
                colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
                alpha = 0.6f
            }
        }
    }

    private fun menuButton(title: String, subtitle: String, enabled: Boolean, onClick: () -> Unit): View =
        column(Gravity.START).apply {
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Palette.ink)
            }
            addView(text(title, 17f, monoBold, Palette.sky))
            addView(text(subtitle, 12f, mono, Palette.sky).apply { alpha = 0.8f })
            alpha = if (enabled) 1f else 0.4f
            isEnabled = enabled
            if (enabled) setOnClickListener { onClick() }
        }

    private fun pillButton(label: String, filled: Boolean, enabled: Boolean, onClick: () -> Unit): View =
        text(label, 15f, monoBold, if (filled) Palette.sky else Palette.ink).apply {
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                if (filled) setColor(Palette.ink) else setColor(Color.argb(30, 70, 70, 74))
            }
            alpha = if (enabled) 1f else 0.4f
            isEnabled = enabled
            if (enabled) setOnClickListener { onClick() }
        }
}
