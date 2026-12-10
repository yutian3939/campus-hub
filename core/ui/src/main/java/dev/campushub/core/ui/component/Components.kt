package dev.campushub.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.campushub.core.ui.theme.CampusTokens
import dev.campushub.core.ui.theme.DeviceVisualState
import dev.campushub.core.ui.theme.statusColors

/**
 * 大圆角卡片。首页设备卡的容器。
 *
 * [accent] 不为 null 时，卡片会多一条左侧状态色描边，
 * 用于"这个设备现在和我有关"（比如刚扫过）的强调。
 */
@Composable
fun CampusCard(
    modifier: Modifier = Modifier,
    accent: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CampusTokens.RadiusCard),
        color = MaterialTheme.colorScheme.surface,
        // 不能用 tonalElevation：M3 会把主色混进 surface，
        // 白卡会变成一层淡蓝，和首页不带 elevation 的卡片对不上。
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = CampusTokens.SpacingCardPadding,
                vertical = 18.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            content()
        }
    }
}

/** 卡内分区，比分卡片低一级。 */
@Composable
fun SectionBlock(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CampusTokens.RadiusBlock),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            content()
        }
    }
}

/**
 * 设备状态徽标。
 *
 * 无障碍要求：不能只靠颜色区分状态 —— 必须带文字。
 */
@Composable
fun StatusBadge(
    state: DeviceVisualState,
    text: String,
    modifier: Modifier = Modifier,
) {
    val (container, onContainer) = statusColors(state)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(CampusTokens.RadiusBadge),
        color = container,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (state == DeviceVisualState.Busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(10.dp),
                    strokeWidth = 1.5.dp,
                    color = onContainer,
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = onContainer,
            )
        }
    }
}

/** 统一的空态。 */
@Composable
fun EmptyState(
    title: String,
    description: String? = null,
    action: @Composable (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        description?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        action?.invoke()
    }
}

/** 金额，统一格式与等宽数字。 */
@Composable
fun AmountText(
    amount: Double?,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.headlineSmall,
) {
    val text = when {
        amount == null -> "—"
        amount == 0.0 -> "免费"
        else -> "¥%.2f".format(amount)
    }
    Text(
        text = text,
        modifier = modifier,
        style = style,
        fontWeight = FontWeight.SemiBold,
    )
}
