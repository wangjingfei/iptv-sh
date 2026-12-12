# Android TV 开发验证记录

## 当前结论

`0.7.4` 已于 2026-12-13 00:28:03（`Asia/Shanghai`）正式发布。公开 APK、更新清单、固定更新入口和长期签名身份已复核一致；实体电视上次确认能正常播放的是 `0.7.1`，新版待现场复测。

## 当前验收范围

- PR #43 本地干净构建、单测、lint、临时签名、云端构建及 API 34 模拟器测试均通过。
- 延期实机状态：目标 Sony 电视 `0.7.3` 实机交互观感（数字选台清晰度、播放器长列表滑动与首页双列网格）、连续多轮 Home/重新打开复测、实体遥控器全路径、家庭实网手机扫码、4K、连续播放一小时和回滚验证。
- 恢复实机验证时继续使用本文后面的步骤和原有生产验收标准，不因本次延期而删除或降低要求。

## 2026-12-13 三栏首页与换台反馈（0.7.4 正式发布）

- PR #43 检查 `48996127249` 通过，合并提交 `4c7d5ec` 对应 `v0.7.4`。正式发布运行 `48997140223` 签名构建和发布成功，非草稿、非预发布。
- 下载复核：`home-tv-0.7.4.apk`，`com.wangjingfei.hometv`，最低 API 23，目标 API 36，3321794 字节，SHA-256 `4730334f819120cb4277d632d0b26f1bef775ad29a68b2b67062008a4366e33d`。`apksigner` 验签通过，证书 SHA-256 `2759ad17a978eda42ee4d1821088114c03785e1beb538c7e2995e66cd3d376a6`。版本、下载地址、大小、摘要及证书与 `update.json` 一致，固定入口与发布清单逐字节一致。

- `versionCode=13`。首页改为左侧分组，聚焦即筛选，分组位置仅在本次会话记忆。新增收藏与全部往返、右键回到频道的断言。下列本机结果来自换台阶段，不代表新版三栏实机验收。
- 沿用正式签名，升级无需迁移。回退优先发布更高版本号的修复包；卸载再装旧版会丢失本机数据。

- `RemoteNavigationTest` 新增连续换台只提交最终频道、反向撤销候选、全屏换台不拉起控制条，以及用 MockWebServer 模拟无响应 HLS、显示慢连接状态并手动重试的用例。
- 本地 `make check`、`git diff --check`、Android 单测、仪器测试 APK 构建、Debug/Release 构建和 `lintDebug` 均通过；本次 Release 构建不等同正式签名发布。
- 本机无 KVM 权限，API 36 TV 模拟器以软件模式启动，两包均安装成功。两次仪器测试分别在进程启动超时和绑定失败时终止，未执行换台断言。遥控器回归及首次播放、同台重开、Home 后恢复、手动重试、暂停恢复和连续换台均待设备复测。
- 实体 Sony 电视仍需复测：快按与长按、从快捷栏和数字键换台、旧帧是否保留、目标台首帧到达后横幅是否及时消失，以及真实 HLS 冷启动表现。本次未调整 HLS 启动参数，不将交互优化视为首帧提速。
- 不修改本地数据格式、签名或部署配置，无迁移；开发调试包与正式包可并存，回退代码或调试包无需迁移频道及节目单数据。

## 2026-12-08 播放器交互、首页静默刷新与双列网格布局优化（v0.7.3 正式发布）

