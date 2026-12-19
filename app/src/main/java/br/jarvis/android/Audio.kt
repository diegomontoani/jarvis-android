package br.jarvis.android

import android.annotation.SuppressLint
import android.media.*

class Mic(private val onChunk: (ByteArray) -> Unit) {
    @Volatile private var running = false
    private var rec: AudioRecord? = null

    @SuppressLint("MissingPermission")
    fun start() {
        val min = AudioRecord.getMinBufferSize(
            16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val r = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16000,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            maxOf(min, 4096)
        )
        rec = r
        running = true
        r.startRecording()
        Thread {
            val buf = ByteArray(1280)
            while (running) {
                val n = r.read(buf, 0, buf.size)
                if (n > 0) onChunk(buf.copyOf(n))
            }
        }.start()
    }

    fun stop() {
        running = false
        try { rec?.stop() } catch (_: Exception) {}
        rec?.release()
        rec = null
    }
}

class Speaker {
    private val track = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        )
        .setAudioFormat(
            AudioFormat.Builder()
                .setSampleRate(24000)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        )
        .setBufferSizeInBytes(48000)
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()

    init { track.play() }

    fun play(pcm: ByteArray) { track.write(pcm, 0, pcm.size) }

    fun flush() {
        track.pause()
        track.flush()
        track.play()
    }

    fun release() {
        track.stop()
        track.release()
    }
}
