// GPU weather renderer: click-through overlay windows drawn with Direct2D into a DirectComposition swap chain.
// Everything runs on one private thread that owns the windows; the exports hand it work with SendMessage.
// The particle formulas mirror FieldPainter.paintWeather, so both renderers look the same.
#define WINVER 0x0A00
#define _WIN32_WINNT 0x0A00
#include <windows.h>
#include <d3d11.h>
#include <dxgi1_2.h>
#include <d2d1_1.h>
#include <dcomp.h>
#include <cmath>
#include <cstdint>
#include <map>
#include <algorithm>
#include <vector>

#define API extern "C" __declspec(dllexport)

template <class T> static void drop(T*& p) { if (p) { p->Release(); p = nullptr; } }

struct Surface
{
    HWND hwnd = nullptr;
    int w = 0, h = 0;
    IDXGISwapChain1* chain = nullptr;
    ID2D1DeviceContext* ctx = nullptr;
    ID2D1Bitmap1* back = nullptr;
    IDCompositionTarget* target = nullptr;
    IDCompositionVisual* visual = nullptr;
    // Dirty-region presents: what the previous frame covered, and the settings it was drawn with.
    std::vector<RECT> prev, current;
    ID2D1SolidColorBrush* brush = nullptr;
    ID2D1RadialGradientBrush* glow = nullptr;
    bool havePrev = false;
    int lastVisual = -1, lastColor = 0, lastTint = 0, lastWash = 0;
};
static bool dirtyRects = true;

static HINSTANCE module;
static HANDLE thread, ready;
static HWND control;
static ID3D11Device* d3d;
static IDXGIDevice* dxgi;
static IDXGIFactory2* factory;
static ID2D1Factory1* d2dFactory;
static ID2D1Device* d2d;
static IDCompositionDevice* dcomp;
static ID2D1StrokeStyle* square;
static ID2D1DeviceContext* util;   // owns the sprite bitmaps (bitmaps are shared by every context of the device)
static std::map<int, ID2D1Bitmap1*> sprites;
static std::map<HWND, Surface> surfaces;

enum Op { MONITORS, OPEN, MOVE, DRAW, CLOSE, STOP, SPRITE, PAINT };
struct Command { Op op; HWND hwnd; int x, y, w, h, visual, color, tint, wash; double seconds; int* rects; int max; int* pixels; float* ops; int count; };

static bool createDevices()
{
    D3D_FEATURE_LEVEL level;
    HRESULT hr = D3D11CreateDevice(nullptr, D3D_DRIVER_TYPE_HARDWARE, nullptr, D3D11_CREATE_DEVICE_BGRA_SUPPORT,
        nullptr, 0, D3D11_SDK_VERSION, &d3d, &level, nullptr);
    if (FAILED(hr)) return false;
    if (FAILED(d3d->QueryInterface(__uuidof(IDXGIDevice), (void**)&dxgi))) return false;
    IDXGIAdapter* adapter = nullptr;
    if (FAILED(dxgi->GetAdapter(&adapter))) return false;
    hr = adapter->GetParent(__uuidof(IDXGIFactory2), (void**)&factory);
    adapter->Release();
    if (FAILED(hr)) return false;
    if (FAILED(D2D1CreateFactory(D2D1_FACTORY_TYPE_SINGLE_THREADED, __uuidof(ID2D1Factory1), nullptr, (void**)&d2dFactory))) return false;
    if (FAILED(d2dFactory->CreateDevice(dxgi, &d2d))) return false;
    if (FAILED(DCompositionCreateDevice(dxgi, __uuidof(IDCompositionDevice), (void**)&dcomp))) return false;
    D2D1_STROKE_STYLE_PROPERTIES caps = D2D1::StrokeStyleProperties(D2D1_CAP_STYLE_SQUARE, D2D1_CAP_STYLE_SQUARE);
    if (FAILED(d2dFactory->CreateStrokeStyle(caps, nullptr, 0, &square))) return false;
    return SUCCEEDED(d2d->CreateDeviceContext(D2D1_DEVICE_CONTEXT_OPTIONS_NONE, &util));
}

