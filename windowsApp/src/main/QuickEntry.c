// SPDX-License-Identifier: GPL-3.0-only
#define UNICODE
#define _UNICODE
#include <windows.h>
#include <jni.h>

enum { TITLE, HINT, QUICK, DETAILS, PASTE, WAITING, INVALID, COUNT };
static WCHAR labels[COUNT][128];
static BOOL dark;
static int limit;
static HANDLE thread, ready;
static HWND form, edit, buttons[3], status;
static HFONT normal, heading;
static HBRUSH surface;
static int action;
static BOOL pasted;
static LONG closed;
static WCHAR *draft;
static int length;
static const WCHAR className[] = L"LeviaQuickEntry";

static int dp(int value) {
    return MulDiv(value, GetDpiForWindow(form), 96);
}

static HFONT font(int size) {
    return CreateFontW(-dp(size), 0, 0, 0, FW_NORMAL, FALSE, FALSE, FALSE,
        DEFAULT_CHARSET, 0, 0, CLEARTYPE_QUALITY, 0, L"Segoe UI");
}

static HWND control(LPCWSTR type, LPCWSTR caption, DWORD style, int x, int y, int w, int h, HFONT face) {
    HWND child = CreateWindowW(type, caption, WS_CHILD | WS_VISIBLE | style,
        dp(x), dp(y), dp(w), dp(h), form, NULL, GetModuleHandle(NULL), NULL);
    SendMessage(child, WM_SETFONT, (WPARAM)face, FALSE);
    return child;
}

static LRESULT CALLBACK handle(HWND window, UINT message, WPARAM wp, LPARAM lp) {
    switch (message) {
    case WM_SETFOCUS:
        if (edit && !action) SetFocus(edit);
        return 0;
    case WM_CTLCOLORSTATIC:
    case WM_CTLCOLOREDIT:
        SetTextColor((HDC)wp, dark ? RGB(255,255,255) : RGB(25,25,25));
        SetBkMode((HDC)wp, TRANSPARENT);
        return (LRESULT)surface;
    case WM_COMMAND:
        if (HIWORD(wp) == EN_CHANGE && (HWND)lp == edit) {
            pasted = FALSE;
            if (status) SetWindowText(status, L"");
            return 0;
        }
        if (HIWORD(wp) != BN_CLICKED || action) break;
        if ((HWND)lp == buttons[2]) {
            SetFocus(edit);
            // Only this explicit button uses the site's reception preference.
            BOOL accepted = FALSE;
            if (OpenClipboard(window)) {
                HANDLE data = GetClipboardData(CF_UNICODETEXT);
                LPCWSTR text = data ? GlobalLock(data) : NULL;
                if (text) {
                    if (*text && lstrlenW(text) <= limit)
                        accepted = SetWindowText(edit, text);
                    GlobalUnlock(data);
                }
                CloseClipboard();
            }
            if (accepted) {
                pasted = TRUE;
                SendMessage(edit, EM_SETSEL, -1, -1);
            } else {
                SetWindowText(status, labels[INVALID]);
            }
            return 0;
        }
        if ((HWND)lp == buttons[0] || (HWND)lp == buttons[1]) {
            action = (HWND)lp == buttons[0] ? QUICK : DETAILS;
            SendMessage(edit, EM_SETREADONLY, TRUE, 0);
            for (int i = 0; i < 3; ++i) EnableWindow(buttons[i], FALSE);
            SetWindowText(status, labels[WAITING]);
        }
        return 0;
    case WM_CLOSE:
        InterlockedExchange(&closed, TRUE);
        action = -1;
        DestroyWindow(window);
        return 0;
    case WM_APP:
        if (!action && pasted) action = PASTE;
        length = GetWindowTextW(edit, draft, limit + 1);
        DestroyWindow(window);
        return 0;
    case WM_DESTROY:
        PostQuitMessage(0);
        return 0;
    }
    return DefWindowProc(window, message, wp, lp);
}

