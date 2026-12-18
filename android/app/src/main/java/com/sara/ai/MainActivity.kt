
package com.sara.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SaraApp() }
    }
}

@Composable
fun SaraApp() {
    var message by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf("Hello Boss! Main SARA hoon. Aapki kya help karun?") }
    var loading by remember { mutableStateOf(false) }

    val activity = androidx.compose.ui.platform.LocalContext.current as ComponentActivity

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF080D18)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(60.dp))

            Text("SARA AI", color = Color(0xFF00D9FF), fontSize = 36.sp)

            Text("Your Personal AI Assistant", color = Color.White)

            Spacer(Modifier.height(35.dp))

            Text(reply, color = Color.White, fontSize = 18.sp)

            Spacer(Modifier.height(25.dp))

            OutlinedTextField(
                value = message,
                onValueChange = { message = it },
                label = { Text("Ask SARA anything") },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(15.dp))

            Button(
                onClick = {
                    if (message.isNotBlank() && !loading) {
                        val question = message
                        loading = true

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

                                val response = connection.inputStream
                                    .bufferedReader().use { it.readText() }

                                connection.disconnect()

                                JSONObject(response).optString(
                                    "reply",
                                    "SARA ko jawab nahi mila."
                                )
                            } catch (e: Exception) {
                                "Connection Error: ${e.message}"
                            }

                            activity.runOnUiThread {
                                reply = result
                                loading = false
                            }
                        }.start()

                        message = ""
                    }
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(if (loading) "SARA is thinking..." else "Talk to SARA")
            }
        }
    }
}

