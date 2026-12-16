package io.github.gongkddz.freqdiary.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay

/**
 * 根组合函数：主题 + 浅色系统栏 + 按 state.screen 分发页面 + 全局提示条 + 结果摘要弹层 + 返回键。
 */
@Composable
fun BtFrApp(vm: AppViewModel) {
    val state by vm.state.collectAsState()

    // 始终浅色界面：强制状态栏 / 导航栏使用深色图标
    val view = LocalView.current
    DisposableEffect(Unit) {
        if (!view.isInEditMode) {
            view.context.findActivity()?.window?.let { window ->
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = true
                controller.isAppearanceLightNavigationBars = true
            }
        }
        onDispose {}
    }

    BtFrTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = AppColors.bg) {
            Box(Modifier.fillMaxSize().background(AppColors.bg)) {
                when (val screen = state.screen) {
                    is Screen.Home -> HomeScreen(state, vm)
                    is Screen.ProjectDetail -> ProjectScreen(state, vm)
                    is Screen.Measure -> MeasureScreen(state, vm)
                    is Screen.ErrorInfo -> ErrorInfoScreen(onBack = { vm.closeErrorInfo() })
                }

                // 全局提示条（导出结果、范围档位提示等）
                BannerHost(
                    banner = state.banner,
                    onDismiss = { vm.clearBanner() },
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                // 测量结果摘要：作为页面内的最上层浮层（不是 Dialog 窗口），
                // 只要 resultMeasurementId 非空就一直在；从后台切回前台也会继续显示。
                val resultId = state.resultMeasurementId
                val resultMeasurement = if (resultId != null) state.measurements.firstOrNull { it.id == resultId } else null
                if (resultMeasurement != null) {
                    val projectName = state.projects.firstOrNull { it.id == resultMeasurement.projectId }?.name ?: ""
                    ResultSheet(
                        measurement = resultMeasurement,
                        projectName = projectName,
                        onDone = { vm.dismissResult() },
                        onRetake = { vm.retakeFromResult() },
                        onDismiss = { vm.dismissResult() },
                    )
                }
            }
        }

        // 返回键：先处理结果摘要，再与页面内返回按钮行为一致
        BackHandler(enabled = state.resultMeasurementId != null || state.screen != Screen.Home) {
            if (state.resultMeasurementId != null) {
                vm.dismissResult()
            } else {
                when (state.screen) {
                    is Screen.Measure -> {
                        if (state.measure.running) vm.cancelMeasure() else vm.leaveMeasure()
                    }
                    is Screen.ProjectDetail -> vm.goHome()
                    is Screen.ErrorInfo -> vm.closeErrorInfo()
                    else -> Unit
                }
            }
        }
    }
}

/** 顶部深色胶囊提示条：自动消失，也可点按关闭。 */
@Composable
private fun BannerHost(
    banner: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var lastText by remember { mutableStateOf("") }
    if (banner != null) lastText = banner
    LaunchedEffect(banner) {
        if (banner != null) {
            delay(3200)
            onDismiss()
        }
    }
    AnimatedVisibility(
        visible = banner != null,
        modifier = modifier.statusBarsPadding().padding(horizontal = 18.dp, vertical = 8.dp),
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 430.dp)
                .shadow(10.dp, RoundedCornerShape(50), clip = false, ambientColor = Color(0x40000000), spotColor = Color(0x4D000000))
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF1B2029))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(18.dp).clip(CircleShape).background(Color(0xFF2A9E90)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(
                lastText,
                color = Color.White,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
            )
        }
    }
}
