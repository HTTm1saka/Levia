# ADR 0004 · Android 系统 VPN 与 X 下载

2026-12-13，内部修复。关联 R03、R04、R06、R10、R17 和 T02、T04、T08、T17。

## 复现和判断

用户反馈 Android ARM64 设备上浏览器可播放，Raven 提示网络路径被阻止。系统使用 Clash VpnService，开启 DNS 处理与系统 HTTP 代理。截图不能证明手机实际 DNS 返回值。API 31 模拟器通过 Windows 宿主网络访问，实测 X 接口解析到 198.18.0.0/15。原版在 QUEUED、RESOLVING 之后 FAILED，错误为 PRIVATE_NETWORK。该地址段并非公网地址，之前只有 Windows 实现了隧道路由核对。

## 方案

仅增加 ACCESS_NETWORK_STATE。引擎通过已有子进程管道询问 Android 当前网络，发送域名或限定网段中的地址，不传入完整 URL、凭据或代理订阅。父进程使用 [ConnectivityManager](https://developer.android.com/reference/android/net/ConnectivityManager)、[NetworkCapabilities](https://developer.android.com/reference/android/net/NetworkCapabilities)、[LinkProperties](https://developer.android.com/reference/android/net/LinkProperties) 与 [RouteInfo](https://developer.android.com/reference/android/net/RouteInfo)。不创建 VPN、内置代理或修改系统设置。

- 对受支持域名的 HTTPS 443 请求，虚拟 IPv4 地址只能来自同一主机名的解析结果，且须匹配当前 VPN 的最长单播路由。连接前再查一次。普通私网、环回和直接输入的虚拟 IP 仍受限制。
- 系统有本地 HTTP 代理时，核对当前应用的 ProxySelector 与系统 ProxyInfo。要求 VPN 生效、系统指定的同一 IPv4 回环地址与同一端口（下方补充决策）。仅向受支持站点发起 HTTPS CONNECT，保留证书和主机名校验。重定向重新检查。端口变化、PAC 或不支持的代理拒绝使用。没有向用户提供应用内代理开关。
- 诊断区分 VPN_ROUTE、SYSTEM_PROXY、TLS、NETWORK 和 PRIVATE_NETWORK。错误消息不包含完整目标、IP、代理地址或第三方输出。

### 2026-12-14 · B 站媒体路由与诊断 v4

ARM64 手机在系统代理下复现。B 站播放接口成功返回视频与音频，但指定的 `upos-hz-mirrorakam.akamaized.net` 在 CONNECT 前被 Raven 拒绝。现仅对 B 站提取器在本次播放响应中给出的该主机 HTTPS 443 媒体地址启用受控通道。只接受无请求体的 GET，在线程内按完整地址绑定，结束后清理，重定向逐次重新校验。其他 Akamai 主机、手工输入的相同地址、端口和协议不自动获得权限。保留系统 VPN、代理与证书校验。

另一次真机运行，主节点返回 567，备用节点返回 403，停止请求。B 站 m4s 初次请求现携带 `Range: bytes=0-`，已有范围原样保留。随后两次下载中主节点音视频均返回 206，未再次触发备用节点。没有覆盖全部网络和端点。API 提前断开仍需按独立问题处理。

详细请求日志仍需主动开启或选用单次记录重试。按白名单收集网络类型、代理端口、耗时、隧道状态、TLS 与请求头存在性、响应元数据、分 P 与备用来源判断。仅记录数字和允许的标记，响应正文、签名参数、凭据及原始异常不入日志。预览按选择附加脱敏地址及本地地址快照。新事件记录执行版本，旧事件保留未知。导出版本来自 Android 构建信息。测试只向隔离的 integration 包通过标准输入传递样本，测试后清理。

### 2026-12-13 补充决策 · 回环地址和可选 IP 快照

手机的两次新尝试在 RESOLVING 阶段报告 SYSTEM_PROXY / PROXY_NOT_LOCAL。原有判断只接受 localhost 或 127.0.0.1，引擎也将端点写死为 127.0.0.1。[Clash Meta for Android 的 listenHttp 实现](https://raw.githubusercontent.com/MetaCubeX/ClashMetaForAndroid/main/service/src/main/java/com/github/kr328/clash/service/clash/module/TunModule.kt) 可以在 127/8 中随机选择监听地址。用户原日志不含 IP，不能由此断言该手机使用的具体地址。

- Android 对系统配置、选择结果和已解析地址逐一核对。接受标准点分十进制 IPv4 回环字面量，仅将 localhost 规范为 127.0.0.1。引擎管道传递实际回环地址和端口，Python 再次验证后按原值连接。连接前重新核对，代理变化即终止。拒绝普通局域网代理、直接访问回环目标、未经授权的站点及非 HTTPS 隧道，不回退直连。
- 按用户要求和 SECURITY.md，在导出预览提供默认关闭的 IP 选项。勾选时从本机接口、当前活动网络和系统默认代理收集局部地址。仅输出私有、链路本地或回环地址，不解析主机名，不查询公网 IP。字段 device_ip 为本机已启用的非环回接口地址，active_ip 为当前网络地址，vpn 为当前网络的 VPN 标记，system_proxy_ip 为当前系统代理地址。不可显示的代理记作 hidden，缺失用横线。快照反映勾选时的状态，无法还原旧任务失败时的网络。取消勾选或关闭预览会移除快照，不写入任务历史。
- 未引入新依赖或系统权限。仍需手机网络实测，未开放任意局域网代理或 IPv6 代理连接。

## 证据边界

早期版本和修复版在同一台模拟器访问同一授权动图。AVD 自身看不到宿主 VPN，使用仅在 -PauthorizedSmoke 构建的本地测试入口注入宿主的路由判断。测试前在 Windows 上通过 IP Helper 确认 X、Twitter 和视频域名的虚拟地址走隧道。下载、提取、GIF 转换、MediaStore 提交和回读全部实际运行。回读 40 帧、4 秒、2,094,973 字节，文件基名匹配任务创建时间。测试文件已清理。该入口不打入应用 APK 和默认测试包。

Python 自动化检查虚拟地址、路由撤销、端口变化、CONNECT 目标、重定向目标限制和本地地址拒绝。未在真实 Android VPN 上实测系统代理和隧道路由。普通 LAN 代理、PAC、非默认虚拟地址池等仍有兼容性限制。
