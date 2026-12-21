package at.stefl.quire

import android.app.Application
import at.stefl.quire.store.Store
import org.opencv.android.OpenCVLoader

/** The app: OpenCV loaded once, and the one [Store] that the screens and the uploads share. */
class QuireApp : Application() {
    val store: Store by lazy { Store.open(this) }

    override fun onCreate() {
        super.onCreate()
        check(OpenCVLoader.initLocal()) { "OpenCV did not load" }
    }
}