static DWORD WINAPI showEntry(void *unused) {
    (void)unused;
    HINSTANCE instance = GetModuleHandle(NULL);
    surface = CreateSolidBrush(dark ? RGB(25,25,25) : RGB(255,255,255));
    WNDCLASS wc = {0};
    wc.lpszClassName = className;
    wc.hInstance = instance;
    wc.lpfnWndProc = handle;
    wc.hCursor = LoadCursor(NULL, IDC_ARROW);
    wc.hbrBackground = surface;
    WCHAR path[MAX_PATH];
    if (GetModuleFileName(NULL, path, MAX_PATH) < MAX_PATH)
        wc.hIcon = ExtractIconW(instance, path, 0);
    if (!RegisterClass(&wc)) goto cleanup;
    DWORD style = WS_OVERLAPPED | WS_CAPTION | WS_SYSMENU | WS_MINIMIZEBOX;
    form = CreateWindow(className, L"Levia", style, CW_USEDEFAULT, CW_USEDEFAULT,
        640, 300, NULL, NULL, instance, NULL);
    if (!form) goto cleanup;
    RECT area;
    SystemParametersInfo(SPI_GETWORKAREA, 0, &area, 0);
    RECT rect = {0, 0, dp(624), dp(306)};
    AdjustWindowRectExForDpi(&rect, style, FALSE, 0, GetDpiForWindow(form));
    int w = rect.right - rect.left, h = rect.bottom - rect.top;
    SetWindowPos(form, NULL, (area.left + area.right - w)/2, (area.top + area.bottom - h)/2,
        w, h, SWP_NOZORDER | SWP_NOACTIVATE);
    normal = font(16);
    heading = font(28);
    control(L"STATIC", labels[TITLE], 0, 28, 20, 550, 42, heading);
    control(L"STATIC", labels[HINT], 0, 28, 72, 550, 24, normal);
    edit = control(L"EDIT", L"", WS_TABSTOP | WS_BORDER | ES_MULTILINE | ES_AUTOVSCROLL | WS_VSCROLL,
        28, 102, 568, 100, normal);
    if (!edit) {
        DestroyWindow(form);
        goto cleanup;
    }
    SendMessage(edit, EM_SETLIMITTEXT, limit, 0);
    SendMessage(edit, EM_SETMARGINS, EC_LEFTMARGIN | EC_RIGHTMARGIN, MAKELPARAM(dp(9), dp(9)));
    buttons[0] = control(L"BUTTON", labels[QUICK], WS_TABSTOP, 28, 216, 164, 38, normal);
    buttons[1] = control(L"BUTTON", labels[DETAILS], WS_TABSTOP, 200, 216, 132, 38, normal);
    buttons[2] = control(L"BUTTON", labels[PASTE], WS_TABSTOP, 340, 216, 96, 38, normal);
    status = control(L"STATIC", L"", 0, 28, 265, 568, 26, normal);
    ShowWindow(form, SW_SHOW);
    SetFocus(edit);
    UpdateWindow(form);
    SetEvent(ready);
    MSG msg;
    while (GetMessage(&msg, NULL, 0, 0) > 0) {
        if (!IsDialogMessage(form, &msg)) {
            TranslateMessage(&msg);
            DispatchMessage(&msg);
        }
    }
cleanup:
    UnregisterClass(className, instance);
    if (wc.hIcon) DestroyIcon(wc.hIcon);
    DeleteObject(heading);
    DeleteObject(normal);
    DeleteObject(surface);
    return 0;
}

JNIEXPORT void JNICALL Java_org_leviamedia_windows_QuickEntry_open(
    JNIEnv *env, jobject self, jobjectArray strings, jint night, jint maxInput) {
    (void)self;
    if (night == 2) {
        DWORD light = 1;
        DWORD bytes = sizeof(light);
        RegGetValueW(HKEY_CURRENT_USER, L"Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
            L"AppsUseLightTheme", RRF_RT_REG_DWORD, NULL, &light, &bytes);
        dark = !light;
    } else {
        dark = night;
    }
    limit = maxInput;
    for (int i = 0; i < COUNT; ++i) {
        jstring value = (*env)->GetObjectArrayElement(env, strings, i);
        int size = (*env)->GetStringLength(env, value);
        (*env)->GetStringRegion(env, value, 0, min(size, 127), (jchar *)labels[i]);
        (*env)->DeleteLocalRef(env, value);
    }
    draft = calloc(limit + 1, sizeof(WCHAR));
    ready = CreateEventW(NULL, TRUE, FALSE, NULL);
    if (draft && ready) thread = CreateThread(NULL, 0, showEntry, NULL, 0, NULL);
}

// Only the window thread reads the edit control. Joining also covers early close.
JNIEXPORT jstring JNICALL Java_org_leviamedia_windows_QuickEntry_take(JNIEnv *env, jobject self) {
    (void)self;
    if (thread) {
        HANDLE handles[] = {thread, ready};
        if (WaitForMultipleObjects(2, handles, FALSE, INFINITE) == WAIT_OBJECT_0 + 1)
            SendMessage(form, WM_APP, 0, 0);
        WaitForSingleObject(thread, INFINITE);
        CloseHandle(thread);
    }
    if (ready) CloseHandle(ready);
    jstring result = draft ? (*env)->NewString(env, (jchar *)draft, length) : NULL;
    free(draft);
    return result;
}

JNIEXPORT jboolean JNICALL Java_org_leviamedia_windows_QuickEntry_cancelled(JNIEnv *env, jobject self) {
    (void)env;
    (void)self;
    return InterlockedCompareExchange(&closed, FALSE, FALSE) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL Java_org_leviamedia_windows_QuickEntry_choice(JNIEnv *env, jobject self) {
    (void)env;
    (void)self;
    return action;
}