static void releaseSurface(Surface& s)
{
    if (s.ctx) s.ctx->SetTarget(nullptr);
    drop(s.glow); drop(s.brush); drop(s.back); drop(s.ctx); drop(s.visual); drop(s.target); drop(s.chain);
    if (s.hwnd) DestroyWindow(s.hwnd);
}

static UINT dpiOf(HWND hwnd)
{
    typedef UINT (WINAPI *Get)(HWND);
    static Get get = (Get)(void*)GetProcAddress(GetModuleHandleW(L"user32.dll"), "GetDpiForWindow");
    UINT dpi = get ? get(hwnd) : 96;
    return dpi ? dpi : 96;
}

static bool makeTarget(Surface& s)
{
    IDXGISurface* surface = nullptr;
    if (FAILED(s.chain->GetBuffer(0, __uuidof(IDXGISurface), (void**)&surface))) return false;
    float dpi = (float)dpiOf(s.hwnd);
    D2D1_BITMAP_PROPERTIES1 props = D2D1::BitmapProperties1(D2D1_BITMAP_OPTIONS_TARGET | D2D1_BITMAP_OPTIONS_CANNOT_DRAW,
        D2D1::PixelFormat(DXGI_FORMAT_B8G8R8A8_UNORM, D2D1_ALPHA_MODE_PREMULTIPLIED), dpi, dpi);
    HRESULT hr = s.ctx->CreateBitmapFromDxgiSurface(surface, &props, &s.back);
    surface->Release();
    if (FAILED(hr)) return false;
    s.ctx->SetTarget(s.back);
    s.ctx->SetDpi(dpi, dpi);   // draw in the same logical units Java uses on scaled displays
    return true;
}

static HWND openSurface(int x, int y, int w, int h)
{
    if (w <= 0 || h <= 0) return nullptr;
    Surface s;
    s.w = w; s.h = h;
    s.hwnd = CreateWindowExW(WS_EX_NOREDIRECTIONBITMAP | WS_EX_LAYERED | WS_EX_TRANSPARENT | WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE,
        L"KoaiboGpuWeather", L"", WS_POPUP, x, y, w, h, nullptr, nullptr, module, nullptr);
    if (!s.hwnd) return nullptr;
    SetLayeredWindowAttributes(s.hwnd, 0, 255, LWA_ALPHA);
    // Keep the effects out of screen capture. Ambient lighting reads the desktop; if it saw these full-screen animations it
    // would recompute every frame, and it would tint itself with the weather. (Windows 10 2004 or later; ignored otherwise.)
    typedef BOOL (WINAPI *Affinity)(HWND, DWORD);
    static Affinity affinity = (Affinity)(void*)GetProcAddress(GetModuleHandleW(L"user32.dll"), "SetWindowDisplayAffinity");
    if (affinity) affinity(s.hwnd, 0x11);   // WDA_EXCLUDEFROMCAPTURE
    DXGI_SWAP_CHAIN_DESC1 desc = {};
    desc.Width = w; desc.Height = h;
    desc.Format = DXGI_FORMAT_B8G8R8A8_UNORM;
    desc.SampleDesc.Count = 1;
    desc.BufferUsage = DXGI_USAGE_RENDER_TARGET_OUTPUT;
    desc.BufferCount = 2;
    desc.SwapEffect = DXGI_SWAP_EFFECT_FLIP_SEQUENTIAL;
    desc.AlphaMode = DXGI_ALPHA_MODE_PREMULTIPLIED;
    bool ok = SUCCEEDED(factory->CreateSwapChainForComposition(d3d, &desc, nullptr, &s.chain))
        && SUCCEEDED(d2d->CreateDeviceContext(D2D1_DEVICE_CONTEXT_OPTIONS_NONE, &s.ctx))
        && SUCCEEDED(s.ctx->CreateSolidColorBrush(D2D1::ColorF(0, 0, 0, 1), &s.brush))
        && makeTarget(s)
        && SUCCEEDED(dcomp->CreateTargetForHwnd(s.hwnd, TRUE, &s.target))
        && SUCCEEDED(dcomp->CreateVisual(&s.visual))
        && SUCCEEDED(s.visual->SetContent(s.chain))
        && SUCCEEDED(s.target->SetRoot(s.visual))
        && SUCCEEDED(dcomp->Commit());
    if (!ok) { releaseSurface(s); return nullptr; }
    surfaces[s.hwnd] = s;
    return s.hwnd;
}

