package dev.campushub

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

import dev.campushub.core.scan.QrScannerScreen
import dev.campushub.core.scan.ScannedCode
import dev.campushub.core.scan.Vendor
import dev.campushub.core.ui.component.DockItem
import dev.campushub.core.ui.component.NavigationDock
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

        // 调试用：直接按设备编号跑一遍「扫码 → 详情 → 档位」，结果打日志。
        //   adb shell am start -n dev.campushub/.MainActivity --es probe_sn 865403068317270
        // 用来在没有相机的情况下核对服务端返回结构，不影响正常流程。
        intent?.getStringExtra(EXTRA_PROBE_SN)?.takeIf { it.isNotBlank() }?.let { sn ->
            lifecycleScope.launch {
                val repo = container.pangRepository
                when (val res = repo.resolveDevice("SN", sn)) {
                    is dev.campushub.core.net.ApiResult.Ok -> {
                        val s = res.data
                        android.util.Log.i(
                            "PangProbe",
                            "device: goodsId=${s.goodsId} name=${s.name} state=${s.state} " +
                                "ble=${s.needsBle} tradeMain=${s.tradeMain} shopId=${s.shopId}",
                        )
                        val skus = repo.loadSkus(s.goodsId)
                        android.util.Log.i("PangProbe", "skus: $skus")
                        // 再用 preview 探下单参数（preview 不产生订单）
                        val client = dev.campushub.feature.pangguai.data.PangClient(
                            tokenProvider = { container.pangToken },
                        )
                        if (skus is dev.campushub.core.net.ApiResult.Ok) {
                            skus.data.firstOrNull()?.let { sku ->
                                // 穷举几种可能的「选时长」参数形态，看哪种能让
                                // realPrice 从 1.00 变成 0.4/0.6/0.8。
                                // 全部打 /trade/preview/v2 —— 不产生订单。
                                val variants = listOf(
                                    "amount=5" to """[{"amount":"5","goodsId":"${s.goodsId}","num":"1","skuId":"${sku.skuId}","soldType":"1"}]""",
                                    "amount=5,num=5" to """[{"amount":"5","goodsId":"${s.goodsId}","num":"5","skuId":"${sku.skuId}","soldType":"1"}]""",
                                    "amount=1,num=5" to """[{"amount":"1","goodsId":"${s.goodsId}","num":"5","skuId":"${sku.skuId}","soldType":"1"}]""",
                                    "amount=1" to """[{"amount":"1","goodsId":"${s.goodsId}","num":"1","skuId":"${sku.skuId}","soldType":"1"}]""",
                                )
                                variants.forEach { (label, items) ->
                                    val raw = runCatching {
                                        client.postRaw(
                                            "/trade/preview/v2",
                                            mapOf(
                                                "items" to items,
                                                "promotions" to "[]",
                                                "isAutoSelectPromotion" to "0",
                                                "shopId" to (s.shopId ?: ""),
                                            ),
                                        )
                                    }.getOrElse { "ERR $it" }
                                    val price = Regex("\"realPrice\":\"([^\"]+)\"")
                                        .find(raw)?.groupValues?.getOrNull(1)
                                    android.util.Log.i(
                                        "PangVariant",
                                        "$label -> realPrice=$price",
                                    )
                                }
                            }
                        }
                    }
                    else -> android.util.Log.e("PangProbe", "resolve failed: $res")
                }
            }
        }

        // 调试用：不登录也能验证 Keystore 是否正常。
        //   adb shell am start -n dev.campushub/.MainActivity --ez selftest true
        // 出现「登录闪退」这类问题时先用它排除存储层。
        if (intent?.getBooleanExtra(EXTRA_SELFTEST, false) == true) {
            val result = container.selfTestSecureStore()
            val msg = if (result.isSuccess) {
                "存储自检通过"
            } else {
                "存储自检失败：${result.exceptionOrNull()?.message}"
            }
            android.util.Log.i("CampusHub", msg, result.exceptionOrNull())
            android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
        }

        setContent {
            CampusHubTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AppRoot(
                        container = container,
                        // 调试用：带 probe_sn 启动时直接落到设备页，方便无相机核对界面
                        initialSn = intent?.getStringExtra(EXTRA_PROBE_SN)?.takeIf { it.isNotBlank() },
                    )
                }
            }
        }
    }

    private companion object {
        const val EXTRA_DEBUG_TOKEN = "pang_token"
        const val EXTRA_SELFTEST = "selftest"
        const val EXTRA_PROBE_SN = "probe_sn"
    }
}

