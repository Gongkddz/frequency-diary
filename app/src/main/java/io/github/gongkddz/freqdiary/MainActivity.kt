package io.github.gongkddz.freqdiary

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.gongkddz.freqdiary.ui.AppViewModel
import io.github.gongkddz.freqdiary.ui.BtFrApp

class MainActivity : ComponentActivity() {
    private lateinit var vm: AppViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vm = AppViewModel(applicationContext)
        enableEdgeToEdge()
        setContent {
            BtFrApp(vm)
        }
    }
}