| 项目 | 结果 | 说明 |
| --- | --- | --- |
| 修复与候选 PR | 已合并 | PR #41 合并提交 `a7866d8`；Run `48093080548` 的 `build`（8m17s）与 API 34 Android TV `instrumentation`（7m46s）均通过 |
| 现场反馈 | 已记录 | 1）遥控器按数字键时浮层数字颜色看不清；2）播放界面左右滑动快捷频道栏只能看到前后 5 个频道，且滑到最右侧继续按右键会掉到下一行控制按钮；3）频道选择页不要展示节目单拉取时间或过期提示，节目单过时时改为后台默默拉取、失败后过一会儿自动重试；4）首页原单列卡片过高，一屏可见频道数太少 |
| 根因与修复 | 已实现 | 1）`ChannelNumberOverlay` 显式指定 `TextPrimary` 并改为 `widthIn(min = 160.dp)` + 水平内边距，解决无 `Surface` 播放器界面下黑字叠加深底问题；2）`PlayerOverlay` 改用 `playbackChannels()` 展示完整有序频道并自动滚动聚焦当前频道，为 `LazyRow` 增加 `focusGroup()` 并在首尾配置 `left`/`right`/`up = FocusRequester.Cancel` 防止边界掉行；3）移除首页节目单时间/过期提示，新增 `GuideRefreshPolicy`、`SyncResult.epgFailed` 与带互斥锁的 `syncSilently()`，节目单未拉取或超 12 小时自动后台静默拉取并按 1/5/15/30 分钟退避重试；4）首页按方案 B 重构为“顶部横向分组条 + 66% 双列紧凑频道网格（单卡高 66dp，一屏 10~12 个频道）+ 34% 右侧节目单”，左列按左或顶行按上可直达顶部分组条，右列/末行孤立项按右进入节目单 |
| 自动化覆盖 | 通过 | `MainUiStateTest` 覆盖完整频道列表、分组范围与 `GuideRefreshPolicy` 过时/退避策略；`RemoteNavigationTest` 预置 6 频道（`900..905`）覆盖播放器横向越过 5 频道及最右停驻，以及首页双列网格列间移动、左列直达顶部分组条、顶栏搜索→分组条→频道网格焦点路径；CI `build` 与 API 34 `instrumentation` 均通过 |
| 本地验证 | 通过 | `make check`、`git diff --check`、完整 `make android-check`（`testDebugUnitTest`、`compileDebugAndroidTestKotlin`、`assembleDebug`、`assembleRelease`、`lintDebug`）均通过；本机无 Android 36 build-tools，签名链路由 GitHub Actions 完成 |
| 版本 | 已发布 | `versionCode=12`、`versionName=0.7.3`；标签 `v0.7.3` 已打在合并提交 `a7866d8` |
| 正式发布工作流 | 通过 | `v0.7.3` 标签触发运行 `48094937633`；`build`（4m39s，长期 keystore 恢复、单测、签名 Release 构建、更新清单生成校验与 artifact 上传）和独立 `publish`（11s）均成功 |
| 公开 Release | 通过 | “家庭电视 0.7.3”于 2026-12-08 23:38:00（`Asia/Shanghai`，UTC `2026-12-08T15:38:00Z`）发布，非草稿、非预发布；包含 `home-tv-0.7.3.apk` 和 `update.json` |
| APK 元数据 | 通过 | 包名 `com.wangjingfei.hometv`，`versionCode=12`，`versionName=0.7.3`，最低 API 23，目标 API 36，文件大小 `3320546` 字节 |
| APK 完整性 | 通过 | 公开 APK SHA-256 为 `0c7e1e40145d1828abeb1d565855978858db1b94cefe2f2535c8af4ac8d6b749`，与 `update.json` 的摘要和大小完全一致 |
| 签名身份 | 通过 | `apksigner` 校验通过，证书 SHA-256 为 `2759ad17a978eda42ee4d1821088114c03785e1beb538c7e2995e66cd3d376a6`，与 `0.5.0` 至 `0.7.2` 长期签名身份一致 |
| 固定更新入口 | 通过 | `releases/latest/download/update.json` 与 `v0.7.3` Release 中的 `update.json` 逐字节一致，APK URL 指向 `home-tv-0.7.3.apk` |
| 升级与回滚 | 无数据迁移 | 仅调整 Compose UI、焦点行为与后台刷新策略，不涉及数据库、配置、网络协议或长期签名链变更；可从 `0.5.0`–`0.7.2` 原位覆盖升级，回滚可直接安装 `0.7.2`，无需数据迁移 |
| 实机范围 | 未验证 | 实体电视上数字选台清晰度、播放器长列表滑动与边界停驻、首页双列网格 10 英尺字号可读性与遥控器手感，以及真实网络下后台静默重试均待目标电视复测 |

## 2026-12-08 首页搜索输入法修复与正式发布

| 项目 | 结果 | 说明 |
| --- | --- | --- |
| 修复来源 | 已合并 | PR #38 修复首页搜索入口获焦时误唤起输入法；只有按确认键才进入编辑器，返回或完成后收起键盘并恢复搜索入口焦点 |
| 自动化覆盖 | 通过 | 搜索入口获焦时编辑器不存在，确认后编辑器出现并获焦，返回后恢复入口，向下回到频道栏；PR build 与 API 34 Android TV instrumentation 均通过 |
| 版本 | 已发布 | `versionCode=11`、`versionName=0.7.2`；标签 `v0.7.2` 已打在合并提交 `e663869` |
| 本地验证 | 通过 | `make check`、完整 Android Debug/Release/R8 构建、AndroidTest Kotlin 编译和 `lintDebug` 通过 |
| 实机范围 | 未验证 | Sony 电视只有在 `0.7.2` 正式包安装后才能确认输入法是否只在确认键后出现、返回键是否一次退出编辑 |
| 升级与回滚 | 无数据迁移 | 数据库、缓存、来源配置、网络协议和长期签名链不变；可从 `0.7.1` 原位升级，回滚可安装 `0.7.1`，无需数据迁移 |
| 正式发布工作流 | 通过 | `v0.7.2` 标签触发运行 `47951348120`；长期 keystore 恢复、签名 Release 构建、更新清单生成校验、artifact 上传和独立 publish job 均成功 |
| 公开 Release | 通过 | “家庭电视 0.7.2”于 2026-12-08 发布，非草稿、非预发布；包含 `home-tv-0.7.2.apk` 和 `update.json` |
| APK 元数据 | 通过 | 包名 `com.wangjingfei.hometv`，`versionCode=11`，`versionName=0.7.2`，最低 API 23，目标 API 36，文件大小 `3304995` 字节 |
| APK 完整性 | 通过 | 公开 APK SHA-256 为 `95bd9ab2cc549de04f9e0eec3bd5792b052e88babe5cc846902aa77d2e158502`，与 `update.json` 的摘要和大小完全一致 |
| 签名身份 | 通过 | APK v1/v2 签名有效，证书 SHA-256 为 `2759ad17a978eda42ee4d1821088114c03785e1beb538c7e2995e66cd3d376a6`，与 `0.5.0` 至 `0.7.1` 的长期签名身份一致 |
| 固定更新入口 | 通过 | `releases/latest/download/update.json` 与 `v0.7.2` Release 资产逐字节一致，APK URL 指向 `home-tv-0.7.2.apk` |

## 2026-12-07 首页搜索输入法防误触

