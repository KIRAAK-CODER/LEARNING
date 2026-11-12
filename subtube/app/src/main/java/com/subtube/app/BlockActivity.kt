package com.subtube.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subtube.app.ui.C
import com.subtube.app.ui.IconTile
import com.subtube.app.ui.PrimaryButton
import com.subtube.app.ui.SubTubeTheme

/** Full-screen page shown right after something is blocked. */
class BlockActivity : ComponentActivity() {
    private val what = mutableStateOf("")
    private val reason = mutableStateOf("")

    private fun read(i: Intent?) {
        what.value = i?.getStringExtra("what").orEmpty()
        reason.value = i?.getStringExtra("reason").orEmpty()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        read(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        read(intent)
        setContent {
            SubTubeTheme {
                Box(Modifier.fillMaxSize().background(C.Bg).systemBarsPadding().padding(28.dp)) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        IconTile(Icons.Rounded.Lock, C.Danger, 72)
                        Text("${what.value} is blocked", color = C.Text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 24.dp))
                        Text(reason.value, color = C.Muted, fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                    }
                    Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                        PrimaryButton("Open SubTube", Modifier.fillMaxWidth()) {
                            startActivity(Intent(this@BlockActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            finish()
                        }
                        TextButton(onClick = { finish() }, modifier = Modifier.padding(top = 4.dp)) { Text("Close", color = C.Muted) }
                    }
                }
            }
        }
    }
}
