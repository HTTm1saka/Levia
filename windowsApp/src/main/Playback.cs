// SPDX-License-Identifier: GPL-3.0-only
using System;
using System.IO;
using System.Text.RegularExpressions;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

// One isolated browser per request. Only the video id crosses stdin.
sealed class Playback : Form {
    protected override bool ShowWithoutActivation { get { return true; } }
    readonly WebView2 view = new WebView2();
    readonly Timer limit = new Timer { Interval = 16000 };
    readonly Timer poll = new Timer { Interval = 350 };
    readonly string page, script;
    static bool Allowed(string url) {
        Uri uri;
        return Uri.TryCreate(url, UriKind.Absolute, out uri) && uri.Scheme == "https" &&
            uri.Port == 443 && uri.UserInfo.Length == 0 &&
            Regex.IsMatch(uri.IdnHost, @"(^|\.)(iesdouyin|douyin|douyinstatic|douyinpic|douyinvod|douyincdn|zjcdn|byteimg|bytedance|snssdk|amemv|bytedancecdn|bytednsdoc|bytegoofy|ibytedtos|bytetos|bytecdn|bytescm|zijieapi)\.com$");
    }
    Playback(string id) {
        page = "https://www.iesdouyin.com/share/video/" + id + "/";
        script = File.ReadAllText(Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "douyin-playback.js")).Replace("WORK_ID", id);
        ShowInTaskbar = false;
        Opacity = 0;
        ClientSize = new System.Drawing.Size(390, 844);
        view.Dock = DockStyle.Fill;
        Controls.Add(view);
        limit.Tick += delegate { Close(); };
        Shown += async delegate {
            limit.Start();
            try {
                var env = await CoreWebView2Environment.CreateAsync(null, Path.Combine(Environment.CurrentDirectory,"profile"));
                if (IsDisposed) return;
                await view.EnsureCoreWebView2Async(env);
                var core = view.CoreWebView2;
                core.IsMuted = true;
                core.Settings.AreDevToolsEnabled = false;
                core.Settings.AreDefaultScriptDialogsEnabled = false;
                core.Settings.IsWebMessageEnabled = false;
                core.Settings.AreHostObjectsAllowed = false;
                core.Settings.UserAgent = "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
                core.NavigationStarting += (s,e) => { if (e.Uri.Split('?','#')[0] != page) e.Cancel = true; };
                core.FrameNavigationStarting += (s,e) => { e.Cancel = true; };
                core.NewWindowRequested += (s,e) => { e.Handled = true; };
                core.DownloadStarting += (s,e) => { e.Cancel = true; };
                core.PermissionRequested += (s,e) => { e.State = CoreWebView2PermissionState.Deny; };
                core.BasicAuthenticationRequested += (s,e) => { e.Cancel = true; };
                core.AddWebResourceRequestedFilter("*", CoreWebView2WebResourceContext.All);
                core.WebResourceRequested += (s,e) => {
                    if (!Allowed(e.Request.Uri))
                        e.Response = env.CreateWebResourceResponse(null,403,"Blocked","");
                };
                poll.Tick += async delegate {
                    poll.Stop();
                    try {
                        string data = await core.ExecuteScriptAsync(script);
                        if (IsDisposed) return;
                        if (data != null && data.StartsWith("{") && data.Length <= 12000) {
                            Console.WriteLine(data);
                            Console.Out.Flush();
                            Close();
                        } else poll.Start();
                    } catch { Close(); }
                };
                core.Navigate(page);
                poll.Start();
            } catch { Close(); }
        };
    }
    protected override void OnFormClosed(FormClosedEventArgs e) {
        poll.Dispose();
        limit.Dispose();
        view.Dispose();
        base.OnFormClosed(e);
    }
    [STAThread]
    static void Main() {
        try {
            var id = Console.ReadLine();
            if (id != null && Regex.IsMatch(id, "^[0-9]{1,24}$")) Application.Run(new Playback(id));
        } catch { Environment.ExitCode = 1; }
    }
}