| 项目 | 结果 | 说明 |
| --- | --- | --- |
| 现场反馈 | 已记录 | 进入首页后遥控器焦点容易经过搜索框并直接唤起系统输入法，遮挡内容且增加退出操作成本 |
| 交互修复 | 已实现，待实机复测 | 搜索默认显示为 TV 按钮；方向键聚焦不会创建编辑器，只有按确认键才切换到 `OutlinedTextField` 并显示输入法；完成或返回后退出编辑并恢复搜索入口 |
| 数字键边界 | 已实现 | 非编辑状态继续按频道号跳台；只有搜索编辑器实际获得焦点时，数字键才输入搜索词 |
| 自动化覆盖 | 已增加 | API 设备测试验证搜索入口获焦时编辑器不存在、确认后编辑器出现并获焦、返回后恢复入口、向下回到频道栏 |
| 实机范围 | 未验证 | Sony 电视输入法是否按预期仅在确认后出现、返回键是否一次退出编辑，仍需目标电视复测 |

## 2026-12-05 播放重置、PlayerView 生命周期与 v0.7.1 正式发布

| 项目 | 结果 | 说明 |
| --- | --- | --- |
| 现场反馈 | 已记录 | 实体电视首次进入任意频道即黑屏无声，30 秒后触发首帧超时提示 |
| 播放重置与诊断增强（PR #34） | 已合并 | 改用显式 `HlsMediaSource.Factory`（`allowChunklessPreparation=false`、`repeatMode=REPEAT_MODE_OFF`），重新打开/恢复/重试时先 `stop()` + `clearMediaItems()` 再以 `resetPosition=true` 重建；`PlayerView` 补充 `onRelease` 解绑并在挂载后再触发 `startPlayback`；`proguard-rules.pro` 保留 Media3 HLS/TS 类；首帧超时前与报错时采集播放器实时诊断快照；Run `47534587639` 的 `build`（6m08s）与 API 34 `instrumentation`（3m37s）均通过，merge commit `2738aee` |
| 候选版本 PR（PR #35） | 通过 | 更新 `versionCode=10`、`versionName=0.7.1` 与候选发布文档；Run `47535492670` 的 `build`（10m49s，含 Release/R8、Lint 与临时签名链路）与 API 34 `instrumentation`（7m40s）均通过，merge commit `bcd57a8` |
| 正式发布工作流 | 通过 | 在合并提交 `bcd57a8` 上推送 `v0.7.1` 标签，触发 Run `47536584927`；`build`（3m52s）与独立 `publish`（6s）均成功 |
| 公开 Release | 通过 | “家庭电视 0.7.1”于 2026-12-05 23:34:29（`Asia/Shanghai`，UTC `2026-12-05T15:34:29Z`）发布，非草稿、非预发布；包含 `home-tv-0.7.1.apk` 和 `update.json` |
| APK 元数据 | 通过 | 包名 `com.wangjingfei.hometv`，`versionCode=10`，`versionName=0.7.1`，最低 API 23，目标 API 36，文件大小 `3304998` 字节 |
| APK 完整性 | 通过 | 公开 APK SHA-256 为 `8bdc37f499ac8a87a12fe67abe31d0774ef53bfaf948d25282275090f23a3955`，与 `update.json` 的摘要和大小完全一致 |
| 签名身份 | 通过 | APK v1/v2 签名有效，证书 SHA-256 为 `2759ad17a978eda42ee4d1821088114c03785e1beb538c7e2995e66cd3d376a6`，与 `0.5.0` 至 `0.7.0` 长期签名身份一致 |
| 固定更新入口 | 通过 | `releases/latest/download/update.json` 与 `v0.7.1` Release 资产逐字节一致，APK URL 指向 `home-tv-0.7.1.apk` |
| 升级与回滚 | 无数据迁移 | 数据库、缓存、来源配置、网络协议和长期签名链不变；可从 `0.5.0`–`0.7.0` 原位升级，回滚可直接安装 `0.7.0` 或 `0.6.2`，无需数据迁移 |
| 实机验收 | 部分通过 | 2026-12-06（`Asia/Shanghai`）实体电视确认 `0.7.1` 已可正常播放；连续多轮前后台恢复、完整遥控器手感、4K 与连续播放 1 小时仍待后续复测 |

## 2026-12-05 交互优化与 v0.7.0 正式发布

