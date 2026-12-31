package us.qif.contentai.tebar.android

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import us.qif.contentai.tebar.ui.TebarApp

/** The surface colour of the app theme. */
private const val SYSTEM_BAR_COLOR = 0xFF131D27.toInt()

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The system bars continue the app's header and bottom bar.
        window.statusBarColor = SYSTEM_BAR_COLOR
        window.navigationBarColor = SYSTEM_BAR_COLOR
        val graph = (application as TebarApplication).graph
        setContent {
            TebarApp(graph = graph, openUrl = ::openWebPage, openSignIn = ::openPage)
        }
        finishSignIn(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        finishSignIn(intent)
    }

    private fun finishSignIn(intent: Intent) {
        val link = intent.takeIf { it.action == Intent.ACTION_VIEW }?.dataString ?: return
        (application as TebarApplication).graph.finishOAuth(link)
    }

    /** Links come from the server, so only web pages are opened. */
    private fun openWebPage(url: String) {
        val uri = Uri.parse(url)
        if (uri.scheme != "https") return
        openPage(url)
    }

    private fun openPage(url: String) {
        val uri = Uri.parse(url)
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            // No browser installed.
        }
    }
}