static bool moveSurface(Surface& s, int x, int y, int w, int h)
{
    if (w <= 0 || h <= 0) return false;
    SetWindowPos(s.hwnd, nullptr, x, y, w, h, SWP_NOZORDER | SWP_NOACTIVATE | SWP_NOOWNERZORDER);
    s.ctx->SetTarget(nullptr);
    drop(s.back);
    if ((w != s.w || h != s.h) && FAILED(s.chain->ResizeBuffers(0, w, h, DXGI_FORMAT_UNKNOWN, 0))) return false;
    s.w = w; s.h = h;
    s.havePrev = false;
    return makeTarget(s);   // also picks up a changed DPI
}

// The area a primitive can touch, in back-buffer pixels (logical units times scale, a little extra for antialiasing).
static void cover(std::vector<RECT>& out, const Surface& s, float scale, float l, float t, float r, float b, bool particle = false)
{
    // Particle bounds already include their stroke and antialiasing. Round out
    // to shared scanlines before clipping to reduce DXGI region complexity.
    LONG pad = particle ? 0 : 2;
    RECT box = { (LONG)floorf(l * scale) - pad, (LONG)floorf(t * scale) - pad, (LONG)ceilf(r * scale) + pad, (LONG)ceilf(b * scale) + pad };
    if (particle)
    {
        box.top &= ~7L;
        box.bottom = (box.bottom + 7L) & ~7L;
    }
    box.left = std::max<LONG>(0, box.left); box.top = std::max<LONG>(0, box.top);
    box.right = std::min<LONG>(s.w, box.right); box.bottom = std::min<LONG>(s.h, box.bottom);
    if (box.right > box.left && box.bottom > box.top) out.push_back(box);
}

// Presents the frame. When only part of the window changed since the last presented frame, Windows is told which parts
// (old and new positions of every moving thing), so it recomposites those instead of the whole window. `full` forces a
// complete update (first frame, new settings, anything that is not a set of small pieces).
static bool present(Surface& s, std::vector<RECT>& cur, bool full)
{
    bool partial = dirtyRects && !full && s.havePrev && s.prev.size() + cur.size() <= 1000;
    HRESULT hr;
    if (partial)
    {
        // The two vectors alternate roles. Append the old damage in spare capacity,
        // then retain only this frame's bounds for the next presentation.
        size_t count = cur.size();
        cur.insert(cur.end(), s.prev.begin(), s.prev.end());
        if (cur.empty()) return true;
        DXGI_PRESENT_PARAMETERS params = {};
        params.DirtyRectsCount = (UINT)cur.size();
        params.pDirtyRects = cur.data();
        RECT glowBounds;
        if (s.lastVisual == 4 && cur.size() == 2)
        {
            // The concentric glows overlap. Submit one enclosing rectangle.
            UnionRect(&glowBounds, &cur[0], &cur[1]);
            params.DirtyRectsCount = 1;
            params.pDirtyRects = &glowBounds;
        }
        hr = s.chain->Present1(0, 0, &params);
        cur.resize(count);
    }
    else hr = s.chain->Present(0, 0);
    if (FAILED(hr)) return false;
    s.prev.swap(cur);
    s.havePrev = true;
    return true;
}

// The same pseudo random numbers as FieldPainter.unit.
static double unit(int index, int salt)
{
    uint64_t h = ((uint64_t)(int64_t)index * 0x9E3779B97F4A7C15ULL) ^ ((uint64_t)(int64_t)salt * 0xC2B2AE3D27D4EB4FULL);
    h ^= h >> 29; h *= 0xBF58476D1CE4E5B9ULL; h ^= h >> 32;
    return (double)(h & 0xFFFFFFULL) / (double)0x1000000;
}

