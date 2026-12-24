package com.sara.ai

import android.Manifest
import android.content.Intent
import android.media.MediaPlayer
import android.util.Base64
import java.io.File
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Build
import android.util.Log
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SaraApp() }
    }
}

@Composable
fun SaraApp() {
    val activity = LocalContext.current as ComponentActivity

    var message by remember { mutableStateOf("") }
    var reply by remember {
        mutableStateOf("Hello Boss! Main SARA hoon. Aapki kya help karun?")
    }
    var loading by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Ready") }
    var ttsReady by remember { mutableStateOf(false) }

    var tts by remember { mutableStateOf<TextToSpeech?>(null) }

    var lastAudio by remember { mutableStateOf<String?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    fun playSaraAudio(audioBase64: String): Boolean {
        return try {
            mediaPlayer?.release()
            val audioBytes = Base64.decode(audioBase64, Base64.DEFAULT)
            val audioFile = File(activity.cacheDir, "sara_reply.wav")
            audioFile.writeBytes(audioBytes)

            val player = MediaPlayer()
            mediaPlayer = player
            player.setDataSource(audioFile.absolutePath)
            player.setOnCompletionListener {
                it.release()
                if (mediaPlayer === it) mediaPlayer = null
            }
            player.setOnErrorListener { mp, _, _ ->
                mp.release()
                if (mediaPlayer === mp) mediaPlayer = null
                true
            }
            player.prepare()
            player.start()
            true
        } catch (e: Exception) {
            Log.e("SARA_AUDIO", "Playback failed", e)
            false
        }
    }


    DisposableEffect(activity) {
        val engine = TextToSpeech(activity) { result ->
            if (result == TextToSpeech.SUCCESS) {
                ttsReady = true
            }
        }

        tts = engine

        onDispose {
            engine.stop()
            engine.shutdown()
            tts = null
        }
    }

    fun speak(text: String) {
        val engine = tts ?: return
        if (!ttsReady) return

        val hindi = text.any { it in '\u0900'..'\u097F' }
        val locale = if (hindi) Locale("hi", "IN") else Locale.US

        val voices = engine.voices ?: emptySet<Voice>()
        voices.filter { it.locale.language == "hi" || it.locale.language == "en" }.forEach { Log.d("SARA_VOICES", "${it.name} | ${it.locale} | quality=${it.quality} | network=${it.isNetworkConnectionRequired}") }
        val femaleVoice = voices.firstOrNull {
            it.locale.language == locale.language &&
            (it.name.contains("female", true) ||
             it.name.contains("fem", true))
        }

        if (femaleVoice != null) {
            engine.voice = femaleVoice
        } else {
            engine.language = locale
        }

        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "SARA_REPLY")
    }

    fun sendQuestion(question: String) {
        if (question.isBlank() || loading) return

        loading = true
        message = question
        status = "SARA is thinking..."

        Thread {
            val result = try {
                val connection = URL(
                    "http://127.0.0.1:3000/api/sara"
                ).openConnection() as HttpURLConnection

                connection.requestMethod = "POST"
                connection.connectTimeout = 10000
                connection.readTimeout = 30000
                connection.doOutput = true
                connection.setRequestProperty(
                    "Content-Type",
                    "application/json"
                )

                val data = JSONObject()
                    .put("message", question)
                    .toString()

                connection.outputStream.use {
                    it.write(data.toByteArray(Charsets.UTF_8))
                }

                val responseCode = connection.responseCode
                val stream = if (responseCode in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }

                val response = stream.bufferedReader().use {
                    it.readText()
                }
                connection.disconnect()

                if (responseCode !in 200..299) {
                    Triple("Server Error ($responseCode): $response", "NONE", "" to null)
                } else {
                    val json = JSONObject(response)
                    Triple(
                        json.optString("reply", "SARA ko jawab nahi mila."),
                        json.optString("action", "NONE"),
                        json.optString("target", "") to json.optString("audio").takeIf { it.isNotBlank() }
                    )
                }
            } catch (e: Exception) {
                Triple("Connection Error: ${e.message}", "NONE", "" to null)
            }

            activity.runOnUiThread {
                val (answer, action, actionData) = result
                val (target, audio) = actionData

                when (action) {
                    "OPEN_APP" -> {
                        val appName = target.trim().lowercase()
                        val packageName = when (appName) {
                            "youtube" -> "com.google.android.youtube"
                            "whatsapp" -> "com.whatsapp"
                            "instagram" -> "com.instagram.android"
                            "chrome" -> "com.android.chrome"
                            else -> null
                        }

                        if (appName == "settings") {
                            activity.startActivity(
                                Intent(android.provider.Settings.ACTION_SETTINGS)
                            )
                        } else if (packageName != null) {
                            val launchIntent =
                                activity.packageManager.getLaunchIntentForPackage(packageName)
                            if (launchIntent != null) {
                                activity.startActivity(launchIntent)
                            }
                        }
                    }

                    "YOUTUBE_SEARCH" -> {
                        val url = "https://www.youtube.com/results?search_query=${Uri.encode(target)}"
                        activity.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        )
                    }

                    "INSTAGRAM_PROFILE" -> {
                        val username = target.trim().removePrefix("@")
                        if (username.matches(Regex("[A-Za-z0-9._]{1,30}"))) {
                            activity.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://www.instagram.com/$username/")
                                )
                            )
                        }
                    }
                }

                reply = answer
                lastAudio = audio
                loading = false
                status = "Ready"
                message = ""
                if (audio == null || !playSaraAudio(audio)) {
                    speak(answer)
                }
            }
        }.start()
    }

    var speechRecognizer by remember {
        mutableStateOf<SpeechRecognizer?>(null)
    }

    DisposableEffect(activity) {
        if (SpeechRecognizer.isRecognitionAvailable(activity)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(activity)
        }

        onDispose {
            speechRecognizer?.destroy()
            speechRecognizer = null
        }
    }

    var wakeListening by remember { mutableStateOf(false) }

    fun startWakeService() {
        try {
            val serviceIntent = Intent(activity, SaraListeningService::class.java)
            activity.startForegroundService(serviceIntent)
            wakeListening = true
            status = "Wake listening requested. Test phrase: Hey Jarvis"
        } catch (e: Exception) {
            wakeListening = false
            status = "Wake service error: ${e.message}"
        }
    }

    val wakeMicPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startWakeService()
        } else {
            status = "Microphone permission denied for wake listening."
        }
    }

    val wakeNotificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (ContextCompat.checkSelfPermission(
                    activity,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                startWakeService()
            } else {
                wakeMicPermission.launch(Manifest.permission.RECORD_AUDIO)
            }
        } else {
            status = "Allow notifications to use visible wake listening."
        }
    }

    fun requestWakeListening() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                activity,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            wakeNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (ContextCompat.checkSelfPermission(
                activity,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            wakeMicPermission.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            startWakeService()
        }
    }

    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            status = "Listening..."
            listening = true

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }

            speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    status = "Listening..."
                }

                override fun onBeginningOfSpeech() {
                    status = "Haan Boss, boliye..."
                }

                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    status = "Processing voice..."
                }

                override fun onError(error: Int) {
                    listening = false
                    status = "Voice error: $error. Try again."
                }

                override fun onResults(results: Bundle?) {
                    listening = false
                    val spokenText = results
                        ?.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION
                        )?.firstOrNull()

                    if (!spokenText.isNullOrBlank()) {
                        message = spokenText
                        sendQuestion(spokenText)
                    } else {
                        status = "Awaaz samajh nahi aayi. Try again."
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            if (speechRecognizer != null) {
                speechRecognizer?.startListening(intent)
            } else {
                listening = false
                status = "Speech recognition unavailable."
            }
        } else {
            status = "Microphone permission denied."
        }
    }


    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF080D18)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF101B35),
                            Color(0xFF080D18),
                            Color(0xFF160D2C)
                        )
                    )
                )
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(25.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "SARA AI",
                        color = Color(0xFF55DFFF),
                        fontSize = 28.sp
                    )
                    Text(
                        "YOUR PERSONAL AI ASSISTANT",
                        color = Color.LightGray,
                        fontSize = 10.sp
                    )
                }

                Text(
                    "● ONLINE",
                    color = Color(0xFF46F5B0),
                    fontSize = 12.sp
                )
            }

            Spacer(Modifier.height(45.dp))

            Box(
                modifier = Modifier
                    .size(190.dp)
                    .shadow(25.dp, CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                Color(0xFF536BFF),
                                Color(0xFF242A79),
                                Color(0xFF10152E)
                            )
                        ),
                        CircleShape
                    )
                    .border(
                        2.dp,
                        Brush.linearGradient(
                            listOf(
                                Color(0xFF00E5FF),
                                Color(0xFF9B5CFF)
                            )
                        ),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(115.dp)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    Color(0xFF9DCAFF),
                                    Color(0xFF536BFF),
                                    Color(0xFF251A69)
                                )
                            ),
                            CircleShape
                        )
                        .border(
                            2.dp,
                            Color(0xFF9DEBFF),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "S",
                        color = Color.White,
                        fontSize = 65.sp
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            Text(
                "Hello Boss!",
                color = Color.White,
                fontSize = 25.sp
            )

            Text(
                "I'm SARA. Ready to assist you.",
                color = Color(0xFF9DB7D9),
                fontSize = 14.sp
            )

            Spacer(Modifier.height(25.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFF17243B)
                )
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        "✦ SARA'S RESPONSE",
                        color = Color(0xFF55DFFF),
                        fontSize = 13.sp
                    )

                    Spacer(Modifier.height(10.dp))

                    Text(
                        reply,
                        color = Color.White,
                        fontSize = 16.sp
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            OutlinedTextField(
                value = message,
                onValueChange = { message = it },
                label = { Text("Ask SARA anything") },
                modifier = Modifier.fillMaxWidth(),
                enabled = !loading,
                shape = RoundedCornerShape(16.dp)
            )

            Spacer(Modifier.height(14.dp))

            Button(
                onClick = {
                    if (message.isNotBlank()) {
                        sendQuestion(message)
                    }
                },
                enabled = !loading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(55.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF315BEA)
                )
            ) {
                Text(
                    if (loading) "SARA IS THINKING..." else "SEND MESSAGE",
                    fontSize = 15.sp
                )
            }

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = {
                    micPermission.launch(Manifest.permission.RECORD_AUDIO)
                },
                enabled = !loading && !listening,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(55.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF6339B9)
                )
            ) {
                Text(
                    if (listening) "LISTENING..." else "🎤  TALK TO SARA",
                    fontSize = 15.sp
                )
            }

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = { requestWakeListening() },
                enabled = !wakeListening,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF087F8C)
                )
            ) {
                Text("START WAKE WORD LISTENING", fontSize = 14.sp)
            }

            OutlinedButton(
                onClick = {
                    activity.stopService(
                        Intent(activity, SaraListeningService::class.java)
                    )
                    wakeListening = false
                    status = "Wake listening stopped."
                },
                enabled = wakeListening,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text("STOP WAKE WORD LISTENING")
            }

            Spacer(Modifier.height(10.dp))

            OutlinedButton(
                onClick = { if (lastAudio == null || !playSaraAudio(lastAudio!!)) speak(reply) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text("🔊  REPEAT SARA'S VOICE")
            }

            Spacer(Modifier.height(18.dp))

            Text(
                status,
                color = Color(0xFF55DFFF),
                fontSize = 13.sp
            )

            Spacer(Modifier.height(25.dp))
        }
    }
}
