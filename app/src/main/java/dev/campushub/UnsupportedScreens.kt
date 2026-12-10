package dev.campushub

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.campushub.core.ui.component.CampusTopBar
import dev.campushub.core.ui.component.ModulePlaceholder
import dev.campushub.core.ui.theme.CampusTokens

/**
 * U净（洗衣机）占位页。
 *
 * 内容全部来自 docs/protocol/u-jing.md 的实测结论，
 * 让协作者一眼知道「已经摸到哪、还差什么」。
 */
@Composable
fun UjingScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        CampusTopBar(title = "洗衣机", subtitle = "U净", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            ModulePlaceholder(
                icon = Icons.Outlined.LocalLaundryService,
                vendorName = "U净",
                deviceName = "滚筒洗衣机 · 美的",
                subTitle = "协议已完全摸清，但还没写进 App。",
                knownItems = listOf(
                    "包名" to "com.midea.vm.washer",
                    "接口域名" to "phoenix.ujing.online:4443/api/v1/",
                    "鉴权" to "Bearer JWT + x-app-code: BA",
                    "签名" to "业务接口无签名",
                    "扫码接口" to "POST /devices/scanWasherCode（整条二维码原文）",
                    "支付" to "GET /payment/arguments，拉起支付宝",
                    "加固" to "有壳，但业务逻辑在明文 weex js 里",
                ),
                blocker = "起机必须经手机蓝牙近场下发（/ble/command/acquire 取指令帧后写 GATT），" +
                    "需要真机抓包还原分包协议。纯 HTTP 无法远程启动。",
            )
        }
    }
}

/**
 * 慧生活798（饮水机）占位页。
 */
@Composable
fun Hui798Screen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        CampusTopBar(title = "饮水机", subtitle = "慧生活798", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            ModulePlaceholder(
                icon = Icons.Outlined.WaterDrop,
                vendorName = "慧生活798",
                deviceName = "直饮水终端 · 康之源",
                subTitle = "协议已摸清，取水链路无需签名，实现成本最低。",
                knownItems = listOf(
                    "包名" to "com.cloudora.android",
                    "接口域名" to "i.ilife798.com/api/v1/",
                    "鉴权" to "不透明 bearer token + ApplicationType 双 token",
                    "签名" to "取水/账单链路不需要 sign",
                    "授权接口" to "GET /dev/start?did=<设备号>",
                    "结算接口" to "GET /dev/end",
                    "二维码" to "i.hnkzy.com/q/1/<设备号>（设备号在路径里）",
                ),
                blocker = "出水必须由人在饮水机上按【启动/暂停】键，App 只负责授权计费。" +
                    "另外双 token（1,1 设备控制 / 1,5 账户）需要分别维护。",
            )
        }
    }
}
