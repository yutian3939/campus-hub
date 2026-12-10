package dev.campushub

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.campushub.core.ui.component.CampusCard
import dev.campushub.core.ui.component.CampusTopBar
import dev.campushub.core.ui.component.SectionBlock
import dev.campushub.core.ui.component.SettingRow
import dev.campushub.core.ui.theme.CampusTokens

/**
 * 设置页。
 *
 * 只放「本机行为」相关的开关，版本、声明这些信息在关于页 ——
 * 两页职责分开，用户找东西时不用猜。
 */
@Composable
fun SettingsScreen(
    themeMode: ThemeMode,
    onThemeMode: (ThemeMode) -> Unit,
    pangLoggedIn: Boolean,
    onLogout: () -> Unit,
    onManualInput: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        CampusTopBar(title = "设置", subtitle = "本机偏好")

        Column(
            modifier = Modifier
                // 必须用 weight：innerPadding/TopBar 之外的空间由它独占。
                // 用 fillMaxSize 会按「整列可用高度」来量，底部被裁掉一截，
                // 最后一块内容永远滚不到。
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = CampusTokens.SpacingPage)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(CampusTokens.SpacingCardGap),
        ) {
            CampusCard {
                Text("外观", style = MaterialTheme.typography.labelLarge)
                ThemeSelector(themeMode, onThemeMode)
                Text(
                    text = "选「跟随系统」时，颜色随系统的深色模式切换。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionBlock {
                Text("扫码", style = MaterialTheme.typography.labelLarge)
                SettingRow(
                    title = "手动输入设备编号",
                    description = "相机不可用、二维码磨损时的兜底",
                    onClick = onManualInput,
                )
                SettingRow(
                    title = "自动识别归属",
                    value = "已开启",
                    description = "按域名本地判断是洗衣机、饮水机还是吹风机",
                )
            }

            SectionBlock {
                Text("账号", style = MaterialTheme.typography.labelLarge)
                SettingRow(
                    title = "胖乖生活",
                    value = if (pangLoggedIn) "已登录" else "未登录",
                    description = "吹风机需要登录后才能下单",
                )
                if (pangLoggedIn) {
                    SettingRow(
                        title = "退出登录",
                        description = "清除本机保存的登录态",
                        onClick = onLogout,
                    )
                }
            }

            SectionBlock {
                Text("隐私", style = MaterialTheme.typography.labelLarge)
                Text(
                    text = "登录态用 Android Keystore 加密后保存在本机，不上传任何服务器。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "扫码在本地识别，相机画面不会被保存或发送。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 三段式主题选择。选中用主色填充，未选中描边。 */
@Composable
private fun ThemeSelector(mode: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ThemeMode.entries.forEach { item ->
            val selected = item == mode
            Surface(
                onClick = { onSelect(item) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(CampusTokens.RadiusTab),
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surface
                },
                border = if (selected) {
                    null
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                },
            ) {
                Text(
                    text = item.label,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        }
    }
}
