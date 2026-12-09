package dev.campushub.feature.pangguai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.campushub.core.ui.component.AmountText
import dev.campushub.core.ui.component.CampusCard
import dev.campushub.core.ui.component.EmptyState
import dev.campushub.core.ui.component.SectionBlock
import dev.campushub.core.ui.component.StatusBadge
import dev.campushub.core.ui.theme.CampusTokens
import dev.campushub.core.ui.theme.DeviceVisualState
import dev.campushub.feature.pangguai.data.Sku
import dev.campushub.feature.pangguai.domain.DeviceState

/**
 * 吹风机主界面。
 *
 * 结构上是一个"状态机页面"：每个 [Step] 对应一段界面，
 * 不做成多个 Activity，因为支付回来、BLE 回来都要落回同一处。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PangScreen(
    viewModel: PangViewModel,
    onScan: () -> Unit,
    onLogout: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.error) {
        state.error?.let {
            snackbar.showSnackbar(it)
            viewModel.dismissError()
        }
    }
    LaunchedEffect(state.notice) {
        state.notice?.let {
            snackbar.showSnackbar(it)
            viewModel.dismissNotice()
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("吹风机 · 胖乖生活") },
                actions = {
                    if (state.step != Step.Login) {
                        IconButton(onClick = { viewModel.loadOrders() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "刷新订单")
                        }
                        IconButton(onClick = onLogout) {
                            Icon(Icons.Default.Logout, contentDescription = "退出登录")
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            when (state.step) {
                Step.Login -> LoginPane(
                    state = state,
                    onPhone = viewModel::onPhoneChange,
                    onSms = viewModel::onSmsChange,
                    onSend = viewModel::sendSmsCode,
                    onLogin = viewModel::login,
                )

                Step.Idle -> EmptyState(
                    title = "扫一下吹风机上的二维码",
                    description = "支持胖乖生活的设备码",
                    action = {
                        Button(onClick = onScan) {
                            Icon(Icons.Default.QrCodeScanner, null)
                            Spacer(Modifier.size(8.dp))
                            Text("扫码")
                        }
                    },
                )

                else -> DevicePane(
                    state = state,
                    viewModel = viewModel,
                    onScan = onScan,
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 登录

@Composable
private fun LoginPane(
    state: PangUiState,
    onPhone: (String) -> Unit,
    onSms: (String) -> Unit,
    onSend: () -> Unit,
    onLogin: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = CampusTokens.SpacingPage, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("登录胖乖生活", style = MaterialTheme.typography.headlineSmall)
        Text(
            "需要一个已经绑定过微信或支付宝的账号。新号请先用官方 App 完成绑定。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
            value = state.phone,
            onValueChange = onPhone,
            label = { Text("手机号") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = state.smsCode,
                onValueChange = onSms,
                label = { Text("验证码") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = onSend,
                enabled = state.canSendCode,
                shape = RoundedCornerShape(CampusTokens.RadiusButton),
            ) {
                if (state.sendingCode) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("获取")
                }
            }
        }

        Button(
            onClick = onLogin,
            enabled = state.canLogin,
            shape = RoundedCornerShape(CampusTokens.RadiusButton),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            if (state.loggingIn) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Text("登录")
            }
        }

        Text(
            "说明：胖乖同一时间只允许一个登录态。你在这边登录后，" +
                "官方 App 会掉线；反之亦然。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ------------------------------------------------------------------ 设备

@Composable
private fun DevicePane(
    state: PangUiState,
    viewModel: PangViewModel,
    onScan: () -> Unit,
) {
    val device = state.device

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = CampusTokens.SpacingPage, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(CampusTokens.SpacingCardGap),
    ) {
        if (device != null) {
            CampusCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            device.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        device.location?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    StatusBadge(
                        state = device.state.toVisual(),
                        text = device.state.label(device.remainMinutes),
                    )
                }

                if (state.step == Step.Running) {
                    SectionBlock {
                        Text("剩余时间", style = MaterialTheme.typography.labelMedium)
                        Text(
                            formatDuration(state.remainingSeconds),
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        when (state.step) {
            Step.DeviceReady -> ReadyPane(state, viewModel, onScan)
            Step.AwaitPay -> AwaitPayPane(state, viewModel)
            Step.AwaitStart -> AwaitStartPane(state, viewModel)
            Step.NeedsBle -> NeedsBlePane(state, viewModel)
            Step.Running -> RunningPane(state, viewModel)
            else -> Unit
        }

        if (state.orders.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("最近订单", style = MaterialTheme.typography.titleMedium)
            state.orders.take(5).forEach { o ->
                CampusCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(o.goodsName ?: "吹风机", style = MaterialTheme.typography.bodyLarge)
                        AmountText(o.amount, style = MaterialTheme.typography.bodyLarge)
                    }
                    Text(
                        o.createTime ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReadyPane(
    state: PangUiState,
    viewModel: PangViewModel,
    onScan: () -> Unit,
) {
    SectionBlock {
        Text("选择时长", style = MaterialTheme.typography.labelLarge)

        if (state.skus.isEmpty()) {
            // 档位接口需要登录态；没拿到时退化为按分钟选
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(5, 10, 15, 20).forEach { m ->
                    OutlinedButton(
                        onClick = { viewModel.setDuration(m) },
                        shape = RoundedCornerShape(CampusTokens.RadiusTab),
                    ) {
                        Text("$m 分钟")
                    }
                }
            }
            Text(
                "当前 ${state.durationMinutes} 分钟",
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            state.skus.forEach { sku ->
                SkuRow(
                    sku = sku,
                    selected = sku.skuId == state.selectedSku?.skuId,
                    onClick = { viewModel.selectSku(sku) },
                )
            }
        }
    }

    if (state.payTypes.isNotEmpty()) {
        SectionBlock {
            Text("支付方式", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.payTypes.forEach { p ->
                    OutlinedButton(
                        onClick = { p.payType?.let(viewModel::selectPayType) },
                        shape = RoundedCornerShape(CampusTokens.RadiusTab),
                    ) {
                        Text(p.payTypeName ?: "支付 ${p.payType}")
                    }
                }
            }
        }
    }

    // 只有离线设备才需要提前告知"靠近机器"；在线设备支付完就启动了
    if (state.device?.needsBle == true &&
        state.device?.state == DeviceState.Offline
    ) {
        SectionBlock {
            Text(
                "这台设备当前离线",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                "付款后需要你走到吹风机旁边，用蓝牙完成启动。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    Button(
        onClick = viewModel::placeOrderAndPay,
        enabled = !state.busy && state.device?.state == DeviceState.Idle,
        shape = RoundedCornerShape(CampusTokens.RadiusButton),
        modifier = Modifier.fillMaxWidth().height(52.dp),
    ) {
        if (state.busy) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            val price = state.selectedSku?.price
            Text(if (price != null) "确认并支付 ¥%.2f".format(price) else "确认并支付")
        }
    }

    TextButton(onClick = onScan, modifier = Modifier.fillMaxWidth()) {
        Text("换一台设备")
    }
}

@Composable
private fun SkuRow(sku: Sku, selected: Boolean, onClick: () -> Unit) {
    val modifier = Modifier.fillMaxWidth()
    if (selected) {
        Button(onClick = onClick, modifier = modifier) {
            SkuRowContent(sku)
        }
    } else {
        OutlinedButton(onClick = onClick, modifier = modifier) {
            SkuRowContent(sku)
        }
    }
}

@Composable
private fun SkuRowContent(sku: Sku) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(sku.name ?: "标准", style = MaterialTheme.typography.bodyLarge)
        AmountText(sku.price, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun AwaitPayPane(state: PangUiState, viewModel: PangViewModel) {
    CampusCard {
        Text("等待支付", style = MaterialTheme.typography.titleMedium)
        Text(
            "订单已创建。若已跳转支付宝，请完成付款后回来点下面的按钮。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = viewModel::confirmPaid,
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(CampusTokens.RadiusButton),
        ) {
            if (state.busy) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Text("我已付款")
            }
        }
        TextButton(onClick = viewModel::cancelPending, modifier = Modifier.fillMaxWidth()) {
            Text("取消这笔订单")
        }
    }
}

@Composable
private fun AwaitStartPane(state: PangUiState, viewModel: PangViewModel) {
    CampusCard {
        Text("准备启动", style = MaterialTheme.typography.titleMedium)
        Button(
            onClick = viewModel::startDevice,
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(CampusTokens.RadiusButton),
        ) {
            if (state.busy) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Text("启动设备")
            }
        }
    }
}

/**
 * 离线设备的蓝牙兜底页。
 *
 * 这只在「设备离线」时出现，不是常规路径 ——
 * 在线设备支付后由服务端直接下发启动，用户不需要做任何额外动作。
 */
