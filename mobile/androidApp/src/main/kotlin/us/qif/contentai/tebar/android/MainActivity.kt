package us.qif.contentai.tebar.android

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import us.qif.contentai.tebar.ui.TebarApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as TebarApplication
        val graph = app.graph
        // Not again after rotation: the link has been handled by then.
        if (savedInstanceState == null) intent?.dataString?.let(graph::completeOAuth)
        setContent {
            TebarApp(graph = graph, openUrl = ::openWebPage, background = app.background)
        }
    }

    /** The browser returns here after a sign-in. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.dataString?.let((application as TebarApplication).graph::completeOAuth)
    }

    /** Links come from the server, so only web pages are opened. */
    private fun openWebPage(url: String) {
        val uri = Uri.parse(url)
        if (uri.scheme != "https") return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            // No browser installed.
        }
    }
}
