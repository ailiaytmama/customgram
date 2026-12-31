package app.customgram

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import app.customgram.core.Tg
import app.customgram.ui.Nav
import app.customgram.ui.Root
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        if (savedInstanceState == null) handle(intent)
        setContent { Root() }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handle(intent) }
    private fun handle(i: Intent?) {
        i?.getLongExtra("chat", 0L)?.takeIf { it != 0L }?.let { Nav.pendingChat.value = it }
        // A link may come from any page or app, so the person confirms it before it is used.
        if (i?.action == Intent.ACTION_VIEW && i.data != null) Nav.pendingProxy.value = i.data.toString()
    }
}
