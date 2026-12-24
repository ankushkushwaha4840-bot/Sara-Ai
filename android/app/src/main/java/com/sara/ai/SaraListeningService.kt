package com.sara.ai

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.content.ContextCompat
import com.openwakeword.OpenWakeWord

class SaraListeningService : Service() {

    companion object {
        const val CHANNEL_ID = "sara_listening_channel"
        const val NOTIFICATION_ID = 1001
        private const val TAG = "SARA_WAKE"
    }

    private var detector: OpenWakeWord? = null

    override fun onCreate() {
        super.onCreate()

        val manager = getSystemService(NotificationManager::class.java)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "SARA Listening",
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }

        val notification = createNotification("Checking microphone...")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        testMicrophoneThenStartDetector()
    }

    private fun createNotification(message: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }

        return builder
            .setContentTitle("SARA AI")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
    }

    private fun updateStatus(message: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, createNotification(message))
    }

    private fun testMicrophoneThenStartDetector() {
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            updateStatus("ERROR: Microphone permission missing")
            stopSelf()
            return
        }

        Thread {
            var recorder: AudioRecord? = null

            try {
                val minBuffer = AudioRecord.getMinBufferSize(
                    16000,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )

                if (minBuffer <= 0) {
                    updateStatus("MIC TEST FAILED: buffer error $minBuffer")
                    stopSelf()
                    return@Thread
                }

                recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    16000,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBuffer, 5120)
                )

                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    updateStatus("MIC TEST FAILED: recorder not initialized")
                    stopSelf()
                    return@Thread
                }

                recorder.startRecording()

                val samples = ShortArray(1280)
                val readCount = recorder.read(samples, 0, samples.size)

                if (readCount <= 0) {
                    updateStatus("MIC TEST FAILED: audio read $readCount")
                    stopSelf()
                    return@Thread
                }

                Log.i(TAG, "Microphone test passed. Samples=$readCount")
                updateStatus("Mic test passed; starting Hey Jarvis detector...")

            } catch (e: Exception) {
                Log.e(TAG, "Microphone test failed", e)
                updateStatus("MIC TEST ERROR: ${e.javaClass.simpleName}")
                stopSelf()
                return@Thread
            } finally {
                try {
                    recorder?.stop()
                } catch (_: Exception) {
                }
                recorder?.release()
            }

            startWakeWordDetector()
        }.start()
    }

    private fun startWakeWordDetector() {
        try {
            detector = OpenWakeWord.Builder(applicationContext)
                .setModel(OpenWakeWord.BuiltInModel.HEY_JARVIS)
                .setThreshold(0.5f)
                .build()

            detector?.start { score ->
                Log.i(TAG, "Wake word detected. Score=$score")
                updateStatus("Hey Jarvis detected!")
            }

            Log.i(TAG, "Wake word detector start requested")
        } catch (e: Exception) {
            Log.e(TAG, "Detector start failed", e)
            updateStatus("DETECTOR ERROR: ${e.javaClass.simpleName}")
            stopSelf()
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        detector?.stop()
        detector?.release()
        detector = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
