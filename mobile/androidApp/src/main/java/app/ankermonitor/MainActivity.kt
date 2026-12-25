package app.ankermonitor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.ankermonitor.ui.AnkerTheme
import app.ankermonitor.ui.App
import app.ankermonitor.ui.MainViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels {
        viewModelFactory {
            initializer {
                val container = appContainer
                MainViewModel(container.storage, container.api, container.poller) {
                    container.refreshWidget()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AnkerTheme { App(viewModel) }
        }
    }

    override fun onStart() {
        super.onStart()
        appContainer.refreshWidget()
    }

    override fun onStop() {
        super.onStop()
        // アプリを離れてホーム画面に戻ると、次に目に入るのはウィジェット。画面の回転では読み直さない
        if (!isChangingConfigurations) appContainer.refreshWidget()
    }
}