@Composable
private fun NeedsBlePane(state: PangUiState, viewModel: PangViewModel) {
    CampusCard {
        Text("这台设备离线了", style = MaterialTheme.typography.titleLarge)
        Text(
            "服务端联系不上机器，只能用蓝牙近距离下发启动指令。" +
                "请走到吹风机旁边（3 米内），打开手机蓝牙后重试。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SectionBlock {
            Text("步骤", style = MaterialTheme.typography.labelLarge)
            Text("1. 打开手机蓝牙", style = MaterialTheme.typography.bodyMedium)
            Text("2. 站到机器旁，让它进入待机闪烁", style = MaterialTheme.typography.bodyMedium)
            Text("3. 点下面按钮完成启动", style = MaterialTheme.typography.bodyMedium)
        }

        Button(
            onClick = { viewModel.startDevice() },
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(CampusTokens.RadiusButton),
        ) {
            if (state.busy) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Text("重试启动")
            }
        }

        Text(
            "如果还是不行，可以打开官方小程序用这笔订单完成启动，费用不会重复收。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun RunningPane(state: PangUiState, viewModel: PangViewModel) {
    CampusCard {
        Text("正在使用", style = MaterialTheme.typography.titleMedium)
        Text(
            "结束前会提醒你。用完记得取走吹风机。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
            onClick = viewModel::reset,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(CampusTokens.RadiusButton),
        ) {
            Text("结束并返回")
        }
    }
}

// ------------------------------------------------------------------ 工具

private fun DeviceState.toVisual(): DeviceVisualState = when (this) {
    DeviceState.Idle -> DeviceVisualState.Idle
    DeviceState.Busy -> DeviceVisualState.Busy
    DeviceState.Fault -> DeviceVisualState.Fault
    DeviceState.Offline -> DeviceVisualState.Offline
}

private fun DeviceState.label(remainMin: Int): String = when (this) {
    DeviceState.Idle -> "空闲"
    DeviceState.Busy -> if (remainMin > 0) "还剩 $remainMin 分钟" else "使用中"
    DeviceState.Fault -> "故障"
    DeviceState.Offline -> "离线"
}

private fun formatDuration(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return "%02d:%02d".format(m, s)
}
