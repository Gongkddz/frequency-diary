<div align="center">
<img src="docs/banner.png" alt="频响日记 Frequency Diary" width="100%">

# 频响日记 · Frequency Diary

**用手机，给耳机测一条诚实的频响曲线。**

[![License](https://img.shields.io/badge/License-MIT-0E8A7C?style=flat-square)](LICENSE)
[![Platform](https://img.shields.io/badge/Android-8.0%2B-0E8A7C?style=flat-square)](#下载安装)
[![CI](https://github.com/Gongkddz/frequency-diary/actions/workflows/android.yml/badge.svg)](https://github.com/Gongkddz/frequency-diary/actions/workflows/android.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?style=flat-square)](https://kotlinlang.org/)
[![Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=flat-square)](https://developer.android.com/jetpack/compose)
[![Release](https://img.shields.io/github/v/release/Gongkddz/frequency-diary?style=flat-square)](https://github.com/Gongkddz/frequency-diary/releases/latest)

[**⬇️ 下载 APK**](https://github.com/Gongkddz/frequency-diary/releases/latest) · [功能](#功能) · [测量原理](#测量原理) · [误差与边界](#误差与边界) · [构建](#构建) · [English](#english)

</div>

---

## 这是什么

**频响日记**是一个 Android 小工具：手机通过蓝牙播放一段精心设计的对数扫频，用正在播放的耳机发声，手机麦克风拾音，再算出这条「手机 → 蓝牙 → 耳机 → 麦克风」链路的相对频响曲线。

它不假装自己是消声室里的测量仪。它想做好的是另外三件事：

- **可重复**：同一副耳机、同一部手机、同一种放法，每次都测得出可比较的曲线；
- **误差透明**：实线旁边永远带着灰色的 95% 置信带，并明确告诉你它量的是什么、没量什么；
- **能长期记录**：像一本耳机的「声音日记」——左右耳分开记、可以设参考、可以做差值对比，半年、一年后再测一次，看看它变了多少。

> ⚠️ 内置麦克风没有做过声学校准，所以这是一条**相对曲线**（dB re 1 kHz），适合**同条件对比**，不是绝对声压级，也不能直接和实验室人工耳 / squig.link 上的数据比。

## 功能

**测量**
- 真正的声道分离：**测左耳只让左声道响**、测右耳只让右声道响、测整体双声道同时响——麦克风放在两只耳机单元中间即可。
- 5 次交替（上扫 / 下扫）对数扫频，每次 8 秒；线性去卷积得到脉冲响应；1/3 倍频程功率平滑；100 Hz–10 kHz 为主结果频段。
- 自动数字电平校准：以「录音峰值约 −6 dBFS、不削波」为目标，只调数字增益，**不强行拉满系统音量**（避免触发系统安全音量弹窗）。
- 自动识别当前连接的 A2DP 蓝牙耳机，新建项目时直接预填名称、品牌、型号；也可以手动修改。
- 录音音源优先级 `UNPROCESSED → VOICE_RECOGNITION → MIC`，不挂 AEC / NS / AGC；测量全程校验输出是否仍走 A2DP。

**数据与对比**
- 耳机项目档案：名称、品牌型号、类型、备注、事件时间线（换耳罩、固件升级、维修…）。
- 左右耳各自独立记录，可分别查看；「整体」可以直接测，也可以由左右耳按功率平均合成。
- 测量记录可多选叠加、设为参考曲线；参考存在时可切「**差值**」看相对参考的变化。
- 每个 1/3 倍频点都有 95% 置信区间：图上是一条**实线 + 灰色带 + 上下界虚线**；一次测量内只反映扫频重复性，选了多次测量时会把重新佩戴、不同日期的差异算进去。
- 悬停读数：单指左右拖动十字线，实时显示频率、dB 和 ±误差；双指缩放对数频率轴；双击复位；图例点按可显隐曲线。
- 导出 CSV（含均值 / 置信半宽 / 信噪比 / 参考 / 差值）和一张浅色风格的 PNG 图。

**体验**
- 浅色清爽风界面，深色读数胶囊、等宽数字、细网格；Chart 用 Compose Canvas 自绘，没有第三方图表库。
- 频响图两档范围：**20–20 kHz**（48 kHz 采样）与 **20–40 kHz**（需要输入输出都支持 96 kHz 的硬件，内置麦不够时会灰显并说明）。
- 完全本地：不联网、不登录、不上传；数据存在 App 私有目录。
- 体积约 11 MB，无广告、无统计 SDK。

## 界面截图

<div align="center">
<table>
<tr>
<td align="center"><img src="docs/screenshots/01-home.png" width="250" alt="首页"/><br/><sub>耳机项目列表</sub></td>
<td align="center"><img src="docs/screenshots/02-curve.png" width="250" alt="频响曲线"/><br/><sub>频响曲线 · 实线 + 95% 置信带</sub></td>
<td align="center"><img src="docs/screenshots/03-overall.png" width="250" alt="整体视图"/><br/><sub>整体视图 · 左右耳功率平均合成</sub></td>
</tr>
<tr>
<td align="center"><img src="docs/screenshots/04-measure.png" width="250" alt="测量页"/><br/><sub>测量准备 · 声道与路由检查</sub></td>
<td align="center"><img src="docs/screenshots/05-error-guide.png" width="250" alt="误差说明"/><br/><sub>误差说明 · 灰带到底代表什么</sub></td>
<td align="center"><img src="docs/icon.png" width="150" alt="应用图标"/><br/><sub>应用图标</sub></td>
</tr>
</table>
<sub>截图来自真实设备测量（Redmi 头戴式耳机，左/右耳各 5 次扫频）；曲线数值仅作功能展示。</sub>
</div>

## 下载安装

1. 打开 [**Releases**](https://github.com/Gongkddz/frequency-diary/releases/latest)，下载最新的 `frequency-diary-vX.Y.Z.apk`。
2. 在手机上安装（Android 8.0 / API 26 及以上；需要允许「安装未知来源应用」）。
3. 首次测量时会请求这几个权限，都只服务于测量本身：
   - **麦克风**：录制扫频（必须）；
   - **附近设备 / 蓝牙连接**：读取当前 A2DP 耳机名称、确认路由（可选，拒绝也能手动填名称并测量）；
   - **修改音频设置**：只用于读取/保持音频路由，不会擅自改你的系统音量。

> APK 使用项目自有的发布密钥签名；仓库里不包含密钥与任何签名口令。

## 怎么用

1. **连上耳机**：手机蓝牙连接要好要测的耳机，媒体音量调到平时偏大一点、但不至于震耳的程度（App 会自己校准数字电平，到上限时会提示可以调高音量）。
2. **新建耳机**：首页点「新建耳机」，App 会自动读取当前蓝牙耳机名称并预填；可改品牌 / 型号 / 类型。
3. **开始测量**：把手机麦克风靠近要测的那一侧耳机单元（测「整体」时放在两只单元中间），点击「测左耳 / 测右耳 / 测整体」，保持安静，约 1 分钟。测完会弹出结果摘要，质量提示（削波、信噪比偏低、非 A2DP 输出等）都会写进记录。
4. **看与对比**：在耳机页切换 左耳 / 右耳 / 整体；在测量记录里多选记录叠加，把某次「设为参考」，就能切「差值」看变化；右上角菜单可导出 CSV / PNG。

**摆放建议**：头戴式耳机把手机麦克风放在两只耳罩之间；入耳式可以把耳机单元贴近麦克风（不要堵住麦克风孔），保持每次同一种放法——对比才有意义。

## 测量原理

```
手机 ──A2DP(蓝牙)──▶ 耳机单元 ──声学耦合──▶ 手机麦克风 ──▶ 去卷积 ──▶ 频响曲线
```

1. **激励**：对数（指数）扫频 20 Hz–20 kHz，每次 8 秒，20 ms 淡入淡出，交替上扫 / 下扫共 5 次。
2. **去卷积**：用同一扫频的逆滤波与录音做线性卷积，得到脉冲响应；找主峰，以「峰前 20 ms ～ 峰后 150 ms」开窗，FFT 取幅度，按 1/3 倍频程做功率平滑，在 1 kHz 处归零。
3. **延迟不用管**：对幅度响应来说，固定延迟只是频域乘一个相位因子 `e^{-jωD}`，只改相位、不改幅度；去卷积自动把脉冲移到主峰位置，窗口跟着主峰走。所以**不需要知道蓝牙的几百毫秒延迟**。只有当时钟漂移把脉冲「抹开」到窗以外才会影响幅度（短扫频 + 默认窗下可忽略；很长的扫频/极端漂移会做重采样校正）。
4. **灰度误差带**：对每个频点：
   - 只选一次测量时：在多次扫频的 dB 值上做均值 + t 分布 95% 置信区间（`± t·s/√k`）；
   - 同时选多次测量时：先对每次测量内的扫频取均值，再在「测量之间」做 t 统计——这样重新佩戴、不同日期的波动也会进入灰带；
   - 样品数 k=1 时灰带为 0（如实反映「没有重复就没有统计」）。
5. **整体**：左右都有数据时按功率平均 `10·log10((10^(L/10)+10^(R/10))/2)`，误差按功率权重传播；直测「整体」（双声道同时播放）的结果优先于合成。
6. **差值**：`Δ = 当前 − 参考`，误差 `sqrt(ciA² + ciB²)`；0 落在误差带内即不显著。

## 误差与边界

**灰带量的是「重复测有多稳」，不是「测得有多准」。**

- 灰带（95% CI）里只包含**随机误差**：扫频重复性、重新佩戴/位置变化、不同日期、环境噪声。
- 下面这些是**系统误差**，目前计入不了，也不会靠多测几次消失：
  - 手机内置麦克风未校准、机身衍射、低频滚降；
  - 非标准的声学耦合（没有人工耳 / 711 耦合腔）；
  - 蓝牙编码（SBC / AAC / LDAC 等）、耳机内部 DSP / EQ / 降噪状态、系统音效；
  - 温度、固件版本等。
- 好消息是：**同一副耳机 + 同一部手机 + 同一种耦合做时间对比时，大部分系统误差互相抵消**——这正是「一年测一次看衰减」最有价值的场景。
- 频段可信度：**100 Hz–10 kHz 为主结果**；20–100 Hz 仍画出但受麦克风/耦合低频滚降影响大；10–20 kHz 受蓝牙编码（尤其 SBC 44.1 kHz）限制，标为「编码受限 · 参考」；20 kHz 以上需要 96 kHz 采样硬件，内置麦不支持，蓝牙也不支持——App 会灰显 40k 档并说明原因。
- 页面里的「误差说明」把以上内容都写给了用户；数据文件里也带有 `ci95` 和 `qualityFlags`。

## 隐私

- **没有网络权限**：App 不发起任何网络请求，没有账号、没有统计、没有广告。
- 所有项目与测量数据只保存在本机 App 私有目录（`filesDir/btfr/store.json`）。
- 导出的 CSV / PNG 默认不包含蓝牙 MAC 地址与设备地址；耳机名称会写进 CSV 头信息（方便你自己辨认）。
- 仓库本身不包含任何真实用户测量数据、设备标识、签名密钥或本机配置。

## 构建

**环境**：JDK 17、Android SDK Platform 34、Build-Tools 34.0.0；Gradle 8.7（仓库带 wrapper）。Kotlin 2.0.21 + AGP 8.5.2 + Compose BOM 2024.09.03。

```bash
# 1) 设置 SDK 路径（任选其一）
export ANDROID_HOME=/path/to/android-sdk
# 或在仓库根目录新建 local.properties：sdk.dir=/path/to/android-sdk

# 2) 构建 Debug APK
./gradlew :app:assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk

# 3) 构建 Release APK
./gradlew :app:assembleRelease
# → app/build/outputs/apk/release/app-release.apk
```

> **在 arm64 / proot（如 Termux、手机上的 Ubuntu）里构建**：官方 aapt2 是 x86_64 的，需要改用系统自带的 arm64 aapt2，并加参数覆盖：
> `./gradlew :app:assembleDebug -Pandroid.aapt2FromMavenOverride=/usr/bin/aapt2`（需要 `apt install aapt`）。
> 普通 x86_64 电脑和 GitHub Actions 不需要这个参数。

> **CI / 自动发布**：`.github/workflows/android.yml` 会在 push / PR 时构建 Debug APK 作为 artifact；推送 `v*` 标签时构建 Release APK 并自动附加到对应 GitHub Release（含 `.sha256` 校验文件）。如果仓库 Secrets 里配置了 `FREQDIARY_KEYSTORE_BASE64`、`FREQDIARY_STORE_PASSWORD`、`FREQDIARY_KEY_ALIAS`、`FREQDIARY_KEY_PASSWORD`，CI 会用发布密钥签名；没有则回落到 debug 签名。

**关于签名**：`app/build.gradle.kts` 会在根目录读取 `keystore.properties`（`storeFile / storePassword / keyAlias / keyPassword`）给 Release 签名；文件不存在时 Release 会自动退回 Debug 签名，因此任何人都能直接编译出可安装的包。发布到商店/发布版请自备密钥，**不要**提交 `keystore.properties` 与 `.jks` 文件（已在 `.gitignore` 中）。

**只包含 Android 端源码**：`app/src/main/java/io/github/gongkddz/freqdiary/` 下是全部 Kotlin 源码（`core/` 数据模型、`dsp/` 自写 FFT 与去卷积、`audio/` 播放/录音引擎、`ui/` Compose 界面与自绘图表、`data/` 本地存储与 CSV/PNG 导出）。为了保持仓库精简，研究笔记、离线 DSP 合成验证脚本和单元测试没有放进来，只在发布说明里记录了验证结果。

## 目录结构

```
frequency-diary/
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/io/github/gongkddz/freqdiary/
│       │   ├── MainActivity.kt
│       │   ├── core/       数据模型、网格/时间工具
│       │   ├── dsp/        FFT、扫频生成、去卷积、置信区间、整体/差值
│       │   ├── audio/      AudioTrack/AudioRecord、路由、自动电平、声道控制
│       │   ├── data/       JSON 持久化、CSV/PNG 导出
│       │   └── ui/         Compose 页面、ViewModel、交互式频响图
│       └── res/            应用图标等资源
├── docs/                   README 截图、图标与横幅
├── gradle/wrapper/         Gradle Wrapper
├── LICENSE                 MIT
├── CHANGELOG.md
└── README.md
```

## 已知限制 & Roadmap

**已知限制**
- 只能用手机麦克风（或未来接 USB 麦），没有真实人工耳耦合腔，**不支持**与标准测量数据比绝对值；
- 主结果 100 Hz–10 kHz；>10 kHz 仅供参考；20–40 kHz 档需要 96 kHz 输入 + 输出硬件（当前未做真机验证，UI 已就位）；
- 只测幅度，不计算相位 / 群延迟 / 失真（THD）；
- 采用固定的 8 秒 × 5 次扫频参数，暂未开放长扫频 / 更多次数设置；
- 未对极端蓝牙时钟漂移做自动重采样校正（短扫频 + 默认窗下影响可忽略）；
- 在 HyperOS / MIUI 上，系统「安全音量」弹窗与后台限制会影响测量时的音频路由，已在引擎里避开强制改音量。

**Roadmap**
- [ ] USB-C 校准麦克风（加载校准 CSV）与校准模式
- [ ] 96 kHz / 20–40 kHz 实测支持（USB DAC / 声卡）
- [ ] 测量参数可调（扫频时长、次数、平滑档位、1/6 oct）
- [ ] 失真 / 谐波检测与信噪比曲线
- [ ] 项目导出 / 导入、备份与恢复
- [ ] 英文界面

## 贡献

Issues 与 PR 都欢迎。提交前请尽量：
- 保持「离线、不采集数据、不引入统计/广告 SDK」；
- 新增 UI 文案优先写清楚「这是测什么、不是测什么」；
- 涉及 DSP 的改动请说明对 95% 置信区间、1 kHz 归一化或 10 kHz 以上频段的影响。

## License

[MIT](LICENSE) © 2026 Gongkddz

代码与设计均为原创实现；学术方法参考 Farina (2000) 指数扫频去卷积、Müller & Massarani (2001) 等公开文献。灵感上受到 REW、HouseCurve、AutoEq、fastgraph 等优秀项目的启发，但本项目未复用它们的代码。

---

## English

**Frequency Diary** is an Android app that measures the frequency response of your headphones using nothing but the phone itself: it plays a logarithmic sweep over Bluetooth A2DP (left, right, or both channels), records it with the phone microphone, deconvolves to an impulse response, and plots a relative frequency response (dB re 1 kHz) with a 95% confidence band.

- Built for **relative, repeated comparisons** — same phone, same placement, over time — not for absolute lab-grade measurements; the microphone is uncalibrated and the acoustic coupling is not a standard coupler.
- Sweep 20 Hz–20 kHz, 8 s × 5 alternating up/down, 1/3-octave smoothing; main result 100 Hz–10 kHz; >10 kHz marked as codec-limited.
- Per-headphone project archive, left/right/overall sessions, multi-select overlay, reference & difference curves, interactive chart (drag crosshair, pinch zoom, double-tap reset), CSV/PNG export.
- 100% offline, no accounts, no analytics. Local JSON storage only.
- Requires Android 8.0+; built with Kotlin 2.0 + Jetpack Compose, no third-party chart/FFT libraries.

Download the latest APK from [Releases](https://github.com/Gongkddz/frequency-diary/releases/latest). Build instructions are above. MIT licensed.
