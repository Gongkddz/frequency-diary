package io.github.gongkddz.freqdiary.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 误差说明页：灰带是什么、系统误差清单、怎样看差值、频段与降低误差的方法。 */
@Composable
fun ErrorInfoScreen(onBack: () -> Unit) {
    Box(Modifier.fillMaxSize().background(AppColors.bg)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 28.dp),
        ) {
            // ---------- 顶栏 ----------
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 16.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    onClick = onBack,
                    filled = false,
                    size = 42.dp,
                    iconSize = 26.dp,
                )
                Spacer(Modifier.width(2.dp))
                Column(Modifier.weight(1f)) {
                    Text("误差说明", fontSize = 23.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, color = AppColors.ink, letterSpacing = 0.2.sp)
                    Spacer(Modifier.height(2.dp))
                    Text("灰带、系统误差与读图边界", fontSize = 12.5.sp, color = AppColors.sub)
                }
                SoftIconBox(Icons.Rounded.Info, size = 38.dp, iconSize = 19.dp, tint = AppColors.accentDark, bg = AppColors.accentSoft)
            }
            Spacer(Modifier.height(14.dp))

            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                // ---------- 先看结论 ----------
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(12.dp, RoundedCornerShape(26.dp), clip = false, ambientColor = Color(0x330B6F64), spotColor = Color(0x400B6F64))
                        .clip(RoundedCornerShape(26.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF11897B), Color(0xFF0A5E55)))),
                ) {
                    // 装饰圆
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 42.dp, y = (-52).dp)
                            .size(150.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.07f))
                    )
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 26.dp, y = 34.dp)
                            .size(96.dp)
                            .clip(CircleShape)
                            .background(AppColors.amber.copy(alpha = 0.20f))
                    )
                    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFFFD9A8)))
                            Spacer(Modifier.width(6.dp))
                            Text("先看结论", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFFFE4C4), letterSpacing = 1.2.sp)
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "灰带告诉你「重复测有多稳」，\n不告诉你「测得有多准」。",
                            fontSize = 20.sp,
                            lineHeight = 29.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            letterSpacing = 0.3.sp,
                        )
                        Spacer(Modifier.height(9.dp))
                        Text(
                            "手机麦克风未校准，所以这张图没有绝对精度。但在同一副耳机、同一套设备与耦合下做对比，系统误差大部分会抵消，长期记录才最有参考价值。",
                            fontSize = 12.5.sp,
                            lineHeight = 19.sp,
                            color = Color.White.copy(alpha = 0.84f),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))

                // ---------- 1 这张图是什么 ----------
                InfoSection(index = 1, title = "这张图是什么") {
                    InfoParagraph("纵轴是相对灵敏度，单位 dB re 1 kHz：每条曲线都以 1 kHz 为 0 dB 对齐。它说明「相对 1 kHz，其他频率强了多少、弱了多少」，不是绝对声压级。")
                    Spacer(Modifier.height(8.dp))
                    InfoParagraph("被测的是整条链路：手机 → 蓝牙（编码）→ 耳机（含内置 DSP / EQ）→ 佩戴耦合 → 手机麦克风。换手机、换耳塞套、换佩戴位置，曲线都会跟着变。")
                    Spacer(Modifier.height(8.dp))
                    InfoParagraph("所以它适合回答「同一套条件下，声音变了没有」，不适合回答「这副耳机绝对准不准」。")
                }
                Spacer(Modifier.height(12.dp))

                // ---------- 2 实线与灰带 ----------
                InfoSection(index = 2, title = "实线与灰带（95% 置信区间）") {
                    InfoParagraph("实线：当前勾选的测量聚合出的中心曲线。只勾一次测量时，是这次测量内多次扫频的均值；勾选多次测量时，先算每次的均值，再跨测量合并。")
                    Spacer(Modifier.height(8.dp))
                    InfoParagraph("灰带：中心曲线的 95% 置信区间，由测量的离散程度估计。")
                    Spacer(Modifier.height(4.dp))
                    InfoBullet("只测一次：灰带只反映同一次测量内 5 次扫频的重复性", "通常很窄，它不包含「重新戴一次」的差异。")
                    InfoBullet("勾选多次测量：灰带会明显变宽", "把重新佩戴、不同日期的测量一起勾选，跨测量的差异也被算进来——这更接近「下次再戴一次会落在哪」。")
                    InfoBullet("灰带是统计误差，不是总误差", "它只声称「重复测量有多稳」；未校准带来的系统误差不在灰带里。")
                }
                Spacer(Modifier.height(12.dp))

                // ---------- 3 系统误差 ----------
                InfoSection(index = 3, title = "系统误差：不能被平均消除") {
                    InfoParagraph("下面这些误差对每次测量几乎一样，多测几次、取平均都不会变小，因此灰带里不含它们：")
                    Spacer(Modifier.height(4.dp))
                    InfoBullet("麦克风未校准", "手机内置麦没有绝对灵敏度标定，也无法保证频响平直。")
                    InfoBullet("机身衍射与握持", "手机的摆放、手的位置、手机壳都会改变拾到的声场。")
                    InfoBullet("耦合与佩戴", "耳塞套、佩戴深度、密封程度、耳机与麦克风的相对位置，都不是标准人工耳。")
                    InfoBullet("蓝牙编码与耳机 DSP", "SBC / AAC 等有损编码、耳机自带的 EQ 与音效，会改变高频和整体走向。")
                    InfoBullet("系统音效", "MiSound 等系统级音效或均衡没有关闭时，会直接叠加进测量。")
                    InfoBullet("温度、固件、耳塞老化", "长期对比时，这些缓慢变化也会混进曲线。")
                    Spacer(Modifier.height(8.dp))
                    InfoParagraph("它们不能被平均掉，但在同一手机、同一耦合、同一流程下的对比中，大部分会相互抵消——这正是用它做长期记录的原因。")
                }
                Spacer(Modifier.height(12.dp))

                // ---------- 4 怎样看差值 ----------
                InfoSection(index = 4, title = "怎样看差值") {
                    InfoParagraph("差值曲线 = 当前选中 − 参考（A − B），在同一频率网格上逐点相减。差值的置信区间由两组误差传播得到，因此当前和参考各自的灰带越宽，差值带也越宽。")
                    Spacer(Modifier.height(4.dp))
                    InfoBullet("0 落在差值带内 ≈ 无显著差异", "不要把它当成了变化；多数频点如此时，说明这次和参考在统计上分不开。")
                    InfoBullet("0 在差值带外 ≈ 该频点显著", "但单个频点偶尔越界不要过度解读，多重比较下这并不罕见。")
                    InfoBullet("显著变化应在一段连续频带上成立", "多个相邻频点同向、同时越界，才更可能是真实变化（例如换了耳塞套或单元老化），而不是噪声或偶然的耦合差异。")
                    InfoBullet("参考和勾选会改变差值", "换了参考或重新勾选后，差值带会跟着变；拿不准时多勾几次重新佩戴的测量再看。")
                }
                Spacer(Modifier.height(12.dp))

                // ---------- 5 频段怎么读 ----------
                InfoSection(index = 5, title = "频段怎么读") {
                    InfoBullet("100 Hz – 10 kHz：主结果", "信噪比与编码条件最好，下结论优先看这一段。")
                    InfoBullet("20 – 100 Hz：谨慎解读", "受环境底噪、手机麦克风低频响应和佩戴密封影响很大。")
                    InfoBullet("10 – 20 kHz：只作参考", "蓝牙编码与耳机处理的差异最大；图中淡琥珀区域标了「编码受限」。")
                    InfoBullet("20 – 40 kHz：需要 96 kHz 硬件", "输入和输出都要支持 96 kHz 的 USB 设备；蓝牙和内置麦（最高 48 kHz）做不到，App 不会外推或填充这段数据。")
                }
                Spacer(Modifier.height(12.dp))

                // ---------- 6 怎样把误差降下来 ----------
                InfoSection(index = 6, title = "怎样把误差降下来") {
                    InfoBullet("安静环境", "背景噪声越低，低频与高屏段的灰带越窄。")
                    InfoBullet("交给自动电平", "让录音峰值接近 −6 dBFS 且不削波；削波会产生好几 dB 的假差异。")
                    InfoBullet("保留 5 次交替扫频", "上、下扫互相校验；平均后随机误差约降为 1 / 2.2。")
                    InfoBullet("每次固定佩戴与摆放", "同一种戴法、同一个手机位置、同一种耳塞套；换配件时在「事件记录」里记一笔。")
                    InfoBullet("对比尽量同机、同条件", "同一台手机、同一天、同样的起始音量，系统误差抵消得最充分。")
                    InfoBullet("想估计佩戴误差", "重新戴好再测一次，把多次测量一起勾选，看灰带变宽了多少。")
                }
                Spacer(Modifier.height(12.dp))

                // ---------- 收尾 ----------
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(AppColors.accentSoft.copy(alpha = 0.75f))
                        .padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    SoftIconBox(Icons.Rounded.Info, size = 26.dp, iconSize = 14.dp, tint = AppColors.accentDark, bg = AppColors.card.copy(alpha = 0.8f))
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "把它当成一本「相对变化的日记」，而不是一张「绝对准确的证书」。",
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.accentDark,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "这张图不是实验室里的耳机单体频响：不提供绝对声压级、相位与群延迟，也不直接和 Harman 等目标曲线对比。它承诺的是可重复、误差透明、长期可比。",
                            fontSize = 11.5.sp,
                            lineHeight = 18.sp,
                            color = AppColors.inkSoft.copy(alpha = 0.85f),
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "频响日记 · 未校准相对测量",
                    fontSize = 11.sp,
                    color = AppColors.faint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun InfoSection(
    index: Int,
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 15.dp, bottom = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(26.dp).clip(CircleShape).background(AppColors.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$index",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.accentDark,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
            Spacer(Modifier.width(9.dp))
            Text(title, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, color = AppColors.ink)
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun InfoParagraph(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        fontSize = 13.sp,
        lineHeight = 21.sp,
        color = AppColors.inkSoft,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun InfoBullet(title: String, desc: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier
                .padding(top = 7.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(AppColors.accent)
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, color = AppColors.ink)
            Spacer(Modifier.height(1.dp))
            Text(desc, fontSize = 12.5.sp, lineHeight = 19.sp, color = AppColors.sub)
        }
    }
}