| 项目 | 结果 | 说明 |
| --- | --- | --- |
| 播放器与遥控器优化（PR #29） | 已合并 | 修复控制条默认获焦不自动隐藏、修正 `CH+`/`CH-` 换台方向、新增数字键确认直达与顶部瞬态提示条、播放报错聚焦重试、暂停角标与确定恢复、分组换台上下文、30 秒节目进度刷新及播放中暂缓更新弹窗；Run `47518064543` 的 `build`（7m24s）与 API 34 `instrumentation`（3m46s）均通过，merge commit `ed99b6f` |
| 首页焦点与视觉优化（PR #30） | 已合并 | 三栏左右切换保持当前浏览频道并修复焦点重置重组竞态、搜索框聚焦不拦截数字键、空状态焦点兜底、区分选中态与焦点态视觉、首页 30 秒定时刷新及 2 秒二次返回防误退；Run `47519422530` 的 `build`（5m58s）与 API 34 `instrumentation`（3m41s）均通过，merge commit `e4385e4` |
| 引导/设置/弹窗/手机配源优化（PR #31） | 已合并 | 首次设置默认聚焦“测试连接”防弹软键盘、测试通过自动聚焦应用按钮、设置页状态色与可聚焦滚动诊断列表、确认框默认聚焦取消、更新下载支持后台继续、手机状态页分阶段提示并允许成功后返回修改；Run `47520013940` 的 `build`（5m56s）与 API 34 `instrumentation`（4m23s）均通过，merge commit `f9005fe` |
| 候选版本 PR（PR #32） | 通过 | 更新 `versionCode=9`、`versionName=0.7.0` 与候选发布文档；Run `47530504282` 的 `build`（11m11s，含 Release/R8、Lint 与临时签名链路）与 API 34 `instrumentation`（7m06s）均通过，merge commit `7157493` |
| 正式发布工作流 | 通过 | 在合并提交 `7157493` 上推送 `v0.7.0` 标签，触发 Run `47531595488`；`build`（4m53s）与独立 `publish`（9s）均成功 |
| 公开 Release | 通过 | “家庭电视 0.7.0”于 2026-12-05 22:42:45（`Asia/Shanghai`，UTC `2026-12-05T14:42:45Z`）发布，非草稿、非预发布；包含 `home-tv-0.7.0.apk` 和 `update.json` |
| APK 元数据 | 通过 | 包名 `com.wangjingfei.hometv`，`versionCode=9`，`versionName=0.7.0`，最低 API 23，目标 API 36，文件大小 `3239456` 字节 |
| APK 完整性 | 通过 | 公开 APK SHA-256 为 `46d181b460f647d7a4ce6e82575cc4822a995c0a5e587be86fecbce5002ee3a0`，与 `update.json` 的摘要和大小完全一致 |
| 签名身份 | 通过 | APK v1/v2 签名有效，证书 SHA-256 为 `2759ad17a978eda42ee4d1821088114c03785e1beb538c7e2995e66cd3d376a6`，与 `0.5.0` 至 `0.6.2` 长期签名身份一致 |
| 固定更新入口 | 通过 | `releases/latest/download/update.json` 与 `v0.7.0` Release 资产逐字节一致，APK URL 指向 `home-tv-0.7.0.apk` |
| 升级与回滚 | 无数据迁移 | 数据库、缓存、来源配置、网络协议和长期签名链不变；可从 `0.5.0`–`0.6.2` 原位升级，回滚可直接安装 `0.6.2`，无需数据迁移 |
| 实机验收 | 未验证 | 实体遥控器手感、客厅远距离焦点观感、局域网手机扫码重填与 Sony 电视连续前后台恢复均待现场复测 |

## 2026-12-04 直播恢复位置修复

| 项目 | 结果 | 说明 |
| --- | --- | --- |
| 现场现象 | 已确认 | Sony Android TV 播放 CCTV1 时无声、无画面，30 秒后触发首帧超时；正式 `0.6.1` 与关闭自动音频焦点的测试包在再次打开后均可复现 |
| 音频焦点假设 | 已否定 | 关闭 Media3 自动音频焦点仅出现一次不可重复的成功，随后测试包与正式版均失败；`0.6.2` 恢复正式版原有音频焦点策略 |
| 后端状态 | 通过 | HLS 服务从空闲状态启动正常，CCTV1 播放列表持续产生新分片；快速在线检查通过 112 个频道配置、HLS 实际播放和 100/112 EPG 匹配 |
| 客户端缺陷 | 已定位，现场关联待复测 | `Player.stop()` 后保留当前媒体项和播放位置；恢复同一频道和手动重试只执行 `prepare()`，可能继续使用已移出 HLS 滑动窗口的旧位置。该缺陷与重复打开后的现象吻合，但尚未由目标电视的新候选包复测确认 |
| 修复 | 已实现 | 后台恢复同一频道、手动重试和暂停恢复时先调用 `seekToDefaultPosition()` 回到当前 live edge，再按需 `prepare()` 和 `play()` |
| 版本 | 已更新 | `versionCode=8`、`versionName=0.6.2`；发布标签必须为 `v0.6.2` |
| 本地验证 | 通过 | JVM 单元测试、Android Lint、Debug 构建、仓库静态检查、秘密检查和家庭后端 HLS 实际播放抽测通过 |
| 本机设备验证 | 受阻 | 当前用户没有 `/dev/kvm` 权限，x86_64 Android TV 模拟器无法启动；由 GitHub Actions API 34 KVM instrumentation 承担设备回归 |
| Sony 连续恢复复测 | 未完成 | 发布前未取得新测试包连续三轮“播放 → Home → 等待 30 秒 → 重新打开”的结果；发布后必须继续现场验证，不能描述为已通过 |
| 升级与回滚 | 无数据迁移 | 数据库、缓存、来源配置、网络协议和签名链不变；可安装 `0.6.1` 回滚，收藏、节目单和设置无需迁移 |
| PR 与 review | 通过 | PR #26 的代码 review 未发现阻断项；build 与 API 34 Android TV instrumentation 均通过后合并，merge commit 为 `1908f1c` |
| PR CI | 通过 | 运行 `47360941065` 的 build 用时 10 分 33 秒，instrumentation 用时 7 分 14 秒；仓库检查、JVM 测试、Debug/Release/R8、Lint、临时签名链路和当前 10 项设备测试通过 |
| 正式发布 | 通过 | `v0.6.2` 标签触发运行 `47363182299`；长期 keystore 恢复、签名 Release 构建、更新清单生成校验、artifact 上传和独立 publish job 均成功 |
| 公开 Release | 通过 | “家庭电视 0.6.2”于 2026-12-04 发布，非草稿、非预发布；包含 `home-tv-0.6.2.apk` 和 `update.json` |
| APK 元数据 | 通过 | 包名 `com.wangjingfei.hometv`，`versionCode=8`，`versionName=0.6.2`，最低 API 23，目标 API 36，文件大小 `3221390` 字节 |
| APK 完整性 | 通过 | 公开 APK SHA-256 为 `d92b696132350b87978f39595d18663c38fe5232987c0c4cd7be8e67baf687cc`，与 `update.json` 的摘要和大小完全一致 |
| 签名身份 | 通过 | APK v1/v2 签名有效，证书 SHA-256 为 `2759ad17a978eda42ee4d1821088114c03785e1beb538c7e2995e66cd3d376a6`，与 `0.5.0` 至 `0.6.1` 的长期签名身份一致 |
| 固定更新入口 | 通过 | `releases/latest/download/update.json` 与 `v0.6.2` Release 资产逐字节一致，APK URL 指向 `home-tv-0.6.2.apk` |

