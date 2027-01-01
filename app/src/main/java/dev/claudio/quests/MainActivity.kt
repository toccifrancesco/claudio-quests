package dev.claudio.quests

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.claudio.quests.ui.QuestsRoot
import dev.claudio.quests.ui.QuestsViewModel
import dev.claudio.design.ClaudioTheme

class MainActivity : ComponentActivity() {
    private val vm: QuestsViewModel by viewModels {
        QuestsViewModel.factory((application as QuestsApp).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK),
        )
        super.onCreate(savedInstanceState)
        setContent {
            ClaudioTheme {
                QuestsRoot(vm)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshToday()
    }

    override fun onStart() {
        super.onStart()
        (application as QuestsApp).container.backup.opened()
    }

    override fun onStop() {
        super.onStop()
        (application as QuestsApp).container.backup.left()
    }
}
