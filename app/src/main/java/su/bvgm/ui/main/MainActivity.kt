package su.bvgm.ui.main

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import su.bvgm.BvgmApplication
import su.bvgm.data.repository.MediaRepository
import su.bvgm.ui.navigation.AppNavHost
import su.bvgm.ui.theme.BvgmTheme

class MainActivity : FragmentActivity() {

    private val repository: MediaRepository by lazy { (application as BvgmApplication).repository }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            BvgmTheme {
                AppNavHost(activity = this, repository = repository)
            }
        }
    }
}
