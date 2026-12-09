package dev.campushub

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.campushub.core.scan.QrScannerScreen
import dev.campushub.core.scan.ScannedCode
import dev.campushub.core.scan.Vendor
import dev.campushub.core.ui.theme.CampusHubTheme
import dev.campushub.feature.pangguai.ui.PangScreen
import dev.campushub.feature.pangguai.ui.PangViewModel

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as CampusApp).container

        // 调试用：adb 传入 token，省去每次手输验证码。
        // 正式流程不受影响 —— 不传这个 extra 就走短信登录。
        intent?.getStringExtra(EXTRA_DEBUG_TOKEN)?.takeIf { it.isNotBlank() }?.let {
            container.pangToken = it
        }

        setContent {
            CampusHubTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AppRoot(container)
                }
            }
        }
    }

    private companion object {
        const val EXTRA_DEBUG_TOKEN = "pang_token"
    }
}

@Composable
private fun AppRoot(container: AppContainer) {
    var scanning by remember { mutableStateOf(false) }

    val pangVm: PangViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                PangViewModel(
                    repo = container.pangRepository,
                    initialLoggedIn = container.hasPangSession,
                ) as T
        },
    )

    Box(Modifier.fillMaxSize()) {
        PangScreen(
            viewModel = pangVm,
            onScan = { scanning = true },
            onLogout = {
                container.logoutPang()
                pangVm.onLoggedOut()
            },
        )

        if (scanning) {
            QrScannerScreen(
                onResult = { code -> handleScanned(code, pangVm) { scanning = false } },
                onCancel = { scanning = false },
            )
        }
    }
}

/**
 * 扫码结果分发。
 *
 * 目前只有吹风机一个模块，所以非胖乖的码给出明确提示而不是静默失败 ——
 * 另外两家接入后在这里加分支即可。
 */
private fun handleScanned(
    code: ScannedCode,
    pangVm: PangViewModel,
    close: () -> Unit,
) {
    when (code.vendor) {
        Vendor.PANGGUAI -> {
            // 兜底：码里没带 key 时按裸串号处理（部分中卡机器如此）
            pangVm.onScanned(code.field ?: "SN", code.value ?: code.raw)
            close()
        }
        Vendor.UJING, Vendor.HUI798 -> {
            pangVm.onUnsupportedVendor(code.vendor.displayName)
            close()
        }
        Vendor.UNKNOWN -> {
            pangVm.onUnsupportedVendor("无法识别的二维码")
            close()
        }
    }
}
