package dev.campushub.feature.pangguai.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.campushub.core.net.ApiResult
import dev.campushub.feature.pangguai.data.OrderItem
import dev.campushub.feature.pangguai.data.PayTypeOption
import dev.campushub.feature.pangguai.data.Sku
import dev.campushub.feature.pangguai.data.TimeOption
import dev.campushub.feature.pangguai.domain.DeviceSnapshot
import dev.campushub.feature.pangguai.domain.DeviceState
import dev.campushub.feature.pangguai.domain.LoginOutcome
import dev.campushub.feature.pangguai.domain.PangRepository
import dev.campushub.feature.pangguai.domain.StartOutcome
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 吹风机的界面状态。
 *
 * 用一个 sealed 的 [Step] 描述流程阶段，而不是一堆 Boolean。
 * 因为"未登录""设备空闲""已支付待启动""正在计时"是互斥的，
 * 用 Boolean 迟早会出现两个同时为 true 的非法状态。
 */
data class PangUiState(
    val step: Step = Step.Login,
    val phone: String = "",
    val smsCode: String = "",
    val sendingCode: Boolean = false,
    val loggingIn: Boolean = false,
    val error: String? = null,
    val notice: String? = null,

    val device: DeviceSnapshot? = null,
    /** 口位列表（吹风机每台机器有 1~2 个口，每个口是一个 SKU） */
    val skus: List<Sku> = emptyList(),
    val skuLoading: Boolean = false,
    val skuError: String? = null,
    /** 当前选中的口位 */
    val selectedSku: Sku? = null,
    /** 当前选中的时长档位（来自该口的 extAttr.perPrice） */
    val selectedTime: TimeOption? = null,
    /** 服务端询价结果（preview 的 realPrice）；null 表示还没问到或问失败 */
    val quotedPrice: Double? = null,
    val quoting: Boolean = false,
    val payTypes: List<PayTypeOption> = emptyList(),
    val selectedPayType: Int? = null,

    val busy: Boolean = false,
    val remainingSeconds: Int = 0,
    val orders: List<OrderItem> = emptyList(),
    val lastOrderId: String? = null,
) {
    val canSendCode: Boolean get() = phone.length == 11 && !sendingCode && !loggingIn
    val canLogin: Boolean get() = phone.length == 11 && smsCode.length >= 4 && !loggingIn

    /** 当前口位可选的时长档位。 */
    val timeOptions: List<TimeOption> get() = selectedSku?.timeOptions.orEmpty()
}

sealed interface Step {
    /** 需要登录（短信验证码） */
    data object Login : Step

    /** 已登录，等待扫码 */
    data object Idle : Step

    /** 已识别设备，展示详情与档位 */
    data object DeviceReady : Step

    /** 已下单待支付 */
    data object AwaitPay : Step

    /** 已支付，等待启动 */
    data object AwaitStart : Step

    /**
     * 设备离线，需要用户靠近机器用蓝牙兜底。
     *
     * 注意：这不是主路径。在线设备支付后直接云端启动，见 [PangRepository.start]。
     */
    data object NeedsBle : Step

    /** 正在使用，倒计时 */
    data object Running : Step
}

/**
 * 吹风机 ViewModel。
 *
 * 刻意把所有"会花钱"的动作串行化（[PangUiState.busy] 闸门），
 * 避免用户连点导致重复下单 —— 这家的下单接口不幂等。
 */
