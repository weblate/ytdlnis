package com.deniscerri.ytdl.ui.downloads

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import androidx.annotation.OptIn
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.deniscerri.ytdl.R
import com.deniscerri.ytdl.ui.BaseActivity
import com.deniscerri.ytdl.util.VideoPlayerUtil

@OptIn(UnstableApi::class)
class VideoPlayerActivity : BaseActivity() {
    private lateinit var player: ExoPlayer
    private var startOrientation = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startOrientation = resources.configuration.orientation
        setContentView(R.layout.activity_video_player)
        val playerView = findViewById<PlayerView>(R.id.video_view)
        val close = findViewById<View>(R.id.close)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, playerView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.video_player)) { root, insets ->
            val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            root.updatePadding(left = cutout.left, top = cutout.top, right = cutout.right)
            insets
        }

        player = VideoPlayerUtil.buildPlayer(this)
        player.setAudioAttributes(player.audioAttributes, true)
        player.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > size.height) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playerView.keepScreenOn = isPlaying
            }
        })
        playerView.player = player
        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { close.visibility = it })
        close.setOnClickListener { finish() }

        player.setMediaItem(MediaItem.fromUri(intent.data!!), intent.getLongExtra(EXTRA_POSITION, 0))
        player.prepare()
        player.playWhenReady = intent.getBooleanExtra(EXTRA_PLAYING, true)
    }

    override fun onStop() {
        super.onStop()
        player.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        player.release()
    }

    override fun finish() {
        if (requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT) return super.finish()
        setResult(RESULT_OK, Intent().putExtra(EXTRA_POSITION, player.currentPosition).putExtra(EXTRA_PLAYING, player.playWhenReady))
        val turnedToLandscape = requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE && startOrientation == Configuration.ORIENTATION_PORTRAIT
        if (!turnedToLandscape) return super.finish()
        player.pause()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        window.decorView.postDelayed({ super.finish() }, ROTATE_BACK_TIMEOUT)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT && newConfig.orientation == Configuration.ORIENTATION_PORTRAIT) super.finish()
    }

    companion object {
        const val EXTRA_POSITION = "position"
        const val EXTRA_PLAYING = "playing"
        private const val ROTATE_BACK_TIMEOUT = 700L
    }
}