/**
 * 四个页签：三个平台 + 关于。
 *
 * 导航栏由这里统一提供，各页面不再自带 Scaffold ——
 * 嵌套 Scaffold 会把系统栏 inset 加两次，底部按钮会被顶飞。
 */
@Composable
private fun AppRoot(container: AppContainer, initialSn: String? = null) {
    var tab by remember { mutableIntStateOf(DEFAULT_TAB) }
    var scanning by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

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

    // 调试入口：带设备号启动时自动加载一次
    LaunchedEffect(initialSn) {
        if (!initialSn.isNullOrBlank()) {
            tab = TAB_PANG
            pangVm.onScanned("SN", initialSn)
        }
    }

    val items = remember {
        listOf(
            DockItem(Icons.Outlined.LocalLaundryService, "洗衣机", available = false),
            DockItem(Icons.Outlined.WaterDrop, "饮水机", available = false),
            DockItem(Icons.Outlined.Air, "吹风机", available = true),
            DockItem(Icons.Outlined.Info, "关于", available = true),
        )
    }

    // 这里不用「内容 padding 预留高度」的做法 —— 那需要猜胶囊高度，
    // 换台机器、换字体大小就会翻车。改成让导航栏参与布局：
    // Content 占 weight(1f)，导航栏自然贴在它下面。
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner),
        ) {
            Crossfade(
                targetState = tab,
                animationSpec = tween(180),
                label = "tab",
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) { index ->
                when (index) {
                    TAB_UJING -> UjingScreen()
                    TAB_HUI798 -> Hui798Screen()
                    TAB_PANG -> PangScreen(
                        viewModel = pangVm,
                        onScan = { scanning = true },
                        onLogout = {
                            container.logoutPang()
                            pangVm.onLoggedOut()
                        },
                        snackbar = snackbar,
                    )
                    TAB_ABOUT -> AboutScreen(
                        onLogout = {
                            container.logoutPang()
                            pangVm.onLoggedOut()
                        },
                    )
                }
            }

            NavigationDock(
                items = items,
                selectedIndex = tab,
                onSelect = { tab = it },
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = 10.dp),
            )
        }

        if (scanning) {
            QrScannerScreen(
                onResult = { code ->
                    // 扫到哪家的码就切到哪一栏，用户不用自己找
                    tab = when (code.vendor) {
                        Vendor.UJING -> TAB_UJING
                        Vendor.HUI798 -> TAB_HUI798
                        else -> TAB_PANG
                    }
                    handleScanned(code, pangVm)
                    scanning = false
                },
                onCancel = { scanning = false },
            )
        }
    }
}

private const val TAB_UJING = 0
private const val TAB_HUI798 = 1
private const val TAB_PANG = 2
private const val TAB_ABOUT = 3

/** 默认落在吹风机 —— 目前唯一能用的模块。 */
private const val DEFAULT_TAB = TAB_PANG

/**
 * 扫码结果分发。
 *
 * 胖乖的码交给 ViewModel；另外两家的码给出明确提示而不是静默失败。
 */
private fun handleScanned(code: ScannedCode, pangVm: PangViewModel) {
    when (code.vendor) {
        Vendor.PANGGUAI -> {
            // 兜底：码里没带 key 时按裸串号处理（部分中卡机器如此）
            pangVm.onScanned(code.field ?: "SN", code.value ?: code.raw)
        }
        Vendor.UJING -> pangVm.onUnsupportedVendor("U净洗衣机")
        Vendor.HUI798 -> pangVm.onUnsupportedVendor("慧生活798 饮水机")
        Vendor.UNKNOWN -> pangVm.onUnsupportedVendor("无法识别的二维码")
    }
}