class PangViewModel(
    private val repo: PangRepository,
    /** 启动时是否已有登录态；有就直接进扫码页。 */
    initialLoggedIn: Boolean = false,
) : ViewModel() {

    private val _state = MutableStateFlow(
        PangUiState(step = if (initialLoggedIn) Step.Idle else Step.Login),
    )
    val state: StateFlow<PangUiState> = _state.asStateFlow()

    /** 记录已支付但未启动的订单，防止重复下单。 */
    private var pendingOrderNo: String? = null
    private var pendingPayType: Int? = null

    /**
     * 启动协程的安全包装。
     *
     * `viewModelScope.launch` 里抛出的任何未捕获异常都会直接崩掉 App。
     * 网络层、序列化、Keystore 都可能抛出预料之外的东西 ——
     * 用户不该因为一次解析失败就丢掉整个界面（尤其是正在计时的订单）。
     *
     * 这里把异常收敛成状态里的错误提示，同时清掉 busy 闸门，
     * 避免界面卡在「加载中」再也点不动。
     */
    private fun launchSafe(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        busy = false,
                        sendingCode = false,
                        loggingIn = false,
                        error = e.message ?: e::class.java.simpleName,
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------- 输入

    fun onPhoneChange(v: String) = _state.update {
        it.copy(phone = v.filter { c -> c.isDigit() }.take(11), error = null)
    }

    fun onSmsChange(v: String) = _state.update {
        it.copy(smsCode = v.filter { c -> c.isDigit() }.take(6), error = null)
    }

    fun dismissError() = _state.update { it.copy(error = null) }
    fun dismissNotice() = _state.update { it.copy(notice = null) }

    /** 扫到了本项目尚未支持的其他运营商设备。 */
    fun onUnsupportedVendor(name: String) {
        _state.update {
            it.copy(error = "这是 $name 的设备，该品类还没有接入")
        }
    }

    /** 退出登录，回到登录页。 */
    fun onLoggedOut() {
        pendingOrderNo = null
        pendingPayType = null
        _state.update {
            it.copy(
                step = Step.Login,
                device = null,
                orders = emptyList(),
                phone = "",
                smsCode = "",
                error = null,
            )
        }
    }

    // ---------------------------------------------------------------- 登录

    fun sendSmsCode() {
        val s = _state.value
        if (!s.canSendCode) return
        launchSafe {
            _state.update { it.copy(sendingCode = true, error = null) }
            when (val r = repo.sendSmsCode(s.phone)) {
                is ApiResult.Ok ->
                    _state.update { it.copy(sendingCode = false, notice = "验证码已发送") }
                is ApiResult.ApiError ->
                    _state.update { it.copy(sendingCode = false, error = r.message) }
                is ApiResult.NetError ->
                    _state.update {
                        it.copy(sendingCode = false, error = r.cause.message ?: "网络错误")
                    }
            }
        }
    }

    fun login() {
        val s = _state.value
        if (!s.canLogin) return
        launchSafe {
            _state.update { it.copy(loggingIn = true, error = null) }
            when (val r = repo.login(s.phone, s.smsCode)) {
                is LoginOutcome.Success ->
                    _state.update { it.copy(loggingIn = false, step = Step.Idle) }
                is LoginOutcome.NeedsBinding ->
                    _state.update {
                        it.copy(
                            loggingIn = false,
                            error = "该手机号是新用户，需要先在官方 App/小程序完成一次绑定，" +
                                "之后再来这里登录。",
                        )
                    }
                is LoginOutcome.Failed ->
                    _state.update { it.copy(loggingIn = false, error = r.message) }
            }
        }
    }

    // ---------------------------------------------------------------- 扫码

    /**
     * 处理扫码结果。
     *
     * [field] 来自 core:scan 的路由结果，**必须原样用** ——
     * 胖乖按字段名查不同的库，SN 传成 NQT 会返回 4000。
     */
    fun onScanned(field: String, value: String) {
        // 空 field 说明二维码里没有可用的设备标识，直接报错，不要发请求
        if (field.isBlank() || value.isBlank()) {
            _state.update { it.copy(error = "这个二维码里没有设备标识") }
            return
        }
        launchSafe {
            _state.update { it.copy(busy = true, error = null) }
            when (val r = repo.resolveDevice(field, value)) {
                is ApiResult.Ok -> {
                    val dev = r.data
                    _state.update {
                        it.copy(
                            busy = false,
                            device = dev,
                            step = Step.DeviceReady,
                            skus = emptyList(),
                            selectedSku = null,
                        )
                    }
                    loadSkus(dev.goodsId)
                    loadPayTypes(dev)
                }
                is ApiResult.ApiError ->
                    _state.update { it.copy(busy = false, error = r.message) }
                is ApiResult.NetError ->
                    _state.update {
                        it.copy(busy = false, error = r.cause.message ?: "网络错误")
                    }
            }
        }
    }

    /**
     * 加载时长档位。
     *
     * 之前这里失败是静默忽略的，结果界面拿不到价格就退化成硬编码的
     * 「5/10/15/20 分钟」——用户看到的时长和真实设备对不上。
     * 现在失败会把原因摆出来，宁可显示"加载失败"也不要假数据。
     */
    fun loadSkus(goodsId: Long) {
        launchSafe {
            _state.update { it.copy(skuLoading = true, skuError = null) }
            when (val r = repo.loadSkus(goodsId)) {
                is ApiResult.Ok -> {
                    val list = r.data
                    val first = list.firstOrNull()
                    _state.update {
                        it.copy(
                            skuLoading = false,
                            skuError = null,
                            skus = list,
                            selectedSku = first,
                            // 官方默认落在最长时长，这里保持一致
                            selectedTime = first?.timeOptions?.firstOrNull(),
                        )
                    }
                    refreshQuote()
                }
                is ApiResult.ApiError -> _state.update {
                    it.copy(skuLoading = false, skuError = r.message, skus = emptyList(), selectedSku = null)
                }
                is ApiResult.NetError -> _state.update {
                    it.copy(
                        skuLoading = false,
                        skuError = r.cause.message ?: "档位加载失败",
                        skus = emptyList(),
                        selectedSku = null,
                    )
                }
            }
        }
    }

    private fun loadPayTypes(dev: DeviceSnapshot) {
        launchSafe {
            when (val r = repo.availablePayTypes(dev)) {
                is ApiResult.Ok -> _state.update {
                    it.copy(
                        payTypes = r.data,
                        selectedPayType = r.data.firstOrNull()?.payType,
                    )
                }
                else -> Unit
            }
        }
    }

    /**
     * 选口位（左边 1 号 / 右边 2 号）。
     * 换口后时长档位重新从该口的 perPrice 里取，默认落在最长档。
     */
    fun selectSku(sku: Sku) {
        _state.update { st ->
            st.copy(
                selectedSku = sku,
                selectedTime = sku.timeOptions.firstOrNull(),
                quotedPrice = null,
            )
        }
        refreshQuote()
    }

    /** 选时长。 */
    fun selectTime(option: TimeOption) {
        _state.update { it.copy(selectedTime = option, quotedPrice = null) }
        refreshQuote()
    }

    /**
     * 向服务端询价。
     *
     * 本地价格表只是展示用；真正的账要看 preview 返回的 realPrice。
     * 问不到就把 quotedPrice 留空，UI 会退回本地价并标注「预估」。
     */
    private fun refreshQuote() {
        val s = _state.value
        val dev = s.device ?: return
        val sku = s.selectedSku ?: return
        val time = s.selectedTime ?: return
        launchSafe {
            _state.update { it.copy(quoting = true) }
            val price = repo.quote(dev, sku.skuId ?: 0L, time.minutes)
            _state.update { it.copy(quoting = false, quotedPrice = price) }
        }
    }

    fun selectPayType(t: Int) = _state.update { it.copy(selectedPayType = t) }

    // ---------------------------------------------------------------- 下单 + 支付

    /**
     * 下单并支付。
     *
     * 顺序：createTrade → (余额 ? 直接扣 : prePay + 拉起外部) → 轮询 paid
     */
    fun placeOrderAndPay() {
        val s = _state.value
        val dev = s.device ?: return
        val sku = s.selectedSku ?: return
        val payType = s.selectedPayType ?: return
        if (s.busy) return

        // 已有未完成订单时直接复用，避免重复下单产生 2128
        pendingOrderNo?.let {
            _state.update { st -> st.copy(step = Step.AwaitStart) }
            return
        }

        launchSafe {
            _state.update { it.copy(busy = true, error = null) }

            val created = repo.createOrder(dev, sku.skuId ?: 0L, s.selectedTime?.minutes ?: DEFAULT_MINUTES)
            if (created !is ApiResult.Ok) {
                _state.update {
                    it.copy(busy = false, error = describe(created))
                }
                return@launchSafe
            }
            val orderNo = created.data.tradeNo ?: created.data.effectiveOrderId
            if (orderNo.isNullOrBlank()) {
                _state.update { it.copy(busy = false, error = "下单成功但没拿到订单号") }
                return@launchSafe
            }
            pendingOrderNo = orderNo
            pendingPayType = payType

            _state.update {
                it.copy(step = Step.AwaitPay, lastOrderId = orderNo)
            }

            // 余额支付：零跳转
            if (payType == PAY_TYPE_BALANCE) {
                val paid = repo.payWithBalance(orderNo)
                if (paid !is ApiResult.Ok) {
                    _state.update {
                        it.copy(busy = false, error = describe(paid))
                    }
                    return@launchSafe
                }
            } else {
                // 三方支付：取支付串，交给 UI 拉起
                val param = repo.prePay(orderNo, payType)
                if (param !is ApiResult.Ok) {
                    _state.update { it.copy(busy = false, error = describe(param)) }
                    return@launchSafe
                }
                _state.update {
                    it.copy(
                        busy = false,
                        notice = "请在支付宝完成付款，然后回到这里",
                    )
                }
                // UI 层会拿到 paymentUri（见 state.paymentUri），此处轮询结果
            }

            val ok = repo.pollPaid(orderNo, payType)
            if (!ok) {
                _state.update {
                    it.copy(busy = false, error = "尚未收到支付结果，稍后可点『我已付款』重试")
                }
                return@launchSafe
            }

            _state.update { it.copy(busy = false, step = Step.AwaitStart) }
            startDevice()
        }
    }

    /** 用户从支付宝回来后手动确认。 */
    fun confirmPaid() {
        val orderNo = pendingOrderNo ?: return
        val payType = pendingPayType ?: return
        launchSafe {
            _state.update { it.copy(busy = true, error = null) }
            if (repo.pollPaid(orderNo, payType)) {
                _state.update { it.copy(busy = false, step = Step.AwaitStart) }
                startDevice()
            } else {
                _state.update { it.copy(busy = false, error = "仍未查到支付记录") }
            }
        }
    }

    // ---------------------------------------------------------------- 启动

    fun startDevice() {
        val s = _state.value
        val dev = s.device ?: return
        val orderNo = pendingOrderNo ?: return
        val payType = pendingPayType ?: return
        // 时长以所选档位为准，不要再用界面上的临时值
        val minutes = s.selectedTime?.minutes ?: DEFAULT_MINUTES

        launchSafe {
            _state.update { it.copy(busy = true, error = null) }
            when (val r = repo.start(dev, orderNo, payType)) {
                StartOutcome.Started -> {
                    _state.update {
                        it.copy(busy = false, step = Step.Running)
                    }
                    startCountdown(minutes * 60)
                }
                // 仅设备离线时才需要用户靠近用蓝牙兜底
                StartOutcome.NeedsBle ->
                    _state.update { it.copy(busy = false, step = Step.NeedsBle) }
                is StartOutcome.Failed ->
                    _state.update { it.copy(busy = false, error = r.message) }
            }
        }
    }

    /** BLE 成功回调后进入计时。 */
    fun onBleStarted(minutes: Int) {
        _state.update { it.copy(step = Step.Running) }
        startCountdown(minutes * 60)
    }

    fun onBleFailed(reason: String) {
        _state.update { it.copy(error = reason) }
    }

    private fun startCountdown(totalSeconds: Int) {
        _state.update { it.copy(remainingSeconds = totalSeconds) }
        launchSafe {
            while (_state.value.remainingSeconds > 0) {
                delay(1000)
                _state.update {
                    it.copy(remainingSeconds = (it.remainingSeconds - 1).coerceAtLeast(0))
                }
            }
            _state.update {
                it.copy(notice = "时间到，请取走吹风机")
            }
        }
    }

    // ---------------------------------------------------------------- 订单

    fun loadOrders() {
        launchSafe {
            when (val r = repo.recentOrders()) {
                is ApiResult.Ok -> _state.update { it.copy(orders = r.data) }
                else -> Unit
            }
        }
    }

    fun cancelPending() {
        val orderNo = pendingOrderNo ?: return
        launchSafe {
            repo.cancelOrder(orderNo)
            pendingOrderNo = null
            pendingPayType = null
            _state.update { it.copy(step = Step.DeviceReady, error = null) }
        }
    }

    fun reset() {
        pendingOrderNo = null
        pendingPayType = null
        _state.update {
            it.copy(
                step = if (it.device == null) Step.Idle else Step.DeviceReady,
                device = null,
                skus = emptyList(),
                selectedSku = null,
                remainingSeconds = 0,
                error = null,
                notice = null,
            )
        }
    }

    private fun describe(r: ApiResult<*>): String = when (r) {
        is ApiResult.ApiError -> r.message
        is ApiResult.NetError -> r.cause.message ?: "网络错误"
        is ApiResult.Ok -> ""
    }

    companion object {
        const val PAY_TYPE_ALIPAY = 1
        const val PAY_TYPE_BALANCE = 2
        const val PAY_TYPE_WECHAT = 3

        /** 档位里解析不出分钟数时的兜底。 */
        const val DEFAULT_MINUTES = 5
    }
}