## 2026-11-28 OEM 更新签名读取兼容修复

| 项目 | 结果 | 说明 |
| --- | --- | --- |
| 现场错误 | 已确认 | Sony 电视旧版首页在下载更新后显示“更新包签名与清单不一致”，错误发生在系统安装界面之前 |
| 公开资产复核 | 通过 | `v0.6.0` APK SHA-256 仍为 `c04e304c034df881265887506d17bdde13293fc5f742283a8bd59468abbed94a`，大小 `3220553` 字节，与公开 `update.json` 一致 |
| 根因 | 已定位 | 旧客户端把下载文件保存为 `home-tv-<version>.apk.part`；部分 OEM 系统只对 `.apk` 扩展名完整返回归档签名，导致候选证书集合为空并被误报为清单不一致 |
| 修复 | 已实现 | 临时文件改为 `home-tv-<version>.download.apk`；现代 `signingInfo` 为空时再使用 `GET_SIGNATURES` 读取归档或当前应用证书 |
| 安全边界 | 未降低 | 仍校验文件大小、APK SHA-256、包名、版本号、清单证书和当前已安装应用证书；完全读不到证书时改为明确提示“电视系统无法读取更新包签名” |
| JVM 与构建 | 通过 | 40 项 JVM 测试、AndroidTest Kotlin 编译、Debug APK 和 `lintDebug` 通过 |
| 设备回归 | 通过 | PR #23 运行 `46155290452` 的 API 34 KVM instrumentation 通过当前 10 项设备测试，新增测试可从 `.download.apk` 读取证书并与当前应用证书匹配 |
| 版本 | 已更新 | `versionCode=7`、`versionName=0.6.1` |
| 正式发布 | 通过 | `v0.6.1` 标签触发运行 `46156372024`，长期签名构建、清单生成校验、资产上传和 GitHub Release 发布均通过 |
| 公开 APK | 通过 | 文件大小 `3220568` 字节，SHA-256 `2492558bb380d99eb70a8980bca6d8576f233d06a33af41408f964bc244c84d3`，证书 SHA-256 仍为 `2759ad17a978eda42ee4d1821088114c03785e1beb538c7e2995e66cd3d376a6` |

由于错误存在于旧版客户端的校验代码中，服务器端无法使旧版自动更新自行恢复。受影响设备必须手动覆盖安装一次 `0.6.1`；包名和长期签名不变，正常情况下会保留频道、节目单缓存、收藏和设置。该手动覆盖安装仍需在目标 Sony 电视现场确认。

## 2026-11-19 v0.6.0 正式发布验证

| 项目 | 结果 | 说明 |
| --- | --- | --- |
| PR 与 review | 通过 | PR #21 在 review 中修复重复数字键拦截、节目行返回焦点和收藏图标焦点对比度；PR build 与 API 34 Android TV instrumentation 均通过后合并，merge commit 为 `5151d8e` |
| 主分支 CI | 通过 | 运行 `44543292438` 的 build 与 9 项 API 34 Android TV 设备测试均通过，包含仓库检查、JVM 测试、Debug/Release/R8、Lint、临时签名更新链路和产物上传 |
| 正式发布工作流 | 通过 | `v0.6.0` 标签触发运行 `44543504925`；长期 release keystore 还原、JVM 测试、签名 Release 构建、清单生成校验、artifact 上传和独立 publish job 全部通过 |
| 公开 Release | 通过 | “家庭电视 0.6.0”于 2026-11-19 发布，非草稿、非预发布；包含 `home-tv-0.6.0.apk` 和 `update.json` |
| APK 元数据 | 通过 | 包名 `com.wangjingfei.hometv`，`versionCode=6`，`versionName=0.6.0`，最低 API 23，目标 API 36，文件大小 `3220553` 字节 |
| APK 完整性 | 通过 | 公开 APK SHA-256 为 `c04e304c034df881265887506d17bdde13293fc5f742283a8bd59468abbed94a`，与 `update.json` 的摘要和大小完全一致 |
| 签名身份 | 通过 | 公开 APK 证书 SHA-256 为 `2759ad17a978eda42ee4d1821088114c03785e1beb538c7e2995e66cd3d376a6`，与 `0.5.0` 长期签名身份和更新清单一致 |
| 固定更新入口 | 通过 | `releases/latest/download/update.json` 返回 HTTP 200，内容与 `v0.6.0` Release 资产逐字节一致，APK URL 指向 `home-tv-0.6.0.apk` |

本次发布未执行物理电视安装或从 `0.5.0` 到 `0.6.0` 的同签名原位升级，因此不得把云端签名一致性描述为实机升级已经通过。

## 2026-11-18 界面与遥控器设计优化验证

