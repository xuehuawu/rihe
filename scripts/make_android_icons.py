# 生成安卓图标：自适应图标（背景+前景）、旧式图标、圆形图标、通知小图标、启动页图标
# 用法：python scripts/make_android_icons.py   （在 app 目录下运行，需要 Pillow）
import os
from PIL import Image, ImageDraw, ImageFilter

RES = os.path.join('android', 'app', 'src', 'main', 'res')
S = 1024
TOP, BOT = (255, 236, 222), (248, 196, 178)


def gradient():
    img = Image.new('RGBA', (S, S))
    d = ImageDraw.Draw(img)
    for y in range(S):
        t = y / (S - 1)
        d.line([(0, y), (S, y)], fill=tuple(int(TOP[i] + (BOT[i] - TOP[i]) * t) for i in range(3)) + (255,))
    return img


def art(k, mono=False):
    """太阳和云，k 为相对画布的缩放；mono=True 时画成纯白剪影（通知图标用）"""
    layer = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    ld = ImageDraw.Draw(layer)
    c = S / 2

    def P(x, y):
        return (c + (x - c) * k, c + (y - c) * k)

    def circle(cx, cy, r, fill):
        x, y = P(cx, cy)
        ld.ellipse([x - r * k, y - r * k, x + r * k, y + r * k], fill=fill)

    W = (255, 255, 255, 255)
    if mono:
        circle(600, 400, 150, W)
    else:
        circle(600, 400, 210, (255, 214, 160, 150))
        circle(600, 400, 150, (246, 162, 120, 255))
    cloud = (255, 255, 255, 245)
    if mono:  # 剪影里云和太阳之间留一道缝，轮廓才看得清
        gap = Image.new('L', (S, S), 0)
        gd = ImageDraw.Draw(gap)
        for cx, cy, r in [(420, 600, 120), (560, 540, 150), (700, 610, 105)]:
            x, y = P(cx, cy); rr = (r + 34) * k
            gd.ellipse([x - rr, y - rr, x + rr, y + rr], fill=255)
        layer.putalpha(Image.composite(Image.new('L', (S, S), 0), layer.split()[3], gap))
        ld = ImageDraw.Draw(layer)
    for cx, cy, r in [(420, 600, 120), (560, 540, 150), (700, 610, 105)]:
        x, y = P(cx, cy)
        ld.ellipse([x - r * k, y - r * k, x + r * k, y + r * k], fill=W if mono else cloud)
    x0, y0 = P(300, 600)
    x1, y1 = P(800, 715)
    ld.rounded_rectangle([x0, y0, x1, y1], radius=57 * k, fill=W if mono else cloud)
    if mono:
        return layer
    shadow = layer.split()[3].filter(ImageFilter.GaussianBlur(18 * k))
    sh = Image.new('RGBA', (S, S), (200, 120, 100, 0))
    sh.putalpha(shadow.point(lambda a: int(a * 0.18)))
    out = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    out.alpha_composite(sh, (0, int(14 * k)))
    out.alpha_composite(layer)
    return out


def masked(img, shape):
    m = Image.new('L', (S, S), 0)
    d = ImageDraw.Draw(m)
    if shape == 'circle':
        d.ellipse([0, 0, S - 1, S - 1], fill=255)
    else:
        d.rounded_rectangle([0, 0, S - 1, S - 1], radius=int(S * 0.22), fill=255)
    out = img.copy()
    out.putalpha(m)
    return out


def save(img, folder, name, px):
    path = os.path.join(RES, folder)
    os.makedirs(path, exist_ok=True)
    img.resize((px, px), Image.LANCZOS).save(os.path.join(path, name))


DPI = {'mdpi': 1, 'hdpi': 1.5, 'xhdpi': 2, 'xxhdpi': 3, 'xxxhdpi': 4}
bg = gradient()
fg = art(0.95)                      # 前景内容落在自适应图标的安全区内
full = bg.copy()
full.alpha_composite(art(1.0))
mono = art(1.25, mono=True)         # 通知栏小图标：白色剪影

for dpi, f in DPI.items():
    save(bg, f'mipmap-{dpi}', 'ic_launcher_background.png', int(108 * f))
    save(fg, f'mipmap-{dpi}', 'ic_launcher_foreground.png', int(108 * f))
    save(masked(full, 'square'), f'mipmap-{dpi}', 'ic_launcher.png', int(48 * f))
    save(masked(full, 'circle'), f'mipmap-{dpi}', 'ic_launcher_round.png', int(48 * f))
    save(mono, f'drawable-{dpi}', 'ic_stat_rihe.png', int(24 * f))

# 启动页中间的图标（圆角方块）
save(masked(full, 'square'), 'drawable-xxhdpi', 'splash_icon.png', 288)
print('android icons ok')
