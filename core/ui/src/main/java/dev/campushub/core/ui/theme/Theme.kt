package dev.campushub.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * 设计 token。
 *
 * 参照 FlClash 的视觉语言（GPL-3.0 项目），但**只借参数不借代码**：
 * - 主色 `#007AFF` 对应其 `defaultPrimaryColor`
 * - 卡片圆角 34dp / 区块 22dp 对应其 `DashboardCorner`
 *
 * 为什么不用 Material You 的动态取色：动态取色在国产 ROM 上行为不一致，
 * 同一份代码在不同手机上界面差别很大。这里用固定种子色 + 深浅两套，
 * 保证任何设备上长得一样。
 */
object CampusTokens {

    val SeedBlue = Color(0xFF007AFF)

    /** 卡片圆角（首页设备卡） */
    val RadiusCard = 34.dp

    /** 卡内分区 */
    val RadiusBlock = 22.dp

    /** 分段控件 */
    val RadiusTab = 16.dp

    /** 状态徽标 */
    val RadiusBadge = 14.dp

    /** 主按钮 */
    val RadiusButton = 18.dp

    val SpacingPage = 20.dp
    val SpacingCardPadding = 20.dp
    val SpacingCardGap = 12.dp

    // 设备状态语义色（不依赖动态取色，避免各 ROM 表现不一）
    val StatusIdleContainer = Color(0xFFE3F4E9)
    val StatusIdleOn = Color(0xFF15653A)
    val StatusBusyContainer = Color(0xFFFFF0DC)
    val StatusBusyOn = Color(0xFF8A4B00)
    val StatusFaultContainer = Color(0xFFFDE2E1)
    val StatusFaultOn = Color(0xFFB3261E)
    val StatusOfflineContainer = Color(0xFFECECEC)
    val StatusOfflineOn = Color(0xFF5F5F5F)

    // 深色变体
    val StatusIdleContainerDark = Color(0xFF16381F)
    val StatusIdleOnDark = Color(0xFF9BE0B0)
    val StatusBusyContainerDark = Color(0xFF3D2A12)
    val StatusBusyOnDark = Color(0xFFFFB86B)
    val StatusFaultContainerDark = Color(0xFF4A1F1D)
    val StatusFaultOnDark = Color(0xFFF2B8B5)
    val StatusOfflineContainerDark = Color(0xFF2A2A2A)
    val StatusOfflineOnDark = Color(0xFFB0B0B0)
}

/**
 * 当前是否处于深色。
 *
 * 不能直接用 `isSystemInDarkTheme()` 判断 —— 应用内允许强制浅色/深色，
 * 那时系统值会和实际配色不一致，语义色（空闲/故障那些）就会选错一套、
 * 变成"深色底上的浅绿徽标"。统一读这个 Local。
 */
val LocalCampusDark = staticCompositionLocalOf { false }

// 底色和卡片必须分开：卡片要和背景拉开层次，否则大圆角卡片在浅色下
// 只剩 1dp tonalElevation 那点几乎看不见的色差，看起来像没有卡片。
private val LightScheme = lightColorScheme(
    primary = CampusTokens.SeedBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E8FF),
    onPrimaryContainer = Color(0xFF001B3D),
    secondary = Color(0xFF535F70),
    surface = Color(0xFFFFFFFF),
    background = Color(0xFFF1F2F4),
    surfaceVariant = Color(0xFFE9EAEE),
    outline = Color(0xFF76777B),
    outlineVariant = Color(0xFFDCDFE4),
    error = Color(0xFFBA1A1A),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF9CC7FF),
    onPrimary = Color(0xFF00305F),
    primaryContainer = Color(0xFF004784),
    onPrimaryContainer = Color(0xFFD6E3FF),
    secondary = Color(0xFFBBC7DB),
    surface = Color(0xFF16181C),
    background = Color(0xFF0B0C0F),
    surfaceVariant = Color(0xFF2A2E35),
    outline = Color(0xFF8C9199),
    outlineVariant = Color(0xFF3A3F47),
    error = Color(0xFFFFB4AB),
)

@Composable
fun CampusHubTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalCampusDark provides darkTheme) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            content = content,
        )
    }
}

/** 设备状态 → 容器色 / 内容色。统一入口，避免各页面自己发明。 */
@Composable
fun statusColors(state: DeviceVisualState): Pair<Color, Color> {
    val dark = LocalCampusDark.current
    return when (state) {
        DeviceVisualState.Idle -> if (dark) {
            CampusTokens.StatusIdleContainerDark to CampusTokens.StatusIdleOnDark
        } else {
            CampusTokens.StatusIdleContainer to CampusTokens.StatusIdleOn
        }
        DeviceVisualState.Busy -> if (dark) {
            CampusTokens.StatusBusyContainerDark to CampusTokens.StatusBusyOnDark
        } else {
            CampusTokens.StatusBusyContainer to CampusTokens.StatusBusyOn
        }
        DeviceVisualState.Fault -> if (dark) {
            CampusTokens.StatusFaultContainerDark to CampusTokens.StatusFaultOnDark
        } else {
            CampusTokens.StatusFaultContainer to CampusTokens.StatusFaultOn
        }
        DeviceVisualState.Offline -> if (dark) {
            CampusTokens.StatusOfflineContainerDark to CampusTokens.StatusOfflineOnDark
        } else {
            CampusTokens.StatusOfflineContainer to CampusTokens.StatusOfflineOn
        }
    }
}

enum class DeviceVisualState { Idle, Busy, Fault, Offline }
