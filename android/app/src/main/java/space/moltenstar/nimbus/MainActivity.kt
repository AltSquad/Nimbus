package space.moltenstar.nimbus

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import space.moltenstar.nimbus.ui.NimbusApp
import space.moltenstar.nimbus.ui.NimbusViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: NimbusViewModel = viewModel()
            NimbusApp(vm = vm)
        }
    }
}
