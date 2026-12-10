package dev.campushub

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.campushub.core.ui.component.CampusTopBar
import dev.campushub.core.ui.theme.CampusTokens
import dev.campushub.core.ui.theme.LocalCampusDark

/**
 * 首页的三个入口。
 *
 * [key] 是路由用的稳定标识，不要随手改 —— 改了会让记住的路由失效。
 */
enum class VendorEntry(
    val key: String,
    /** 品牌名。不能叫 name —— 会和 Enum.name 撞上 */
    val brand: String,
    val device: String,
    val hint: String,
    val available: Boolean,
    val icon: ImageVector,
) {
    UJING(
        key = "ujing",
        brand = "U净",
        device = "洗衣机",
        hint = "扫码 · 选程序 · 支付",
        available = false,
        icon = Icons.Outlined.LocalLaundryService,
    ),
    HUI798(
        key = "hui798",
        brand = "慧生活798",
        device = "饮水机",
        hint = "扫码 · 授权取水",
        available = false,
        icon = Icons.Outlined.WaterDrop,
    ),
    PANGGUAI(
        key = "pangguai",
        brand = "胖乖生活",
        device = "吹风机",
        hint = "扫码 · 选时长 · 支付",
        available = true,
        icon = Icons.Outlined.Air,
    ),
    ;

    companion object {
        fun fromKey(key: String?): VendorEntry? = entries.firstOrNull { it.key == key }
    }
}

/**
 * 首页。
 *
 * 结构照「三张卡片当入口 + 一个统一扫码圆钮」走：
 * 用户不需要先想「这是哪家的机器」，扫一下由本地路由判断归属；
 * 想直接进某一家也可以点卡片。
 *
 * 卡片区可滚动、扫码钮固定在导航栏上方 —— 设备变多或字体调大时
 * 卡片能滚，而主操作始终够得着。
 */
@Composable
fun HomeScreen(
    onOpenVendor: (VendorEntry) -> Unit,
    onScan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        CampusTopBar(
            title = "CampusHub",
            subtitle = "洗衣机 · 饮水机 · 吹风机",
        )

        // 卡片贴顶、扫码钮紧跟其后。不把两者当成一组去垂直居中 ——
        // 那样标题下面会多出一段空白，看起来像没加载完。
        // 内容超过一屏时（大字体、小屏）照常滚动。
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = CampusTokens.SpacingPage)
                .padding(top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(CampusTokens.SpacingCardGap),
        ) {
            VendorEntry.entries.forEach { entry ->
                VendorCard(entry = entry, onClick = { onOpenVendor(entry) })
            }
            ScanHero(onScan = onScan)
        }
    }
}

/**
 * 一个设备入口卡片。
 *
 * 已接入和未接入只差在「图标底色 + 小标签」的明度上，
 * 不用三种品牌色 —— 这套界面是一个主色 + 中性灰的语言，
 * 多色图标会立刻变得花。
 */
@Composable
private fun VendorCard(entry: VendorEntry, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CampusTokens.RadiusCard),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            VendorIcon(entry)

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = entry.brand,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    AvailableTag(entry.available)
                }
                Text(
                    text = "${entry.device} · ${entry.hint}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun VendorIcon(entry: VendorEntry) {
    val container = if (entry.available) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val tint = if (entry.available) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = Modifier.size(52.dp),
        shape = RoundedCornerShape(18.dp),
        color = container,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = entry.icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

/**
 * 「已接入 / 未接入」小标签。
 *
 * 必须带文字：只靠颜色深浅区分状态，对色觉障碍用户等于没有信息。
 */
@Composable
private fun AvailableTag(available: Boolean) {
    val dark = LocalCampusDark.current
    // 深色下 primary 是浅蓝，再叠 12% 透明度就是一团灰，
    // 「已接入」和「未接入」会长得一样。深色改用 primaryContainer 那组。
    val container = when {
        !available -> MaterialTheme.colorScheme.surfaceVariant
        dark -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    }
    val content = when {
        !available -> MaterialTheme.colorScheme.onSurfaceVariant
        dark -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.primary
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = container,
        border = if (available) null else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
    ) {
        Text(
            text = if (available) "已接入" else "未接入",
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = content,
        )
    }
}

/**
 * 统一扫码入口。
 *
 * 圆钮 + 外圈淡色光环，目的是让它在三张卡片之后成为明确的视觉终点：
 * 这个 App 的主操作只有一个 —— 扫。
 */
@Composable
private fun ScanHero(onScan: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(120),
        label = "scanScale",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.size(126.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
            ) {}

            Surface(
                onClick = onScan,
                modifier = Modifier
                    .size(96.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                shadowElevation = 12.dp,
                interactionSource = interaction,
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.QrCodeScanner,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(30.dp),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "扫码",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = "扫到哪家的码，就进哪台设备",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
