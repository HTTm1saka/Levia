# ADR 0009 · Android 手机登录 B 站

2026-12-26，关联 R09、R35、T07、T14、T17，补充 [ADR 0008](0008-bili-cookie.md)。

## 背景和选择

手动导入适合已有凭据的用户，单独使用手机时很难从桌面浏览器导出 Cookie。外部浏览器和 Custom Tabs 没有向调用应用返回 B 站会话 Cookie 的接口。Android 端在用户点击后用系统 WebView 打开 [B 站手机登录页](https://passport.bilibili.com/h5-app/passport/login)。复用设备提供的渲染组件，无需捆绑浏览器内核、添加依赖、权限或更改最低 Android 版本。Windows 沿用手动导入。

- [WebView 与 Chrome 的数据隔离](https://developer.chrome.com/docs/webview)
- [Android CookieManager](https://developer.android.com/reference/android/webkit/CookieManager)
- [Android WebView 地址校验](https://developer.android.com/privacy-and-security/risks/unsafe-uri-loading)

## 授权和回退

网站预设中的保存操作沿用当前的默认下载身份。下载设置中的「保存并用于本次解析」会立即重新解析当前 B 站视频，其他任务的默认值不变。网页必要的 JavaScript 和 DOM 存储仅用于登录窗口，不读取表单、不开放原生桥。主页面限定 HTTPS 的 passport、m、www 三个 bilibili.com 域名。验证码与登录方式由网站决定，无法加载或验证时仍可匿名或手动导入。

### 协议区布局修复

在 Android 12 模拟器上，原网页绝对定位的协议说明与登录按钮重叠。两个协议链接均要求另开窗口，原设置拦截了点击。仅在 `https://passport.bilibili.com/h5-app/passport/login` 页面加载完成时执行固定脚本插入一条样式表，协议说明随表单排列，扩大原链接的触摸范围。脚本不接收外部参数、不返回数据、不修改协议文字或同意状态。两个链接沿用本窗口的 HTTPS 站点限制，阅读后可以返回登录页。协议阅读页另提供「在浏览器中查看」，仅将去掉查询和片段的 HTTPS 官方 `/blackboard/` 地址交给系统浏览器；返回应用后点「返回」或使用系统返回键可回到登录页。网页结构可能变化，回归测试需要验证布局和实际点按。

本应用的 WebView 数据区仅供这一登录流程使用。每次打开先清除旧 Cookie，等待回调再加载。用户点击保存时只检查适用于 https://api.bilibili.com/ 的唯一 SESSDATA，用固定 HTTPS 登录检查接口验证，禁止重定向，验证成功后再替换加密文件。关闭时清理 WebView 缓存、历史、站点存储和 Cookie。进程异常终止可能中断异步清理，下次打开时重新清理。今后若增加其他 WebView 功能，须先分离存储区。

测试范围见[测试记录](../TESTING.md)。未用真实账户验证短信、验证码、支付权限或实际可用画质。
