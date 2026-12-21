package at.stefl.quire.places

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Told by the share sheet when the user picked an app for the PDF. Without it the app cannot know
 * whether a share was sent or the sheet closed.
 */
class ShareReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        chosen.tryEmit(Unit)
    }

    companion object {
        private val chosen = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        /** An app was picked in the share sheet of [Share.intent] with a callback. */
        val events: SharedFlow<Unit> = chosen.asSharedFlow()
    }
}
