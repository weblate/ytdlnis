package com.deniscerri.ytdl.ui.downloads

import android.content.Intent
import android.net.Uri
import android.view.View
import android.webkit.MimeTypeMap
import android.widget.ImageView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerControlView
import androidx.media3.ui.PlayerView
import androidx.transition.ChangeBounds
import androidx.transition.TransitionManager
import com.deniscerri.ytdl.R
import com.deniscerri.ytdl.database.models.GalleryFile
import com.deniscerri.ytdl.database.models.HistoryItem
import com.deniscerri.ytdl.ui.adapter.GalleryPreviewAdapter
import com.deniscerri.ytdl.ui.downloadcard.GalleryViewerDialog
import com.deniscerri.ytdl.util.FileUtil
import com.deniscerri.ytdl.util.VideoPlayerUtil
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.squareup.picasso.Callback
import com.squareup.picasso.Picasso
import java.io.File

@OptIn(UnstableApi::class)
class HistoryPreview(private val activity: FragmentActivity, private val sheet: BottomSheetDialog) {
    private val frame = sheet.findViewById<View>(R.id.preview_frame)!!

    fun show(item: HistoryItem) {
        val path = item.downloadPath.singleOrNull()?.takeIf { FileUtil.exists(it) } ?: return
        val uri = if (path.startsWith("content://")) path.toUri() else File(path).toUri()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(path.substringAfterLast('.').lowercase())
        if (mime?.startsWith("image/") == true) showImage(uri) else play(uri)
    }

    private fun showFrame(ratio: Float) {
        frame.isVisible = true
        frame.alpha = 1f
        frame.doOnLayout {
            val height = GalleryPreviewAdapter.stripHeight(listOf(ratio), it.width, it.resources.displayMetrics.heightPixels / 2)
            it.post {
                TransitionManager.beginDelayedTransition(sheet.findViewById(com.google.android.material.R.id.coordinator)!!, ChangeBounds().setDuration(200).excludeChildren(it, true))
                it.updateLayoutParams { this.height = height }
            }
        }
    }

    private fun showImage(uri: Uri) {
        val image = sheet.findViewById<ImageView>(R.id.preview_image)!!
        image.isVisible = true
        Picasso.get().load(uri).resize(MAX_IMAGE_SIZE, MAX_IMAGE_SIZE).centerInside().onlyScaleDown().into(image, object : Callback {
            override fun onSuccess() = showFrame(image.drawable.run { intrinsicWidth.toFloat() / intrinsicHeight })
            override fun onError(e: Exception?) {}
        })
        image.setOnClickListener {
            if (activity.supportFragmentManager.findFragmentByTag(VIEWER_TAG) != null) return@setOnClickListener
            GalleryViewerDialog(listOf(GalleryFile(uri.toString()))).show(activity.supportFragmentManager, VIEWER_TAG)
        }
    }

    private fun play(uri: Uri) {
        val controls = sheet.findViewById<PlayerControlView>(R.id.preview_audio)!!
        val videoView = sheet.findViewById<PlayerView>(R.id.preview_video)!!
        val fullScreenButton = sheet.findViewById<View>(R.id.preview_fullscreen)!!
        val player = VideoPlayerUtil.buildPlayer(activity)
        var playOnResume = false
        player.setAudioAttributes(player.audioAttributes, true)
        frame.isVisible = true
        videoView.isVisible = true
        videoView.player = player
        controls.player = player

        player.addListener(object : Player.Listener {
            override fun onSurfaceSizeChanged(width: Int, height: Int) {
                if (width > 0 && player.playbackState == Player.STATE_IDLE) player.prepare()
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (tracks.isEmpty) return
                val isVideo = tracks.containsType(C.TRACK_TYPE_VIDEO)
                frame.isVisible = isVideo && tracks.isTypeSupported(C.TRACK_TYPE_VIDEO, true)
                if (!isVideo && tracks.isTypeSupported(C.TRACK_TYPE_AUDIO, true)) controls.show()
            }

            override fun onRenderedFirstFrame() {
                if (frame.alpha > 0) return
                showFrame(player.videoSize.run { width * pixelWidthHeightRatio / height })
                if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) player.play() else playOnResume = true
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                videoView.keepScreenOn = isPlaying
            }

            override fun onPlayerError(error: PlaybackException) {
                frame.isVisible = false
                controls.visibility = View.GONE
            }
        })

        val fullScreen = activity.activityResultRegistry.register(FULL_SCREEN_KEY, ActivityResultContracts.StartActivityForResult()) { result ->
            result.data?.let {
                player.seekTo(it.getLongExtra(VideoPlayerActivity.EXTRA_POSITION, 0))
                playOnResume = it.getBooleanExtra(VideoPlayerActivity.EXTRA_PLAYING, true)
            }
        }
        fullScreenButton.setOnClickListener {
            it.isEnabled = false
            fullScreen.launch(Intent(activity, VideoPlayerActivity::class.java).setData(uri)
                .putExtra(VideoPlayerActivity.EXTRA_POSITION, player.currentPosition)
                .putExtra(VideoPlayerActivity.EXTRA_PLAYING, player.playWhenReady))
            player.pause()
        }

        val lifecycleObserver = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                fullScreenButton.isEnabled = true
                if (playOnResume) player.play()
            }
            override fun onPause(owner: LifecycleOwner) {
                playOnResume = player.playWhenReady
                player.pause()
            }
            override fun onDestroy(owner: LifecycleOwner) = sheet.dismiss()
        }
        activity.lifecycle.addObserver(lifecycleObserver)
        sheet.setOnDismissListener {
            activity.lifecycle.removeObserver(lifecycleObserver)
            fullScreen.unregister()
            player.release()
        }

        player.setMediaItem(MediaItem.fromUri(uri))
    }

    private companion object {
        const val MAX_IMAGE_SIZE = 1280
        const val VIEWER_TAG = "galleryViewer"
        const val FULL_SCREEN_KEY = "historyPreviewFullScreen"
    }
}