static D2D1_COLOR_F rgba(int r, int g, int b, int a) { return D2D1::ColorF(r / 255.f, g / 255.f, b / 255.f, a / 255.f); }

// visual: 1 rain, 2 snow, 3 sand, 4 sun, anything else only the wash.
static bool drawSurface(Surface& s, const Command& c)
{
    float dpi = (float)dpiOf(s.hwnd);
    int width = std::max(1, (int)(s.w * 96 / dpi)), height = std::max(1, (int)(s.h * 96 / dpi));
    int r = (c.color >> 16) & 255, g = (c.color >> 8) & 255, b = c.color & 255;
    double t = c.seconds;
    ID2D1DeviceContext* ctx = s.ctx;
    ID2D1SolidColorBrush* brush = s.brush;
    float scale = dpi / 96.f;
    auto& cur = s.current;
    cur.clear();
    bool full = c.visual < 1 || c.visual > 4 || c.visual != s.lastVisual || c.color != s.lastColor
        || c.tint != s.lastTint || c.wash != s.lastWash;
    if (c.color != s.lastColor || c.visual != 4) drop(s.glow);
    s.lastVisual = c.visual; s.lastColor = c.color; s.lastTint = c.tint; s.lastWash = c.wash;
    ctx->BeginDraw();
    float radius = 0;
    D2D1_POINT_2F centre = {};
    bool clipped = false;
    if (c.visual == 4)
    {
        radius = (float)(std::min(width, height) * 0.55 * (0.85 + 0.15 * sin(t)));
        centre = D2D1::Point2F(width * 0.88f, height * 0.08f);
        cover(cur, s, scale, centre.x - radius, centre.y - radius, centre.x + radius, centre.y + radius);
        // A shrinking pulse must erase the old rim. Match the clear and wash
        // to the exact pixel bounds sent to DXGI, including the antialias margin.
        if (dirtyRects && !full && s.havePrev && s.prev.size() == 1 && cur.size() == 1)
        {
            RECT area;
            UnionRect(&area, &cur[0], &s.prev[0]);
            ctx->PushAxisAlignedClip(D2D1::RectF(area.left / scale, area.top / scale,
                area.right / scale, area.bottom / scale), D2D1_ANTIALIAS_MODE_ALIASED);
            clipped = true;
        }
    }
    ctx->Clear(D2D1::ColorF(0, 0, 0, 0));
    ctx->SetAntialiasMode(D2D1_ANTIALIAS_MODE_PER_PRIMITIVE);
    if (c.visual == 1)
    {
        brush->SetColor(rgba(r, g, b, 150));
        for (int i = 0; i < 260; i++)
        {
            double speed = 700 + 500 * unit(i, 1);
            int x = (int)(fmod(unit(i, 2) * (width + 200) + t * 120, width + 200) - 100);
            int y = (int)fmod(unit(i, 3) * height + t * speed, height);
            ctx->DrawLine(D2D1::Point2F(x + .5f, y + .5f), D2D1::Point2F(x - 4.5f, y + 18.5f), brush, 1.5f, square);
            cover(cur, s, scale, x - 6.5f, y - 1.5f, x + 2.5f, y + 20.5f, true);
        }
    }
    else if (c.visual == 2)
    {
        brush->SetColor(rgba(r, g, b, 200));
        for (int i = 0; i < 160; i++)
        {
            double speed = 50 + 80 * unit(i, 1);
            int x = (int)fmod(unit(i, 2) * width + 25 * sin(t + i), width);
            int y = (int)fmod(unit(i, 3) * height + t * speed, height);
            float radius = (3 + (int)(4 * unit(i, 4))) / 2.f;
            ctx->FillEllipse(D2D1::Ellipse(D2D1::Point2F(x + radius, y + radius), radius, radius), brush);
            cover(cur, s, scale, x - 1.f, y - 1.f, x + 2 * radius + 1.f, y + 2 * radius + 1.f, true);
        }
    }
    else if (c.visual == 3)
    {
        brush->SetColor(rgba(std::max(0, r - 30), std::max(0, g - 40), b, 170));
        ctx->SetAntialiasMode(D2D1_ANTIALIAS_MODE_ALIASED);
        for (int i = 0; i < 320; i++)
        {
            int x = (int)fmod(unit(i, 2) * width + t * (400 + 300 * unit(i, 1)), width);
            int y = (int)(unit(i, 3) * height + 10 * sin(t * 3 + i));
            ctx->FillRectangle(D2D1::RectF((float)x, (float)y, x + 4.f, y + 2.f), brush);
            cover(cur, s, scale, (float)x - 1, (float)y - 1, x + 5.f, y + 3.f, true);
        }
    }
    else if (c.visual == 4)
    {
        if (!s.glow)
        {
            D2D1_GRADIENT_STOP stops[2] = { { 0.f, rgba(r, g, b, 150) }, { 1.f, rgba(r, g, b, 0) } };
            ID2D1GradientStopCollection* ramp = nullptr;
            if (SUCCEEDED(ctx->CreateGradientStopCollection(stops, 2, D2D1_GAMMA_2_2, D2D1_EXTEND_MODE_CLAMP, &ramp)))
                ctx->CreateRadialGradientBrush(D2D1::RadialGradientBrushProperties(centre, D2D1::Point2F(0, 0), radius, radius), ramp, &s.glow);
            drop(ramp);
        }
        if (s.glow)
        {
            s.glow->SetCenter(centre);
            s.glow->SetRadiusX(radius);
            s.glow->SetRadiusY(radius);
            ctx->FillEllipse(D2D1::Ellipse(centre, radius, radius), s.glow);
        }
    }
    if (c.wash > 0)
    {
        brush->SetColor(rgba((c.tint >> 16) & 255, (c.tint >> 8) & 255, c.tint & 255, std::min(255, c.wash * 255 / 100)));
        ctx->FillRectangle(D2D1::RectF(0, 0, width + 1.f, height + 1.f), brush);
    }
    if (clipped) ctx->PopAxisAlignedClip();
    HRESULT hr = ctx->EndDraw();
    if (FAILED(hr) || !present(s, cur, full)) return false;
    if (!IsWindowVisible(s.hwnd)) ShowWindow(s.hwnd, SW_SHOWNOACTIVATE);
    return true;
}

