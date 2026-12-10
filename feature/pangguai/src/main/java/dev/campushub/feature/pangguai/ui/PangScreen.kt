package dev.campushub.feature.pangguai.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.campushub.core.ui.component.AmountText
import dev.campushub.core.ui.component.CampusCard
import dev.campushub.core.ui.component.CampusTopBar
import dev.campushub.core.ui.component.EmptyState
import dev.campushub.core.ui.component.SectionBlock
import dev.campushub.core.ui.component.StatusBadge
import dev.campushub.core.ui.theme.CampusTokens
import dev.campushub.core.ui.theme.DeviceVisualState
import dev.campushub.feature.pangguai.data.Sku
import dev.campushub.feature.pangguai.data.TimeOption
import dev.campushub.feature.pangguai.domain.DeviceState

/**
 * 吹风机主界面。
 *
 * 结构上是一个"状态机页面"：每个 [Step] 对应一段界面，
 * 不做成多个 Activity，因为支付回来、BLE 回来都要落回同一处。
 *
 * 本页**不自带 Scaffold / 底部导航** —— 导航栏由 app 层统一提供，
 * 否则嵌套 Scaffold 会导致系统栏 inset 被加两次。
 * [snackbar] 也由外层托管，这样切 tab 时提示不会消失。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PangScreen(
    viewModel: PangViewModel,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onLogout: () -> Unit = {},
    snackbar: SnackbarHostState,
    /** 从设置页「手动输入设备编号」进来时，直接把输入框弹出来 */
    openManualInput: Boolean = false,
    onManualInputOpened: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showManualInput by remember { mutableStateOf(false) }

    LaunchedEffect(openManualInput) {
        if (openManualInput) {
            showManualInput = true
            onManualInputOpened()
        }
    }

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

    Column(modifier.fillMaxSize()) {
        CampusTopBar(
            title = "吹风机",
            subtitle = "胖乖生活 · 单账号在线",
            onBack = onBack,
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

        // weight 而不是 fillMaxSize：TopBar 之外的高度才是它的可用空间
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when (state.step) {
                Step.Login -> LoginPane(
                    state = state,
                    onPhone = viewModel::onPhoneChange,
                    onSms = viewModel::onSmsChange,
                    onSend = viewModel::sendSmsCode,
                    onLogin = viewModel::login,
                )

                // 空态居中显示：贴着标题放会显得像加载没完成
                Step.Idle -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        title = "扫一下吹风机上的二维码",
                        description = "支持胖乖生活的设备码",
                        action = {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Button(onClick = onScan) {
                                    Icon(Icons.Default.QrCodeScanner, null)
                                    Spacer(Modifier.size(8.dp))
                                    Text("扫码")
                                }
                                // 相机坏了 / 码磨损时的兜底。设备上通常印着串号
                                TextButton(onClick = { showManualInput = true }) {
                                    Text("手动输入设备编号")
                                }
                            }
                        },
                    )
                }

                else -> DevicePane(
                    state = state,
                    viewModel = viewModel,
                    onScan = onScan,
                )
            }
        }
    }

    if (showManualInput) {
        ManualDeviceInputDialog(
            onDismiss = { showManualInput = false },
            onConfirm = { code ->
                showManualInput = false
                viewModel.onScanned("SN", code)
            },
        )
    }
}

/**
 * 手动输入设备编号。
 *
 * 场景：相机权限被拒、镜头脏、二维码磨损。
 * 设备本体上一般印着同样的串号，直接输就行。
 */