| 项目 | 结果 | 说明 |
| --- | --- | --- |
| 首页信息架构 | 通过编译与设备路径验证 | 首页调整为 18% 分组栏、36% 单列频道栏和 46% 节目栏；节目栏可聚焦、滚动和查看详情，收藏入口从频道行移到节目栏，避免频道行内部出现第二个焦点 |
| 统一焦点视觉 | 通过 | 主要文字按钮和图标按钮统一使用薄荷绿背景、高对比边框和轻微放大；频道行和节目行继续使用边框、颜色与缩放组合，选中态不再代替焦点态 |
| 设置与诊断溢出 | 通过布局实现与设备测试 | 左侧设置内容可纵向滚动，右侧诊断使用独立惰性列表，更新与版本区保留在右栏底部；诊断详情和输入文字基线提高到 18sp |
| TV 启动器 banner | 通过资源构建 | 新增 320×180 `drawable-nodpi` 位图，展示“家庭电视”和“直播 · 节目单”，APK 资源编译与 Lint 均通过 |
| JVM 测试与 Debug 构建 | 通过 | `testDebugUnitTest compileDebugAndroidTestKotlin assembleDebug` 通过，39 项 JVM 测试全部通过 |
| 版本元数据 | 通过 | `versionCode` 提升为 `6`，`versionName` 提升为 `0.6.0`；发布工作流会拒绝与 `v0.6.0` 不一致的标签 |
| Release/R8 构建 | 通过 | 关闭软件模拟器后使用独立 Gradle 进程执行 `assembleRelease`，R8、资源压缩和 `lintVitalRelease` 通过；未提供正式签名环境变量，因此产物仍是未签名验证包 |
| Android Lint | 通过 | `lintDebug` 通过；本次新增的 restricted API、Compose modifier 命名和 bitmap 资源目录问题均已修复，既有警告不阻断构建 |
| API 36 遥控器关键路径 | 通过 | 1920×1080 Android TV API 36 x86_64 软件模拟器冷启动后，验证 `901` 数字跳台、频道栏 → 节目栏 → 频道栏、播放器两级返回、分组 → 设置和设置页双向焦点路径 |
| API 36 全部设备测试 | 分段通过 | 9 项中其余 8 项在同一镜像通过，关键遥控器项在冷重启后的最新代码单独通过。宿主用户没有 `/dev/kvm` 权限，TCG 全套长时间运行会使设备属性读取失响应；硬件加速 CI 与物理电视仍需后续复验 |
| 真实截图 | 未完成 | 无窗口 SwiftShader/TCG 模拟器可导出 1920×1080 控件层级，首次设置页控件均在安全区内，但 `screencap` 返回全黑帧。未把该结果视为视觉截图验收，实体电视和硬件加速模拟器截图仍待补充 |

本次不改变数据库版本、缓存格式、M3U/XMLTV/HLS 契约、发布签名和更新清单。回滚可直接恢复上一提交或安装上一正式版本，不需要数据迁移；物理电视焦点观感、1.3 倍字体、过扫描和长时间播放仍属于延期验收范围。

## 2026-11-16 自动更新开发验证

| 项目 | 结果 | 说明 |
| --- | --- | --- |
| Kotlin/资源/Hilt 编译与 Debug APK | 通过 | `testDebugUnitTest compileDebugAndroidTestKotlin assembleDebug` 本地通过，版本 `0.5.0-debug` |
| JVM 单元测试 | 通过 | 39 项；在既有 35 项基础上新增合法 HTTPS 清单、摘要格式归一化、拒绝 HTTP/错误摘要、超过 500 MiB 包，以及安装授权返回状态策略测试 |
| APK 安全校验代码 | 已实现，真实签名包未实测 | 下载后验证清单大小、APK SHA-256、包名、版本号、清单证书和当前安装证书；失败文件会删除 |
| 安装交互 | 已实现，物理电视未验证 | Android 8.0+ 缺少授权时进入单应用“安装未知应用”设置，返回后调用系统 APK 安装界面 |
| GitHub Release 工作流 | 通过 | PR #15 的构建与 API 34 Android TV 设备测试均通过；手动 dry-run `43816612953` 成功还原长期密钥、测试、构建签名 APK、生成并上传 `update.json`，且按设计不发布；标签运行 `43831107731` 构建出的原始签名资产随后用于正式 Release |
| Debug 自更新隔离 | 通过编译 | `.debug` 包明确禁用正式自更新，避免与正式包名/签名混淆 |
| API 36 更新界面与遥控器 | 通过 | Android TV 1920×1080 模拟器检查无文字截断或控件重叠；方向键完整验证 XMLTV → 测试连接 → 诊断 → 手机设置 → 检查更新，并按反向路径返回 |
| 临时签名发布清单 | 通过 | 一次性 JKS 构建的 v1/v2 签名 APK 可生成并回读 `update.json`；版本从 Release `BuildConfig.java` 动态读取，并与 APK 元数据和清单交叉核对；临时密钥和 APK 在验证后删除，不作为发布物 |
| 安装授权返回状态 | 自动化策略通过，系统界面待实机验证 | 仅在处于待授权状态且系统已授予安装权限时自动继续；未授权返回和普通启动不会触发安装界面 |
| `0.5.0` GitHub Actions | 通过 | PR #11 的运行 `43798476593` 中，build 与 API 34 Android TV instrumentation 均通过；包含 38 项 JVM 测试、更新后的设置页遥控器路径、Release/R8 与临时签名更新清单验证 |
| 长期正式签名身份 | 已发布并核验 | 2026-11-16 生成并加密备份长期 JKS，四个 Actions Secrets 已配置；本地和公开 Release APK 的证书 SHA-256 均为 `2759ad17a978eda42ee4d1821088114c03785e1beb538c7e2995e66cd3d376a6`，与导出证书一致 |
| 云端正式签名产物 | 通过，artifact 保留 7 天 | 运行 `43816612953` 的 `home-tv-0.5.0.apk` 包名为 `com.wangjingfei.hometv`，APK SHA-256 为 `b95cbc1448489b68bd5839ed0f36177e9c95fad499eab5182a4430f2aa669de6`，大小 `3244246` 字节；版本、摘要、大小和证书指纹均与 `update.json` 一致 |
| 后端故障降级 | 自动化通过，家庭实网待验收 | API 34 设备测试使用真实 Room 与 MockWebServer：首次同步写入频道和节目单后，EPG 返回 HTTP 503 时保留旧节目单并给出降级提示，播放列表返回 HTTP 503 时保留全部缓存；诊断项分别标记“节目单”和“HLS 服务”，不会把两种故障混为一谈 |
| `v0.5.0` 首次正式发布 | 通过 | 标签 `v0.5.0` 触发运行 `43831107731`，签名构建、清单校验和 artifact 上传均通过；独立发布 job 最初因没有 checkout 且未给 `gh release create --verify-tag` 显式传仓库而报 `not a git repository`。PR #19 为后续发布显式传入 `--repo "$GITHUB_REPOSITORY"`；本次从原运行下载同一 artifact 恢复发布，没有移动标签或重新签名。公开 APK SHA-256 为 `d682bf6fc553b11a70c427b5808b9b4209e60ec16a15ee2d7f12492f3c6f9e9d`，大小 `3244246` 字节；Release 页面和固定 `releases/latest/download/update.json` 地址均已验证可访问 |
| 数字键设备测试稳定性 | 通过 | 运行 `43832150066` 中既有遥控器测试在慢模拟器上连续注入 `901` 后才等待 1.2 秒数字浮层，出现时序竞态；测试改为先输入 `9` 并确认浮层，再连续输入 `01` 和验证最终聚焦 `901`。生产数字键时限与行为不变；PR #19 重跑 `43833359063` 的 9 项设备测试和构建均通过 |

