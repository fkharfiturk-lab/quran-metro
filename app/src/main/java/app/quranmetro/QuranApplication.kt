package app.quranmetro

import android.app.Application
import app.quranmetro.data.CatalogueRepository
import app.quranmetro.data.DownloadRepository
import app.quranmetro.data.QuranicAudioSource
import app.quranmetro.data.UserStore
import app.quranmetro.playback.PlayerConnection
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Holds the handful of objects the activity and the playback service share. */
class QuranApplication : Application() {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val store by lazy { UserStore(this) }
    val catalogue by lazy { CatalogueRepository(QuranicAudioSource(), File(filesDir, "catalogue")) }
    val downloads by lazy { DownloadRepository(this, store, scope) }
    val player by lazy { PlayerConnection(this, store, scope) }
}