// A sprite sheet (premultiplied BGRA, w x h) kept on the GPU under a number chosen by the caller.
static bool uploadSprite(int id, int w, int h, const int* pixels)
{
    if (w <= 0 || h <= 0 || !pixels) return false;
    auto old = sprites.find(id);
    if (old != sprites.end()) { drop(old->second); sprites.erase(old); }
    D2D1_BITMAP_PROPERTIES1 props = D2D1::BitmapProperties1(D2D1_BITMAP_OPTIONS_NONE,
        D2D1::PixelFormat(DXGI_FORMAT_B8G8R8A8_UNORM, D2D1_ALPHA_MODE_PREMULTIPLIED), 96.f, 96.f);
    ID2D1Bitmap1* bitmap = nullptr;
    if (FAILED(util->CreateBitmap(D2D1::SizeU(w, h), pixels, w * 4, &props, &bitmap))) return false;
    sprites[id] = bitmap;
    return true;
}

// Draws a list of operations, 11 floats each: { code, a1 .. a10 }.
//   1 fill   x, y, w, h, r, g, b, alpha (0..1)
//   2 sprite id, frame, frames, x, y, scaleX, scaleY, shear, alpha, bottom (1: bottom centre at x,y; 0: centre)
// Same transform order as Java: translate, shear, scale.
static bool paintSurface(Surface& s, const Command& c)
{
    ID2D1DeviceContext* ctx = s.ctx;
    ID2D1SolidColorBrush* brush = s.brush;
    float scale = (float)dpiOf(s.hwnd) / 96.f;
    auto& cur = s.current;
    cur.clear();
    bool full = false;
    ctx->BeginDraw();
    ctx->Clear(D2D1::ColorF(0, 0, 0, 0));
    ctx->SetAntialiasMode(D2D1_ANTIALIAS_MODE_PER_PRIMITIVE);
    for (int i = 0; i < c.count; i++)
    {
        const float* o = c.ops + 11 * i;
        if (o[0] == 1)
        {
            brush->SetColor(D2D1::ColorF(o[5] / 255.f, o[6] / 255.f, o[7] / 255.f, o[8]));
            ctx->FillRectangle(D2D1::RectF(o[1], o[2], o[1] + o[3], o[2] + o[4]), brush);
            full = true;
        }
        else if (o[0] == 2)
        {
            auto found = sprites.find((int)o[1]);
            if (found == sprites.end()) continue;
            ID2D1Bitmap1* sheet = found->second;
            float frames = std::max(1.f, o[3]);
            float sheetW = (float)sheet->GetPixelSize().width, sheetH = (float)sheet->GetPixelSize().height;
            float fw = floorf(sheetW / frames), left = o[2] * fw;
            float top = o[10] != 0 ? -sheetH : -sheetH / 2;
            D2D1_MATRIX_3X2_F m = D2D1::Matrix3x2F(o[6], 0.f, o[8] * o[7], o[7], o[4], o[5]);
            ctx->SetTransform(m);
            ctx->DrawBitmap(sheet, D2D1::RectF(-fw / 2, top, fw / 2, top + sheetH), o[9],
                D2D1_INTERPOLATION_MODE_LINEAR, D2D1::RectF(left, 0, left + fw, sheetH));
            ctx->SetTransform(D2D1::Matrix3x2F::Identity());
            // Bounding box of the transformed sprite rectangle.
            float lx[2] = { -fw / 2, fw / 2 }, ly[2] = { top, top + sheetH };
            float minX = 1e9f, minY = 1e9f, maxX = -1e9f, maxY = -1e9f;
            for (int a = 0; a < 2; a++)
                for (int b2 = 0; b2 < 2; b2++)
                {
                    float px = lx[a] * m.m11 + ly[b2] * m.m21 + m.dx, py = lx[a] * m.m12 + ly[b2] * m.m22 + m.dy;
                    minX = std::min(minX, px); maxX = std::max(maxX, px); minY = std::min(minY, py); maxY = std::max(maxY, py);
                }
            cover(cur, s, scale, minX, minY, maxX, maxY);
        }
    }
    HRESULT hr = ctx->EndDraw();
    if (FAILED(hr) || !present(s, cur, full)) return false;
    if (!IsWindowVisible(s.hwnd)) ShowWindow(s.hwnd, SW_SHOWNOACTIVATE);
    return true;
}

