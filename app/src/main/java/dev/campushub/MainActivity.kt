package dev.campushub

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.campushub.core.scan.QrScannerScreen
import dev.campushub.core.scan.Vendor
import dev.campushub.core.ui.component.DockItem
import dev.campushub.core.ui.component.NavigationDock
import dev.campushub.core.ui.theme.CampusHubTheme
import dev.campushub.feature.pangguai.ui.PangScreen
import dev.campushub.feature.pangguai.ui.PangViewModel
import kotlinx.coroutines.launch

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
            // 主题偏好存 SharedPreferences，读写都是同步的，首帧就能拿对配色
            var themeMode by remember { mutableStateOf(container.themePrefs.mode) }
            val dark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            // 状态栏图标的明暗要跟着「应用内」的深浅走，不是跟着系统走。
            // 否则强制深色时系统仍按浅色给深色图标，时间电量直接看不见。
            val view = LocalView.current
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }

            CampusHubTheme(darkTheme = dark) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AppRoot(
                        container = container,
                        // 调试用：带 probe_sn 启动时直接落到设备页，方便无相机核对界面
                        initialSn = intent?.getStringExtra(EXTRA_PROBE_SN)?.takeIf { it.isNotBlank() },
                        themeMode = themeMode,
                        onThemeMode = {
                            themeMode = it
                            container.themePrefs.mode = it
                        },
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
 * 当前显示哪一屏。
 *
 * 只有两层的极浅导航：底部三栏 + 一层的设备页。
 * 不值得为它上 Navigation Compose —— 那需要把底栏、返回栈、
 * ViewModel 作用域都重新对齐一遍，收益不够。
 */
private sealed interface Screen {
    data class Tab(val index: Int) : Screen
    data class Vendor(val entry: VendorEntry) : Screen
}

/**
 * 应用骨架：底部三栏（主页 / 设置 / 关于）+ 从主页进入的设备页。
 *
 * 导航栏由这里统一提供，各页面不再自带 Scaffold ——
 * 嵌套 Scaffold 会把系统栏 inset 加两次，底部按钮会被顶飞。
 * 设备页隐藏底栏（返回键在标题栏里），把高度让给设备信息。
 */
@Composable
private fun AppRoot(
    container: AppContainer,
    initialSn: String? = null,
    themeMode: ThemeMode,
    onThemeMode: (ThemeMode) -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(TAB_HOME) }
    var vendorKey by rememberSaveable { mutableStateOf<String?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var manualEntry by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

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
            vendorKey = VendorEntry.PANGGUAI.key
            pangVm.onScanned("SN", initialSn)
        }
    }

    val vendor = VendorEntry.fromKey(vendorKey)

    // 设备页是按「层级」打开的，返回键应该退回主页而不是退出 App
    BackHandler(enabled = vendor != null) { vendorKey = null }

    val items = remember {
        listOf(
            DockItem(Icons.Outlined.Home, "主页"),
            DockItem(Icons.Outlined.Settings, "设置"),
            DockItem(Icons.Outlined.Info, "关于"),
        )
    }

    val screen: Screen = vendor?.let { Screen.Vendor(it) } ?: Screen.Tab(tab)

    // 导航栏参与布局：Content 占 weight(1f)，导航栏自然贴在它下面。
    // 用「内容预留高度」的办法需要猜胶囊高度，换机型/改字体就翻车。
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
                targetState = screen,
                animationSpec = tween(180),
                label = "screen",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { target ->
                when (target) {
                    is Screen.Tab -> when (target.index) {
                        TAB_HOME -> HomeScreen(
                            onOpenVendor = { vendorKey = it.key },
                            onScan = { scanning = true },
                        )

                        TAB_SETTINGS -> SettingsScreen(
                            themeMode = themeMode,
                            onThemeMode = onThemeMode,
                            pangLoggedIn = container.hasPangSession,
                            onLogout = {
                                container.logoutPang()
                                pangVm.onLoggedOut()
                            },
                            onManualInput = {
                                manualEntry = true
                                vendorKey = VendorEntry.PANGGUAI.key
                            },
                        )

                        else -> AboutScreen()
                    }

                    is Screen.Vendor -> when (target.entry) {
                        VendorEntry.UJING -> UjingScreen(onBack = { vendorKey = null })
                        VendorEntry.HUI798 -> Hui798Screen(onBack = { vendorKey = null })
                        VendorEntry.PANGGUAI -> PangScreen(
                            viewModel = pangVm,
                            onBack = { vendorKey = null },
                            onScan = { scanning = true },
                            onLogout = {
                                container.logoutPang()
                                pangVm.onLoggedOut()
                            },
                            snackbar = snackbar,
                            openManualInput = manualEntry,
                            onManualInputOpened = { manualEntry = false },
                        )
                    }
                }
            }

            if (vendor == null) {
                NavigationDock(
                    items = items,
                    selectedIndex = tab,
                    onSelect = { tab = it },
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(bottom = 10.dp),
                )
            }
        }

        if (scanning) {
            QrScannerScreen(
                onResult = { code ->
                    scanning = false
                    // 扫到哪家的码就进哪一屏，用户不用自己找
                    when (code.vendor) {
                        Vendor.PANGGUAI -> {
                            vendorKey = VendorEntry.PANGGUAI.key
                            // 兜底：码里没带 key 时按裸串号处理（部分卡片机器如此）
                            pangVm.onScanned(code.field ?: "SN", code.value ?: code.raw)
                        }
                        Vendor.UJING -> vendorKey = VendorEntry.UJING.key
                        Vendor.HUI798 -> vendorKey = VendorEntry.HUI798.key
                        Vendor.UNKNOWN -> scope.launch {
                            snackbar.showSnackbar(
                                "无法识别这个二维码，可以在设置里手动输入设备编号",
                            )
                        }
                    }
                },
                onCancel = { scanning = false },
            )
        }
    }
}

private const val TAB_HOME = 0
private const val TAB_SETTINGS = 1
private const val TAB_ABOUT = 2
