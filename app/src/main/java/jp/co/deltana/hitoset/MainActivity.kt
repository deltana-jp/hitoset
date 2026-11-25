package jp.co.deltana.hitoset

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import jp.co.deltana.hitoset.ui.HitoTheme
import jp.co.deltana.hitoset.ui.WorkoutApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { HitoTheme { WorkoutApp() } }
    }
}
