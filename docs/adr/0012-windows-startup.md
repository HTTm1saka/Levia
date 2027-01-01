# ADR 0012 · Windows 首次输入

Windows x64 分发包取得应用锁后，通过 JNI 在同进程的独立 Win32 消息线程上创建编辑框。用户可以输入、粘贴、选择快速下载或详细配置。Win32 线程串行处理操作和交接请求。Compose 窗口显示后，通过内存一次性交接文本与操作，按现有 Workspace 及队列规则执行。启动阶段关闭窗口会取消待处理的操作。DLL 不可用时直接进入 Compose。

解压后的 JVM 模块随应用分发，避免在每次启动时重复解压。任务恢复与 AWT 及图标初始化并行。重复启动通过修改当前用户数据目录中 app.lock 的时间通知现有窗口恢复显示。关闭行为继续使用托盘偏好。

构建需要 JDK 17 头文件和 PATH 中的 x64 MinGW-w64 GCC。只调用系统 Win32 控件和 JDK 接口。安装包包含 QuickEntry.dll。用 PowerShell 7 运行 scripts/Test-WindowsStartup.ps1 -AppRoot windowsApp/build/levia-fast/main/app，使用独立的 LOCALAPPDATA，分别记录从创建进程前到可输入中文及换行、完整窗口显示、二次启动恢复最小化窗口的时间。