以下 `0.4.0` 设备结论保留作为现有功能回归基线。本次已重新执行上表中的 API 36 更新设置路径；物理电视、系统安装确认和同签名升级仍未重新验证。

## 2026-11-15 开发验证

| 项目 | 结果 | 说明 |
| --- | --- | --- |
| Kotlin/资源/Hilt/Room 编译 | 通过 | AGP 8.13.2、Gradle 8.13、Android 36 |
| JVM 单元测试 | 通过 | `0.4.0` 基线为 35 项，覆盖 112 频道导入、14,000 条 XMLTV 性能、来源探测、手机设置 IPv4 子网判断与临时 HTTP 服务、解码/首帧超时错误策略、错误浮层保持、实际播放状态常亮规则、遥控器数字键和媒体键映射、小频道列表快捷栏去重、URL 脱敏、条件请求、损坏 XML、来源限制、分组和首页筛选 |
| Room 迁移/事务测试 | 通过 | GitHub API 35 通用镜像实际执行 5 项；覆盖 v1→v3 迁移、收藏归档恢复和清空 EPG 后强制重新下载 |
| 首次设置 DPAD 焦点 | 通过 | GitHub API 35 通用镜像从完整 Activity 发送方向键，验证播放列表 → XMLTV → 测试连接；测试在 Activity 启动前临时重置首次设置状态并在结束后恢复，可在已配置过的设备上重复运行且不改变原有来源配置；测试按钮使用 TV Material 焦点实现 |
| 手机扫码设置 | 本地自动化通过，实机未验证 | JVM 实际启动临时 HTTP 服务并验证令牌、HTML 转义、提交、状态回写、过期和请求体限制；Android TV 设备测试验证首次设置页可以启动会话并显示本地二维码。实体手机、电视和 AP 隔离环境仍需实测 |
| Debug APK | 通过 | `com.wangjingfei.hometv.debug`，基线版本 `0.4.0-debug`，最低 API 23；`0.5.0-debug` 构建见上表 |
| Release 构建、R8 与签名链路 | 通过 | 已生成未签名 release APK；一次性 JKS 的 v1/v2 签名和证书读取通过，真实 release keystore 升级仍待验证 |
| 仓库静态检查 | 通过 | Python、Compose、秘密特征和 Android TV 工程结构 |
| 当前后端快速在线检查 | 通过 | 112 个频道，抽测组播/HLS 实际播放，EPG 匹配 100/112 |
| 本机 Android TV 模拟器 | 通过 | Android TV API 36 / Android 16 ARM64 镜像；Debug APK 安装及 TV 启动器启动通过，8 项 `connectedDebugAndroidTest` 全部通过，其中新增手机设置二维码弹窗测试；连接 NAS 实际导入 112 个频道和 11,304 条节目，并从上海新闻综合 HLS 解码出视频画面 |
| 物理电视安装/启动器展示 | 部分通过 | 用户已在 Sony Android TV 安装并进入 `0.6.1` 客户端；当前 ADB 没有连接设备，无法采集系统日志或执行自动化冒烟检查 |
| 遥控器全路径 | 模拟器关键路径通过，实体电视未验证 | 首次设置三步 DPAD 路径已在 API 35 模拟器通过；API 36 模拟器从完整 Activity 注入 `901` 数字键并验证首页焦点跳转，再验证当前频道 → 分组 → 设置、播放器浮层与两级返回、设置返回按钮 → M3U → XMLTV → 返回首页，并在结束后恢复原配置、清理测试频道。完整实体遥控器手感仍需电视验证 |
| 普通频道解码 | 模拟器通过，Sony 实体电视复现间歇失败 | 本机 Android TV API 36 模拟器可从上海新闻综合 HLS 解码并显示动态画面。2026-12-04 Sony 实体电视上的正式 `0.6.1` 和关闭自动音频焦点的测试包均出现 CCTV1 无声、无画面并在 30 秒后触发首帧超时；测试包首次成功后再次打开也失败，因此音频焦点假设被否定。现场后端从空闲状态启动后 HLS 播放列表持续前进，客户端则在 `stop()` 后恢复同一媒体项时没有回到 live edge。当前修复为恢复和重试前调用 `seekToDefaultPosition()`，等待实体机连续打开验证。 |
| 音频焦点与播放常亮 | 模拟器通过，Sony 播放恢复待复测 | 继续使用 `USAGE_MEDIA / CONTENT_TYPE_MOVIE` 并由 Media3 自动处理音频焦点；关闭自动音频焦点仅出现一次不可重复的成功，不保留该修改。屏幕常亮仍跟随 `isPlaying`，Home/后台停止播放器的资源释放策略不变。 |
| 4K 解码（模拟器） | 未通过，不能代表实体电视 | BesTV动画「4K」识别为 HEVC 3840×2160；模拟器创建了 `c2.goldfish.hevc.decoder`，但持续处于缓冲状态且未渲染首帧。日志出现 `PesReader: Unexpected start code prefix`；同一模拟器切回上海新闻综合后可正常播放。宿主机读取 NAS HLS 分片返回 HTTP 200（约 5.8 MB），因此当前证据更指向模拟器 4K/HEVC 解码路径，不足以判断频道流在实体电视上的兼容性。 |
| 首帧超时保护 | 通过 | API 36 TV 模拟器播放上述 4K 流时，30 秒无首帧后停止播放器并显示“电视不支持编码或直播流不完整”的提示及重试/诊断操作；普通频道首帧到达后取消计时。实体电视仍需单独验收。 |
| 4K 解码（实体电视） | 未验证 | 尚未在目标电视确认 4K 首帧、稳定性、缓冲和画面流畅度 |
| 连续播放 1 小时/连续换台 | 未验证 | 需要目标电视与 NAS 联合观察 |
| Home/返回后的 HLS 释放与恢复 | 修复完成，实体电视待复测 | API 36 TV 模拟器按 Home 后播放器变为 `NONE`，音频焦点和有效亮屏占用均已释放。实体电视暴露出 `stop()` 保留旧直播位置的问题；恢复同一频道、手动重试和暂停恢复现已先回到 live edge，再按需准备播放器，仍需连续多次前后台切换确认。 |
| 初次来源测试流程 | 自动化部分通过，未实机验证 | M3U、XMLTV 和真实 HLS 样例探测通过后才允许应用来源；修改输入会使旧测试失效；三步焦点路径已自动化 |
| GitHub Actions 自动构建 | 通过 | 运行 `43711912704` 的 build 与 instrumentation 作业均通过；仓库检查、35 项 JVM 测试、Android 构建、Release 签名路径和 API 34 Android TV 1080p 镜像上的 8 项设备测试通过 |
| release 签名、升级和回滚 | 部分通过 | 一次性 JKS 与长期正式 JKS 的签名构建、证书一致性、APK 完整性和正式 Release 均已验证；尚未在同一电视验证升级/回滚 |

