package us.qif.contentai.tebar.android

import android.app.Application
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import us.qif.contentai.tebar.AndroidCredentialStore
import us.qif.contentai.tebar.AndroidMediaFiles
import us.qif.contentai.tebar.RoomStore
import us.qif.contentai.tebar.state.AppGraph

class TebarApplication : Application() {
    val credentials by lazy { AndroidCredentialStore(this) }

    /** One database for the screens and the background check. */
    val store by lazy { RoomStore(this) }
    val background by lazy { AndroidBackgroundControl(this) }

    val graph: AppGraph by lazy {
        AppGraph(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            credentials = credentials,
            store = store,
            files = AndroidMediaFiles(this),
            baseUrl = BuildConfig.API_BASE_URL,
            engine = { OkHttp.create() },
        )
    }
}
