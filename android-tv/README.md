# Android TV 客户端

`android-tv/` 是“家庭电视”原生 Android TV / Google TV 客户端。`0.7.3` 已于 2026-12-08 发布，在 `0.7.2` 基础上修复播放器数字选台字体颜色看不清、扩展播放器快捷频道栏至当前范围全部频道并阻止边界掉行、首页改为后台静默拉取过时节目单并失败重试，并将首页重构为顶部横向分组 + 双列频道网格布局。正式安装包见 [GitHub Release](https://github.com/wangjingfei/iptv-sh/releases/tag/v0.7.3)。正式版自更新流程、长期 release keystore、GitHub Secrets、云端签名和固定更新地址均已验证，GitHub Actions 使用 API 34 Android TV 镜像执行设备测试。

## 已实现

- 从可修改的 M3U 和 XMLTV 地址同步频道与节目单。
- 首次安装先单独测试播放列表、XMLTV 与样例 HLS；进入首次设置页默认聚焦“测试连接”避免自动弹出软键盘，测试通过后自动聚焦“保存并进入直播”，确认后才保存来源并导入，测试失败不会覆盖已有设置。
- 首次设置页和设置页可临时显示二维码，在同一局域网的手机网页中填写来源；手机提交后仍由电视测试，测试通过后弹窗自动聚焦“应用已测试来源”供电视端确认，手机状态页按阶段展示说明且支持测试通过或失败后返回修改重填。
- 使用 ETag/Last-Modified 条件请求，未变化的数据不会重复解析和写库。
- Room 缓存频道/节目，DataStore 保存来源配置和上次频道。
- 数据库显式迁移到 v3；节目缺少结束时间时仍可保存，消失频道的收藏保留 30 天。
- 全部、收藏、最近和确定性频道分组，支持名称或频道号搜索。
- 首页采用“顶部横向分组条 + 左侧双列频道网格（66%）+ 右侧节目单（34%）”布局，单张频道卡片为紧凑双行（频道号、频道名、收藏标识与当前节目），一屏可同时展示 10~12 个频道；在网格左列按左键或顶行按上键可直接跳回顶部分组条（无需逐行翻回顶部），右列或末行孤立项按右键进入节目单，从节目单按左键返回时保持当前浏览的频道位置；首页每 30 秒刷新当前节目，不展示节目单拉取时间或过期提示，后台在节目单未拉取或过时（超过 12 小时）时自动静默拉取并在失败后按 1/5/15/30 分钟退避重试（不干扰当前页面与焦点），最近更新时间仍在设置页本地数据区可见。
- 首页在节目单区展示当前与后续节目并将收藏操作集中在节目栏，避免频道卡片内部出现第二个隐蔽焦点；EPG 不可用时仍保留频道缓存；搜索入口获得焦点时不会自动拉起输入法，只有按确认键才进入文字编辑，完成或返回后收起键盘；编辑状态不拦截遥控器数字键输入，空分组或空搜索结果时焦点自动兜底在分组条；首页支持 2 秒内“再按一次返回退出”轻量防误退提示。
- Media3 HLS 全屏播放、上下换台、350 ms 换台防抖，并支持从非“全部”分组进入时在当前分组内换台与展示分组标识；首页数字键聚焦频道，播放器数字键直接换台且支持按确认键立即跳转；实体 `CH+`/`CH-` 按传统电视方向增减频道号。重新打开频道、后台恢复或手动重试时会彻底重置并重建 `HlsMediaSource`（`resetPosition = true`、`allowChunklessPreparation = false`），`PlayerView` 挂载后再启动播放并在退出时解绑 `player = null`，避免旧位置残留或无 Surface 抢跑；30 秒首帧超时或报错时自动记录播放器实时诊断快照（状态、抑制原因、缓冲与 live 偏移、音视频轨格式）。
- 播放器控制条在最后一次按键交互 5 秒后自动淡出，报错或主动暂停时保持常驻；播放报错时自动聚焦“重试”按钮；播放器顶部提供轻量瞬态提示条（展示无此频道或音轨切换结果），并每 30 秒刷新当前节目与进度条。
- `0.7.4` 候选版：首页左侧上下切换分组，右键或确认进入中间双列频道，浏览即更新右侧节目单，确认才播放；本次会话记住各组浏览位置。
- 换台反馈：上下键或 `CH+`/`CH-` 立即显示候选频道号与节目，不弹出全屏控制层；连按只提交最后一台。播放器尽可能保留上一帧，目标台首帧前先显示频道信息，800 ms 后显示连接状态，8 秒后可按确认键打开控制条并重试；30 秒首帧超时仍进入原有错误与诊断流程。无需设置，不预加载其他频道。
- 支持遥控器媒体播放/暂停键和浮层播放图标；暂停并收起控制条后保留“已暂停 · 按确定回到直播”角标，按确定键或恢复直播时回到直播默认位置。
- 主要按钮和图标按钮区分焦点态（高对比实心薄荷绿、白色边框与缩放）与已选中未聚焦态（柔和薄荷底与薄荷绿边框），避免远距离混淆；首页当前频道、分组、节目栏、设置入口、播放器浮层和设置来源输入框具有确定性的五向键焦点路径。
- 播放器数字选台浮层显式使用高对比度亮色文字（`TextPrimary`），确保在无 `Surface` 的全屏播放界面深色底板上清晰可读；快捷频道栏按顺序展示当前播放范围（当前分组或全部）的全部频道并自动滚动聚焦到当前频道，通过 `focusGroup` 与首尾边界阻断防止左右滑到边缘时跳到下一行。
- 返回首页或进入后台时停止播放器，仍处于播放页时回到前台自动恢复当前频道。
- 音轨切换（单音轨时给出明确提示）、字幕开关、播放错误码、1/2/4 秒自动重试和手动重试。
- M3U、XMLTV、EPG 健康、HLS 健康和样例频道 HLS 的诊断；设置页状态消息按成功/警告/错误区分颜色，诊断列表条目支持遥控器聚焦与上下滚动浏览。
- 解码错误启用 Media3 decoder fallback；诊断页保留最近播放错误和导入警告。
- 支持清空节目单、最近观看和收藏，并对破坏性操作二次确认（确认框默认聚焦“取消”防误删）。
- 设置页可保存默认字幕状态，并把播放中选择的音轨偏好恢复为自动。
- Leanback 启动入口、横屏全屏、无触摸屏依赖、带“家庭电视”名称的电视 banner，以及由屋顶、电视屏幕和播放符号组成的彩色/单色 launcher 图标。
- 正式版启动两秒后异步检查 GitHub Release，每 24 小时最多自动检查一次；全屏播放期间暂缓弹出更新对话框避免打断观影，下载与校验弹窗支持“后台继续”收起，回到首页或设置页再提示，设置页也可手动检查。
- 下载 APK 后校验清单大小、SHA-256、包名、版本号和签名证书，再交给 Android 系统确认安装。
- 临时下载文件保持 `.apk` 扩展名；Android 9 及以上读取 `signingInfo` 失败时回退到兼容的 `signatures` 字段，仍然同时校验清单证书和当前应用证书，不降低安全边界。
- 开发版包名为 `com.wangjingfei.hometv.debug`，不会尝试安装正式版更新，避免形成两个包或破坏签名升级链。

详细产品与验收基线见[《Android TV 应用详细设计》](../docs/android-tv-player.md)，当前验证结果见[《Android TV 开发验证记录》](../docs/android-tv-test-report.md)。

## 构建

需要 JDK 17 或更高版本，以及包含 Android 36 平台的 Android SDK。首次构建前创建不提交 Git 的 `local.properties`：

```properties
sdk.dir=/你的/Android/Sdk
```

执行：

```sh
./gradlew --no-parallel testDebugUnitTest compileDebugAndroidTestKotlin assembleDebug
./gradlew --no-parallel lintDebug
```

APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。安装到已开启 ADB 的电视或盒子：

```sh
adb connect <电视IP>:5555
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.wangjingfei.hometv.debug/com.wangjingfei.hometv.MainActivity
```

也可以在仓库根目录运行可重复的设备冒烟检查。脚本会自动选择唯一已授权设备、安装 APK、从 TV 启动器启动并确认应用进入前台；前台 Activity 检测兼容新版 Android 输出的 `topResumedActivity`，也兼容旧版字段：

```sh
make android-device-check
```

存在多个 ADB 设备时用 `ANDROID_TV_SERIAL=<序列号>` 指定目标。需要同时执行当前 10 项设备测试时运行：

```sh
./scripts/verify-android-device.sh --with-tests
```

脚本通过只证明安装和启动链路可用；首次设置以外的完整遥控器路径、4K 解码和长时间播放仍需人工观察。

关键遥控器用例还覆盖首页三栏焦点路径：数字键跳台、频道栏进入节目栏并返回、播放器两级返回，以及设置页双向焦点导航。软件模拟器没有 KVM 时可能需要提高测试等待时间；这不改变生产界面的数字输入时限或浮层自动隐藏时间。

`0.7.1` 播放重置与诊断增强不改变数据库版本、播放源配置、网络协议或长期签名链。可直接从 `0.5.0` 至 `0.7.0` 原位覆盖升级；需要回滚时安装 `0.7.0` 或 `0.6.2` 正式包，收藏、节目单缓存和来源设置无需迁移。2026-12-06（`Asia/Shanghai`）实体电视已确认 `0.7.1` 可正常播放；连续多次前后台切换复测以及实体遥控器全路径仍需现场确认。

### 0.6.0 更新签名误报处理

若 `0.5.0` 或 `0.6.0` 在下载并校验更新后显示“更新包签名与清单不一致”，公开 APK 与 `update.json` 本身不需要重新下载或更换签名。旧版客户端在文件仍名为 `.apk.part` 时调用电视系统读取证书，部分 OEM 系统只返回包名和版本、不返回签名，因此产生误报。

该错误发生在旧版客户端内部，无法通过替换服务器清单修复。需要从 GitHub Release 手动下载并安装一次 `0.6.1`；包名与长期签名证书保持不变，Android 系统允许覆盖安装并保留应用数据。安装后未来版本继续使用应用内更新。

卸载开发版即可回滚，不会影响路由器或 NAS：

```sh
adb uninstall com.wangjingfei.hometv.debug
```

## 默认来源

- M3U：`http://192.168.31.200:8091/playlist.m3u`
- XMLTV：`http://192.168.31.200:8091/epg.xml`

地址只是开发版预填值，可在首次连接页或设置页修改。明文 HTTP 只接受 RFC 1918、`.home.arpa`、`.local` 和 localhost；公网来源必须使用 HTTPS。

## 手机扫码设置

在首次设置页或“来源与同步”中选择“手机设置”。电视会启动一个临时局域网页并显示二维码：

- 手机必须与电视处于同一 IPv4 子网；访客 Wi-Fi、AP 隔离或跨 VLAN 防火墙可能阻止访问。
- 会话使用 128 位随机令牌，十分钟后过期；关闭弹窗、切换到后台或应用来源时立即停止服务。
- 服务只接受固定表单路由，请求体上限为 8 KiB，单个 URL 上限为 2048 个字符。
- 手机提交不会直接覆盖设置。电视会复用来源测试，测试通过后仍需在电视上确认“应用已测试来源”。
- 页面和二维码都在电视本地生成，不依赖公网二维码或配置服务。

当前应用以 SDK 36 为目标，已有 `INTERNET` 权限可访问局域网。将来升级到 target SDK 37 或更高时，必须按 Android 17 规则声明并运行时申请 `ACCESS_LOCAL_NETWORK`，否则播放与扫码服务都会被系统阻止。

## 正式发布

仓库不保存 keystore 或密码。当前 Debug APK 使用 Android 调试签名，可以直接侧载，但不能视为正式发布包。正式发布时通过环境变量提供签名材料：

```sh
export HOME_TV_KEYSTORE=/安全位置/home-tv-release.jks
export HOME_TV_STORE_PASSWORD='...'
export HOME_TV_KEY_ALIAS='home-tv'
export HOME_TV_KEY_PASSWORD='...'
./gradlew assembleRelease
```

四项变量不齐全时仍可验证 R8 构建，但输出文件是 `app-release-unsigned.apk`。正式签名后需要生成 SHA-256，并在同一台物理电视上验证安装、升级和回滚。

### GitHub Release 自动更新

应用固定读取以下 HTTPS 地址：

```text
https://github.com/wangjingfei/iptv-sh/releases/latest/download/update.json
```

`.github/workflows/android-tv-release.yml` 在推送 `v*` 标签时构建同一次签名的 APK，生成 `update.json`，再把两者发布到 GitHub Release。仓库需要预先配置四个 Actions Secrets：

- `HOME_TV_KEYSTORE_BASE64`：长期 release keystore 的 Base64 内容。
- `HOME_TV_STORE_PASSWORD`：keystore 密码。
- `HOME_TV_KEY_ALIAS`：签名别名。
- `HOME_TV_KEY_PASSWORD`：签名私钥密码。

当前长期签名证书 SHA-256 指纹为：

```text
2759ad17a978eda42ee4d1821088114c03785e1beb538c7e2995e66cd3d376a6
```

首次正式发布前先手动运行 dry-run，验证 GitHub Secrets、签名 APK 和更新清单。该操作使用只读仓库权限，只上传保留 7 天的 Actions artifact，不创建标签或 GitHub Release；只有标签事件的独立发布 job 拥有 Release 写权限。2026-11-16 的首次云端 dry-run `43816612953` 已通过，且复核确认当时未创建 Release：

```sh
gh workflow run android-tv-release.yml --ref main --repo wangjingfei/iptv-sh
gh run watch --repo wangjingfei/iptv-sh
```

release keystore 是应用的长期身份。丢失后无法给已安装版本做原位升级；泄露后必须视为发布身份失陷。原始 JKS、密码和恢复说明必须保存在独立的加密备份中，不得提交到 Git。`v0.5.0`、`v0.6.0`、`v0.6.1`、`v0.6.2`、`v0.7.0` 和 `v0.7.1` 均使用同一长期签名链发布；后续版本必须先更新 `versionCode` 和 `versionName`，测试通过后再推送与版本名一致的标签：

```sh
git tag v0.5.1
git push origin v0.5.1
```

标签必须与 `versionName` 完全一致。工作流会拒绝版本不一致、缺少密钥、未签名 APK 或无法读取证书的发布。首次安装前还必须先把当前电视上的 Debug 包手动替换为正式包；Debug 与 Release 的包名和签名不同，Android 无法把两者视为同一个应用。以后只要一直使用同一 release keystore，应用内更新即可保留设置和数据。

构建和发布是两个独立 job：构建 job 只有仓库只读权限，发布 job 才有 Release 写权限。发布 job 不 checkout 源码，因此 `gh release create` 必须显式传入 `--repo "$GITHUB_REPOSITORY"`；否则 `--verify-tag` 会错误地尝试从当前目录读取本地 Git 仓库。如果签名构建与 artifact 上传已经成功、但发布命令失败，不得移动或重建版本标签，应先修复发布命令，再从原运行下载同一签名 artifact 创建 Release：

```sh
gh run download <运行编号> \
  --repo wangjingfei/iptv-sh \
  --name android-tv-release-<标签对应提交SHA> \
  --dir /tmp/home-tv-release

gh release create v0.5.0 \
  --repo wangjingfei/iptv-sh \
  /tmp/home-tv-release/home-tv-0.5.0.apk \
  /tmp/home-tv-release/update.json \
  --verify-tag --generate-notes --title '家庭电视 0.5.0'
```

本地也可从已签名 APK 生成相同格式的清单：

```sh
python3 ../scripts/generate-android-update-manifest.py \
  --apk app/build/outputs/apk/release/app-release.apk \
  --apk-url https://github.com/wangjingfei/iptv-sh/releases/download/v0.5.0/home-tv-0.5.0.apk \
  --output /tmp/update.json \
  --aapt2 "$ANDROID_HOME/build-tools/36.0.0/aapt2" \
  --apksigner "$ANDROID_HOME/build-tools/36.0.0/apksigner" \
  --release-notes '新增应用内自动更新'
```

首次安装或首次应用内更新时，电视可能要求为“家庭电视”开启“安装未知应用”。授权完成并返回应用后会自动继续打开系统安装器；未授权返回时保留待安装状态，不会反复跳转。该授权只允许应用调用系统安装器，不会绕过系统的安装确认。Google Play Core 的应用内更新不支持 Android TV，因此本项目使用 GitHub Release 分发和 Android 系统安装界面。

可使用一次性临时 keystore 验证 Gradle 签名配置与 APK 完整性；脚本结束后会删除临时密钥和测试签名 APK，不能把它当成正式发布包：

```sh
make android-signing-check
```

检查脚本从 Release 构建生成的 `BuildConfig.java` 读取当前版本，并核对 APK 实际元数据与 `update.json`，版本升级时无需在脚本中维护第二份版本常量。若 Release 输出目录已存在同名签名 APK，脚本会在运行期间暂存它，并在退出时恢复原文件。