本地构建命令：

```sh
cd android-tv
./gradlew --no-parallel testDebugUnitTest compileDebugAndroidTestKotlin assembleDebug assembleRelease
./gradlew --no-parallel lintDebug
```

家庭网络在线检查：

```sh
make live-check-quick
```

## 版本锁定原因

工程使用 Android 36 和 AGP 8.13.2。2026 年最新一批 Compose/Lifecycle/Navigation/Hilt 依赖已经要求 API 37 与 AGP 9.1，因此本开发版锁定到兼容 Android 36 的版本：Compose BOM `2025.06.01`、Lifecycle `2.9.4`、Hilt `2.57.2`、Room `2.7.2`、OkHttp `4.12.0`。这不是功能降级，而是避免把未完成迁移的新构建工具混入首版。

## 实机验收步骤

1. 在电视开发者设置中开启网络调试，记录电视 IP。
2. 使用 `adb connect <电视IP>:5555` 并确认授权。
3. 安装 Debug APK，确认“家庭电视”出现在 TV 启动器中。
4. 仅用五向键完成首次同步、分组、搜索、收藏、播放、换台、字幕和返回。
5. 抽测一个普通频道和一个 4K 频道，记录首帧时间、缓冲与错误提示。
6. 连续播放 1 小时，再连续换台 20 次，同时观察 NAS 的活动 FFmpeg 数量。
7. 分别停止 EPG、HLS 和路由器 udpxy，核对诊断结论；测试后恢复服务。

连接设备后执行数据库迁移和收藏归档仪器测试：

```sh
./gradlew connectedDebugAndroidTest
```

在仓库根目录安装并验证 TV 启动器启动链路：

```sh
make android-device-check
```

需要在同一设备上先跑仪器测试再安装启动时：

```sh
./scripts/verify-android-device.sh --with-tests
```

GitHub Actions 工作流位于 `.github/workflows/android-tv.yml`。2026-11-16 已核验 PR #17 的运行 `43826846641`：完整构建和 API 34 Android TV 1080p 镜像的 9 项设备测试均通过。9 项包括原有 5 项 Room/数据行为测试、2 项完整 Activity 的首次设置 DPAD/手机二维码测试、1 项首页数字键/播放器/设置关键路径测试，以及新增的 1 项真实 Room + MockWebServer 后端故障降级测试。系统返回通过 Activity 的 `OnBackPressedDispatcher` 验证，实体遥控器和手机实网扫码仍归入延期的实机验收。本机 Android TV API 36 模拟器此前也已通过原有 8 项设备测试和启动冒烟检查。后续提交仍以各自运行结果为准。构建与 Lint 使用两个串行的 `--no-parallel` Gradle 调用，避免 Lint 在 Hilt release 源码重建期间读取到已替换的中间文件。
