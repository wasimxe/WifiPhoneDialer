package com.wifiphonedialer.server.call

import android.content.Context
import android.media.*
import kotlinx.coroutines.*
import java.nio.ByteBuffer

class AudioRouter(private val context: Context) {

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var isRecording = false
    private var isPlaying = false

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    var onAudioDataCaptured: ((ByteArray) -> Unit)? = null

    companion object {
        private const val SAMPLE_RATE = 48000
        private const val CHANNEL_IN = AudioFormat.CHANNEL_IN_MONO
        private const val CHANNEL_OUT = AudioFormat.CHANNEL_OUT_MONO
        private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
        private const val BUFFER_SIZE_FACTOR = 2
    }

    fun startAudioCapture() {
        if (isRecording) return

        val minBufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_IN, AUDIO_FORMAT)
        val bufferSize = minBufferSize * BUFFER_SIZE_FACTOR

        try {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                CHANNEL_IN,
                AUDIO_FORMAT,
                bufferSize
            )

            audioRecord?.startRecording()
            isRecording = true

            scope.launch {
                val buffer = ByteArray(bufferSize)
                while (isRecording && audioRecord != null) {
                    val read = audioRecord?.read(buffer, 0, buffer.size) ?: 0
                    if (read > 0) {
                        val audioData = buffer.copyOf(read)
                        onAudioDataCaptured?.invoke(audioData)
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            stopAudioCapture()
        }
    }

    fun stopAudioCapture() {
        isRecording = false
        audioRecord?.apply {
            stop()
            release()
        }
        audioRecord = null
    }

    fun startAudioPlayback() {
        if (isPlaying) return

        val minBufferSize = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            CHANNEL_OUT,
            AUDIO_FORMAT
        )
        val bufferSize = minBufferSize * BUFFER_SIZE_FACTOR

        try {
            audioTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AUDIO_FORMAT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(CHANNEL_OUT)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            audioTrack?.play()
            isPlaying = true
        } catch (e: Exception) {
            e.printStackTrace()
            stopAudioPlayback()
        }
    }

    fun stopAudioPlayback() {
        isPlaying = false
        audioTrack?.apply {
            stop()
            release()
        }
        audioTrack = null
    }

    fun playAudioData(data: ByteArray) {
        if (!isPlaying || audioTrack == null) return

        try {
            audioTrack?.write(data, 0, data.size)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun release() {
        stopAudioCapture()
        stopAudioPlayback()
        scope.cancel()
    }
}
