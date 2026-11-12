package com.subtube.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subtube.app.ui.C
import com.subtube.app.ui.GhostButton
import com.subtube.app.ui.Label
import com.subtube.app.ui.NeonButton
import com.subtube.app.ui.SubTubeTheme
import com.subtube.app.ui.screenGlow

/** Full-screen "access denied" page shown right after something is blocked. */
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
                Box(Modifier.fillMaxSize().background(screenGlow).systemBarsPadding().padding(28.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(
                            Modifier.size(96.dp).border(2.dp, C.Danger, CircleShape).background(C.Danger.copy(alpha = 0.1f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.Lock, null, tint = C.Danger, modifier = Modifier.size(42.dp)) }
                        Label("Access denied", C.Danger, Modifier.padding(top = 10.dp))
                        Text(what.value, color = C.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text(reason.value, color = C.Dim, fontSize = 15.sp, textAlign = TextAlign.Center)
                        Text(
                            "You set this rule yourself, for a reason.",
                            color = C.Dim, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 18.dp),
                        )
                        NeonButton("Open SubTube instead", Modifier.fillMaxWidth()) {
                            startActivity(Intent(this@BlockActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            finish()
                        }
                        GhostButton("Close", Modifier.fillMaxWidth(), C.Dim) { finish() }
                    }
                }
            }
        }
    }
}
