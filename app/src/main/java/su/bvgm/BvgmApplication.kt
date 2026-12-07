package su.bvgm

import android.app.Application
import su.bvgm.data.repository.MediaRepository

class BvgmApplication : Application() {

    lateinit var repository: MediaRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = MediaRepository(this)
    }
}
