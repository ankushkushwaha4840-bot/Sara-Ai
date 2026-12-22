package com.sara.ai

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Bundle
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
                    Triple("Server Error ($responseCode): $response", "NONE", "")
                } else {
                    val json = JSONObject(response)
                    Triple(
                        json.optString("reply", "SARA ko jawab nahi mila."),
                        json.optString("action", "NONE"),
                        json.optString("target", "")
                    )
                }
            } catch (e: Exception) {
                Triple("Connection Error: ${e.message}", "NONE", "")
            }

            activity.runOnUiThread {
                val (answer, action, target) = result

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
                loading = false
                status = "Ready"
                message = ""
                speak(answer)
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
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(45.dp))

            Text(
                "SARA AI",
                color = Color(0xFF00D9FF),
                fontSize = 36.sp
            )

            Text(
                "Your Personal AI Assistant",
                color = Color.White
            )

            Spacer(Modifier.height(20.dp))

            Text(
                status,
                color = Color(0xFF00D9FF),
                fontSize = 14.sp
            )

            Spacer(Modifier.height(25.dp))

            Text(
                reply,
                color = Color.White,
                fontSize = 18.sp
            )

            Spacer(Modifier.height(25.dp))

            OutlinedTextField(
                value = message,
                onValueChange = { message = it },
                label = { Text("Ask SARA anything") },
                modifier = Modifier.fillMaxWidth(),
                enabled = !loading
            )

            Spacer(Modifier.height(15.dp))

            Button(
                onClick = {
                    if (message.isNotBlank()) {
                        sendQuestion(message)
                    }
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(if (loading) "SARA is thinking..." else "Send Message")
            }

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = {
                    if (ContextCompat.checkSelfPermission(
                            activity,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                    ) {
                        micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    } else {
                        micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                enabled = !loading && !listening,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(if (listening) "Listening..." else "🎤 Speak to SARA")
            }

            Spacer(Modifier.height(12.dp))

            OutlinedButton(
                onClick = { speak(reply) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("🔊 Speak Again")
            }
        }
    }
}