struct Monitors { int* rects; int max, count; };

static BOOL CALLBACK eachMonitor(HMONITOR monitor, HDC, LPRECT, LPARAM data)
{
    Monitors* m = (Monitors*)data;
    MONITORINFO info = { sizeof(info) };
    if (m->count < m->max && GetMonitorInfoW(monitor, &info))
    {
        RECT a = info.rcWork, whole = info.rcMonitor;
        int w = a.right - a.left, h = a.bottom - a.top;
        // Never the size of the whole monitor: Windows would treat that as a fullscreen application.
        if (w >= whole.right - whole.left) w--;
        if (h >= whole.bottom - whole.top) h--;
        int* out = m->rects + 4 * m->count++;
        out[0] = a.left; out[1] = a.top; out[2] = w; out[3] = h;
    }
    return TRUE;
}

static LRESULT run(Command& c)
{
    if (c.op == MONITORS)
    {
        Monitors m = { c.rects, c.max, 0 };
        EnumDisplayMonitors(nullptr, nullptr, eachMonitor, (LPARAM)&m);
        return m.count;
    }
    if (c.op == OPEN) return (LRESULT)openSurface(c.x, c.y, c.w, c.h);
    if (c.op == STOP) { PostQuitMessage(0); return 1; }
    if (c.op == SPRITE) return uploadSprite(c.x, c.w, c.h, c.pixels);
    auto found = surfaces.find(c.hwnd);
    if (found == surfaces.end()) return 0;
    if (c.op == MOVE) return moveSurface(found->second, c.x, c.y, c.w, c.h);
    if (c.op == DRAW) return drawSurface(found->second, c);
    if (c.op == PAINT) return paintSurface(found->second, c);
    releaseSurface(found->second);
    surfaces.erase(found);
    return 1;
}

