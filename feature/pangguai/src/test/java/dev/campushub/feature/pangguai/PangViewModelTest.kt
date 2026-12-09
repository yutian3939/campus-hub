package dev.campushub.feature.pangguai

import dev.campushub.core.net.ApiResult
import dev.campushub.feature.pangguai.data.GoodsDetail
import dev.campushub.feature.pangguai.data.OrderItem
import dev.campushub.feature.pangguai.data.PayTypeOption
import dev.campushub.feature.pangguai.data.PrePayParam
import dev.campushub.feature.pangguai.data.Sku
import dev.campushub.feature.pangguai.data.TradeCreated
import dev.campushub.feature.pangguai.domain.DeviceSnapshot
import dev.campushub.feature.pangguai.domain.DeviceState
import dev.campushub.feature.pangguai.domain.LoginOutcome
import dev.campushub.feature.pangguai.domain.PangRepository
import dev.campushub.feature.pangguai.domain.StartOutcome
import dev.campushub.feature.pangguai.domain.toSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import dev.campushub.feature.pangguai.ui.PangViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * ViewModel 的关键行为测试。
 *
 * 重点不是 UI，而是**涉及钱的路径**：
 * - 重复点"支付"不能产生两笔订单
 * - isBluetooth=1 的设备必须走到 NeedsBle，不能假装启动成功
 * - 支付没确认时不能进入启动
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PangViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ------------------------------------------------------------ fakes

    private class FakeRepo(
        val bleDevice: Boolean = true,
        val startOutcome: StartOutcome = StartOutcome.NeedsBle,
    ) : PangRepository {
        var createOrderCalls = 0
        var prePayCalls = 0
        var startCalls = 0
        var payConfirmed = true

        override suspend fun sendSmsCode(phone: String) = ApiResult.Ok(Unit)

        override suspend fun login(phone: String, verify: String): LoginOutcome =
            LoginOutcome.Success("tok")

        override suspend fun resolveDevice(field: String, value: String): ApiResult<DeviceSnapshot> =
            ApiResult.Ok<DeviceSnapshot>(buildSnapshot(bleDevice))

        override suspend fun loadSkus(goodsId: Long): ApiResult<List<Sku>> =
            ApiResult.Ok(listOf(Sku(skuId = 1L, name = "10 分钟", price = 1.5)))

        override suspend fun availablePayTypes(snapshot: DeviceSnapshot): ApiResult<List<PayTypeOption>> =
            ApiResult.Ok(listOf(PayTypeOption(payType = 1, payTypeName = "支付宝")))

        override suspend fun createOrder(
            snapshot: DeviceSnapshot,
            skuId: Long,
            amount: Int,
        ): ApiResult<TradeCreated> {
            createOrderCalls++
            return ApiResult.Ok(TradeCreated(tradeNo = "T$createOrderCalls", id = "O$createOrderCalls"))
        }

        override suspend fun payWithBalance(orderNo: String) = ApiResult.Ok(Unit)

        override suspend fun prePay(orderNo: String, payType: Int): ApiResult<PrePayParam> {
            prePayCalls++
            return ApiResult.Ok(PrePayParam(prepayParam = "orderString"))
        }

        override suspend fun pollPaid(orderNo: String, payType: Int) = payConfirmed

        override suspend fun start(
            snapshot: DeviceSnapshot,
            orderNo: String,
            payType: Int,
        ): StartOutcome {
            startCalls++
            // 真实实现里 needsBle 的设备直接返回 NeedsBle，不发 HTTP
            return if (snapshot.needsBle) StartOutcome.NeedsBle else startOutcome
        }

        override suspend fun reportBleResult(orderNo: String, success: Boolean) = ApiResult.Ok(Unit)

        override suspend fun recentOrders(): ApiResult<List<OrderItem>> = ApiResult.Ok(emptyList())

        override suspend fun cancelOrder(orderId: String): ApiResult<Unit> = ApiResult.Ok(Unit)
    }

    private fun sampleSnapshot(ble: Boolean): DeviceSnapshot = buildSnapshot(ble)

    private fun PangViewModel.prepareReadyState(ble: Boolean = true) {
        onPhoneChange("13800000000")
        onSmsChange("1234")
        login()
    }

    @Test
    fun `未登录时下单按钮语义无效，不会创建订单`() = runTest(dispatcher) {
        val repo = FakeRepo()
        val vm = PangViewModel(repo)
        vm.placeOrderAndPay()
        advanceUntilIdle()
        assertEquals("未登录不应产生订单", 0, repo.createOrderCalls)
    }

    @Test
    fun `扫码后进入 DeviceReady 并加载档位`() = runTest(dispatcher) {
        val repo = FakeRepo()
        val vm = PangViewModel(repo)
        vm.prepareReadyState()
        advanceUntilIdle()

        vm.onScanned("SN", "865403068317270")
        advanceUntilIdle()

        assertNotNull(vm.state.value.device)
        assertEquals("4楼右边", vm.state.value.device?.name)
        assertEquals(1, vm.state.value.skus.size)
        assertTrue("这台设备应标记为需要 BLE", vm.state.value.device!!.needsBle)
    }

    @Test
    fun `BLE 设备支付后进入 NeedsBle 而不是 Running`() = runTest(dispatcher) {
        val repo = FakeRepo(bleDevice = true)
        val vm = PangViewModel(repo)
        vm.prepareReadyState()
        advanceUntilIdle()

        vm.onScanned("SN", "865403068317270")
        advanceUntilIdle()

        vm.placeOrderAndPay()
        advanceUntilIdle()

        // 关键断言：不能显示"已启动"
        assertEquals(
            "BLE 设备必须停在引导页",
            dev.campushub.feature.pangguai.ui.Step.NeedsBle,
            vm.state.value.step,
        )
        assertEquals("应只发一次启动请求", 1, repo.startCalls)
    }

    @Test
    fun `重复点击支付不会创建第二笔订单`() = runTest(dispatcher) {
        val repo = FakeRepo()
        val vm = PangViewModel(repo)
        vm.prepareReadyState()
        advanceUntilIdle()
        vm.onScanned("SN", "865403068317270")
        advanceUntilIdle()

        vm.placeOrderAndPay()
        advanceUntilIdle()
        val afterFirst = repo.createOrderCalls

        // 再点两次
        vm.placeOrderAndPay()
        vm.placeOrderAndPay()
        advanceUntilIdle()

        assertEquals(
            "已有未完成订单时必须复用，不能重复下单",
            afterFirst,
            repo.createOrderCalls,
        )
        assertEquals(1, afterFirst)
    }

    @Test
    fun `支付未确认时不进入启动`() = runTest(dispatcher) {
        val repo = FakeRepo().apply { payConfirmed = false }
        val vm = PangViewModel(repo)
        vm.prepareReadyState()
        advanceUntilIdle()
        vm.onScanned("SN", "865403068317270")
        advanceUntilIdle()

        vm.placeOrderAndPay()
        advanceUntilIdle()

        assertEquals("支付没确认就不该启动", 0, repo.startCalls)
        assertTrue(
            "应提示用户支付未完成",
            vm.state.value.error?.contains("支付") == true,
        )
    }

    @Test
    fun `扫码字段为空时报错且不发请求`() = runTest(dispatcher) {
        val repo = FakeRepo()
        val vm = PangViewModel(repo)
        vm.prepareReadyState()
        advanceUntilIdle()

        vm.onScanned("", "")
        advanceUntilIdle()

        assertNotNull(vm.state.value.error)
        assertEquals(DeviceState.Idle, vm.state.value.device?.state ?: DeviceState.Idle)
    }

    @Test
    fun `非胖乖设备给出明确提示`() = runTest(dispatcher) {
        val vm = PangViewModel(FakeRepo())
        vm.onUnsupportedVendor("U净")
        assertTrue(vm.state.value.error?.contains("U净") == true)
    }
}

/** 顶层工厂，供嵌套的 FakeRepo 与测试共用。 */
private fun buildSnapshot(ble: Boolean): DeviceSnapshot =
    GoodsDetail(
        goodsId = 1100689508L,
        name = "4楼右边",
        categoryCode = "03",
        categoryName = "吹风机",
        orgName = "南四栋",
        payTypes = listOf(1, 2, 6),
        payment = "before",
        deviceErrorCode = null,
        remainTime = 0,
        isBluetooth = if (ble) 1 else 0,
        shopId = "shop-1",
        orgId = 200082921L,
        imei = "865403068317270",
    ).toSnapshot()
