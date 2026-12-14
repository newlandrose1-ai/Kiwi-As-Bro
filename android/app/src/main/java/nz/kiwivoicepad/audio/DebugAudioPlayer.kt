package nz.kiwivoicepad.audio

import android.media.MediaPlayer
import java.io.File

class DebugAudioPlayer {

    private var mediaPlayer: MediaPlayer? = null

    fun play(
        file: File,
        onCompleted: () -> Unit,
        onError: () -> Unit,
    ) {
        stop()

        if (!file.exists() || file.length() <= 44L) {
            onError()
            return
        }

        try {
            val player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    stop()
                    onCompleted()
                }
                setOnErrorListener { _, _, _ ->
                    stop()
                    onError()
                    true
                }
                prepare()
                start()
            }
            mediaPlayer = player
        } catch (_: Throwable) {
            stop()
            onError()
        }
    }

    fun stop() {
        val player = mediaPlayer ?: return
        mediaPlayer = null
        try {
            if (player.isPlaying) {
                player.stop()
            }
        } catch (_: IllegalStateException) {
            // Ignore invalid state during teardown
        } finally {
            player.release()
        }
    }
}