static LRESULT CALLBACK procedure(HWND hwnd, UINT message, WPARAM wp, LPARAM lp)
{
    if (message == WM_APP) return run(*(Command*)lp);
    if (message == WM_NCHITTEST) return HTTRANSPARENT;
    if (message == WM_MOUSEACTIVATE) return MA_NOACTIVATE;
    return DefWindowProcW(hwnd, message, wp, lp);
}

static DWORD WINAPI renderThread(void*)
{
    // Work in physical pixels on every monitor.
    typedef HANDLE (WINAPI *Aware)(HANDLE);
    Aware aware = (Aware)(void*)GetProcAddress(GetModuleHandleW(L"user32.dll"), "SetThreadDpiAwarenessContext");
    if (aware) aware((HANDLE)-4);
    WNDCLASSW type = {};
    type.lpfnWndProc = procedure;
    type.hInstance = module;
    type.lpszClassName = L"KoaiboGpuWeather";
    RegisterClassW(&type);
    if (createDevices())
        control = CreateWindowExW(0, type.lpszClassName, L"", 0, 0, 0, 0, 0, HWND_MESSAGE, nullptr, module, nullptr);
    bool started = control != nullptr;
    SetEvent(ready);
    MSG msg;
    while (started && GetMessageW(&msg, nullptr, 0, 0) > 0) DispatchMessageW(&msg);
    for (auto& entry : surfaces) releaseSurface(entry.second);
    surfaces.clear();
    for (auto& entry : sprites) drop(entry.second);
    sprites.clear();
    if (control) { DestroyWindow(control); control = nullptr; }
    drop(square); drop(util); drop(dcomp); drop(d2d); drop(d2dFactory); drop(factory); drop(dxgi); drop(d3d);
    UnregisterClassW(type.lpszClassName, module);
    return 0;
}

static LRESULT call(Command& c) { return control ? SendMessageW(control, WM_APP, 0, (LPARAM)&c) : 0; }

API int kw_stop()
{
    if (!thread) return 1;
    Command c = { STOP };
    call(c);
    WaitForSingleObject(thread, 3000);
    CloseHandle(thread);
    thread = nullptr;
    return 1;
}

API int kw_start()
{
    if (control) return 1;
    kw_stop();
    ready = CreateEventW(nullptr, TRUE, FALSE, nullptr);
    thread = CreateThread(nullptr, 0, renderThread, nullptr, 0, nullptr);
    if (thread) WaitForSingleObject(ready, 10000);
    CloseHandle(ready);
    return control != nullptr;
}

API int kw_monitors(int* rects, int max) { Command c = { MONITORS }; c.rects = rects; c.max = max; return (int)call(c); }
API void* kw_open(int x, int y, int w, int h) { Command c = { OPEN, nullptr, x, y, w, h }; return (void*)call(c); }
API int kw_move(void* hwnd, int x, int y, int w, int h) { Command c = { MOVE, (HWND)hwnd, x, y, w, h }; return (int)call(c); }
API int kw_draw(void* hwnd, int visual, int color, int tint, int wash, double seconds)
{
    Command c = { DRAW, (HWND)hwnd, 0, 0, 0, 0, visual, color, tint, wash, seconds };
    return (int)call(c);
}
API int kw_sprite(int id, int w, int h, int* pixels) { Command c = { SPRITE, nullptr, id, 0, w, h }; c.pixels = pixels; return (int)call(c); }
API int kw_paint(void* hwnd, float* ops, int count) { Command c = { PAINT, (HWND)hwnd }; c.ops = ops; c.count = count; return (int)call(c); }
API void kw_dirty(int on) { dirtyRects = on != 0; }
API void kw_close(void* hwnd) { Command c = { CLOSE, (HWND)hwnd }; call(c); }

BOOL WINAPI DllMain(HINSTANCE instance, DWORD reason, LPVOID)
{
    if (reason == DLL_PROCESS_ATTACH) module = instance;
    return TRUE;
}