@Composable
private fun ManualDeviceInputDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("输入设备编号") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "设备上印的串号（15 位数字），或直接粘贴二维码里的内容。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.trim() },
                    singleLine = true,
                    label = { Text("设备编号") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text) },
                enabled = text.isNotBlank(),
            ) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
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
        // 口位选择：服务端一个口一个 SKU，name 就是「左边1号」「右边2号」
        if (state.skus.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.skus.forEach { sku ->
                    val on = sku.skuId == state.selectedSku?.skuId
                    if (on) {
                        Button(
                            onClick = { viewModel.selectSku(sku) },
                            shape = RoundedCornerShape(CampusTokens.RadiusTab),
                        ) { Text(sku.feature ?: sku.name ?: "口位") }
                    } else {
                        OutlinedButton(
                            onClick = { viewModel.selectSku(sku) },
                            shape = RoundedCornerShape(CampusTokens.RadiusTab),
                        ) { Text(sku.feature ?: sku.name ?: "口位") }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        Text("选择吹风时间", style = MaterialTheme.typography.labelLarge)

        when {
            state.skuLoading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text("正在读取档位…", style = MaterialTheme.typography.bodySmall)
                }
            }

            // 拿不到就直说，绝不拿假数据顶上
            state.skuError != null -> {
                Text(
                    "档位读取失败：${state.skuError}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                OutlinedButton(
                    onClick = { state.device?.let { viewModel.loadSkus(it.goodsId) } },
                    shape = RoundedCornerShape(CampusTokens.RadiusTab),
                ) { Text("重试") }
            }

            state.timeOptions.isEmpty() -> {
                Text(
                    "这台设备没有返回可用时长",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            else -> state.timeOptions.forEach { opt ->
                TimeRow(
                    option = opt,
                    selected = opt.minutes == state.selectedTime?.minutes,
                    onClick = { viewModel.selectTime(opt) },
                )
            }
        }

        // 询价接口（/trade/preview/v2）**不认时长**：下单项里没地方塞 perPrice.specId，
        // 所以它永远只返回这个口位的基准价（Sku.price），不会变成 0.4/0.6/0.8。
        // 这是接口的已知行为，不是异常 —— 之前每到非最贵档就弹红字，等于天天误报。
        // 只有返回值和「价目表」「口位基准价」都对不上时才说明真出了问题。
        val quoted = state.quotedPrice
        val listed = state.selectedTime?.price
        val base = state.selectedSku?.effectivePrice
        val previewMismatch = quoted != null && listed != null &&
            kotlin.math.abs(quoted - listed) > 0.001
        val previewBroken = previewMismatch &&
            (base == null || kotlin.math.abs(quoted - base) > 0.001)

        when {
            previewBroken -> Text(
                "预结算返回 ${formatYuan(quoted)}，与价目表 ${formatYuan(listed)} 都对不上。" +
                    "实际扣款以支付宝支付页金额为准。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            // 选了比牌价便宜的档位，询价只能按牌价估 —— 说清楚，但不用红字
            previewMismatch -> Text(
                "实际扣款金额以支付宝支付页为准。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
            // 按钮上显示价目表的价（和官方一致）；
            // 服务端预结算若给出不同金额，在下方单独提示，不在这里混用。
            val listed = state.selectedTime?.price
            Text(if (listed != null) "确认并支付 ${formatYuan(listed)}" else "确认并支付")
        }
    }

    TextButton(onClick = onScan, modifier = Modifier.fillMaxWidth()) {
        Text("换一台设备")
    }
}

/**
 * 时长档位行。
 *
 * 样式对齐官方小程序：一行一个档位，左侧时长、右侧价格，
 * 选中项加主色描边。用 Surface + Row 而不是 Button，
 * 因为 Button 的内边距会把「左文字 / 右价格」挤成居中，
 * 而且选中态需要的是描边而不是填充。
 */
@Composable
private fun TimeRow(option: TimeOption, selected: Boolean, onClick: () -> Unit) {
    val border = if (selected) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CampusTokens.RadiusTab),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = border,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Schedule,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "${option.minutes}分钟",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = formatYuan(option.price),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}

/** 价格展示：1.0 → ¥1，0.8 → ¥0.8。 */
private fun formatYuan(v: Double?): String {
    if (v == null) return "—"
    val rounded = Math.round(v * 100) / 100.0
    return if (rounded % 1.0 == 0.0) "¥${rounded.toInt()}" else "¥$rounded"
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
