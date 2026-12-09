package dev.campushub

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.campushub.core.ui.component.CampusCard
import dev.campushub.core.ui.component.CampusTopBar
import dev.campushub.core.ui.component.SectionBlock
import dev.campushub.core.ui.component.SettingRow
import dev.campushub.core.ui.theme.CampusTokens

/**
 * 关于页。
 *
 * 这一页除了常规的版本/许可，还承担另一件事：
 * 把「这个 App 为什么存在」「它的边界在哪」写清楚。
 * 用户装的是非官方客户端，有权知道自己在用什么。
 */
@Composable
fun AboutScreen(
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        CampusTopBar(title = "关于", subtitle = "CampusHub")

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = CampusTokens.SpacingPage)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(CampusTokens.SpacingCardGap),
        ) {
            CampusCard {
                Text(
                    "一个入口，三台设备",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "把宿舍里的洗衣机、饮水机、吹风机收进同一个 App。" +
                        "没有开屏广告，没有信息流，没有「猜你喜欢」。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionBlock {
                Text("版本", style = MaterialTheme.typography.labelLarge)
                SettingRow(
                    title = "版本号",
                    value = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                )
                SettingRow(
                    title = "包名",
                    value = BuildConfig.APPLICATION_ID,
                )
                SettingRow(
                    title = "构建类型",
                    value = if (BuildConfig.DEBUG) "Debug" else "Release",
                )
            }

            SectionBlock {
                Text("已接入", style = MaterialTheme.typography.labelLarge)
                SettingRow(
                    title = "胖乖生活",
                    value = "吹风机",
                    description = "扫码 · 下单 · 支付 · 云端启动",
                )
                SettingRow(
                    title = "U净",
                    value = "未接入",
                    description = "洗衣机 · 协议已调研",
                )
                SettingRow(
                    title = "慧生活798",
                    value = "未接入",
                    description = "饮水机 · 协议已调研",
                )
            }

            SectionBlock {
                Text("账号", style = MaterialTheme.typography.labelLarge)
                SettingRow(
                    title = "退出登录",
                    description = "清除本机保存的登录状态",
                    onClick = onLogout,
                )
            }

            SectionBlock {
                Text("说明", style = MaterialTheme.typography.labelLarge)
                Text(
                    "本项目是非官方客户端，与美的、长沙云多啦、湖南康之源、杭州企鹅科技" +
                        "均无关联。所有请求以你自己的账号发出，费用照常支付给运营商。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "登录态会加密保存在本机（Android Keystore），不上传任何服务器。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "胖乖同一时间只允许一个登录态：你在这里登录后，官方 App 会掉线。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionBlock {
                Text("开源", style = MaterialTheme.typography.labelLarge)
                Text(
                    "github.com/yutian3939/campus-hub",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    "GPL-3.0-or-later。UI 设计语言参考 FlClash，未复制其源码。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
