"""生成 JsEasyCount 启动图标：琥珀底色 + 自绘「计数刻痕」标记。

标记由三根竖线与一根斜线组成，含义是「数数 / 记账」本身，纯几何绘制，
不依赖任何外部素材，因此换底色或调整笔宽只需改这里的常量。

minSdk 26（Android 8.0）起所有机型都支持自适应图标，因此只产出
res/mipmap-anydpi 的 XML 所引用的前景/单色位图，不再生成旧版整块 PNG。

用法：python tools/icon/make_icons.py
"""
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "app" / "src" / "main" / "res"

AMBER = (248, 201, 28, 255)       # 品牌色 #F8C91C
INK = (38, 40, 41, 255)           # 标记色 #262829
CLEAR = (0, 0, 0, 0)

MARK_CANVAS = 2048                # 标记绘制画布，下采样后边缘更干净
FG_RATIO = 0.58                   # 标记占自适应图标 108dp 画布比例（留在安全区内）
DPI_SCALE = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}

# 以下数值以画布边长的百分之一为单位。三根粗竖线 + 一根斜线，
# 笔画少而粗是为了小尺寸下不糊成一团（对比过四根细线的版本）。
BARS = 3                          # 竖线根数
STROKE = 12.0                     # 笔画宽度
GAP = 6.6                         # 竖线间距
BAR_H = 60.0                      # 竖线高度
OVERHANG = 1.0                    # 斜线两端出头，按笔宽的倍数


def draw_mark() -> Image.Image:
    """三竖一斜的计数刻痕，居中绘制后按实际墨迹裁边。"""
    size = MARK_CANVAS
    canvas = Image.new("RGBA", (size, size), CLEAR)
    draw = ImageDraw.Draw(canvas)

    u = size / 100.0
    w = STROKE * u
    gap = GAP * u
    bar_h = BAR_H * u
    total_w = BARS * w + (BARS - 1) * gap
    left = (size - total_w) / 2
    top = (size - bar_h) / 2
    r = w / 2

    for i in range(BARS):
        x = left + i * (w + gap) + r
        draw.line([(x, top), (x, top + bar_h)], fill=INK, width=round(w))
        draw.ellipse([x - r, top - r, x + r, top + r], fill=INK)
        draw.ellipse([x - r, top + bar_h - r, x + r, top + bar_h + r], fill=INK)

    over = OVERHANG * w
    x0, y0 = left - over, top + bar_h * 0.85
    x1, y1 = left + total_w + over, top + bar_h * 0.15
    draw.line([(x0, y0), (x1, y1)], fill=INK, width=round(w * 0.94))
    rr = w * 0.47
    for px, py in ((x0, y0), (x1, y1)):
        draw.ellipse([px - rr, py - rr, px + rr, py + rr], fill=INK)

    return canvas.crop(canvas.getchannel("A").getbbox())


def scale_to(mark: Image.Image, target: int) -> Image.Image:
    factor = target / max(mark.size)
    return mark.resize(
        (max(1, round(mark.width * factor)), max(1, round(mark.height * factor))),
        Image.LANCZOS,
    )


def centered(canvas: Image.Image, mark: Image.Image) -> Image.Image:
    canvas.alpha_composite(mark, ((canvas.width - mark.width) // 2,
                                  (canvas.height - mark.height) // 2))
    return canvas


def foreground(px: int) -> Image.Image:
    canvas = Image.new("RGBA", (px, px), CLEAR)
    return centered(canvas, scale_to(draw_mark(), round(px * FG_RATIO)))


def monochrome(px: int) -> Image.Image:
    """主题图标用：只保留标记剪影，颜色交给系统着色。"""
    mark = scale_to(draw_mark(), round(px * FG_RATIO))
    silhouette = Image.new("RGBA", mark.size, (255, 255, 255, 255))
    silhouette.putalpha(mark.getchannel("A"))
    return centered(Image.new("RGBA", (px, px), CLEAR), silhouette)


def main() -> None:
    for dpi, factor in DPI_SCALE.items():
        drawable = RES / f"drawable-{dpi}"
        drawable.mkdir(parents=True, exist_ok=True)
        px = round(108 * factor)
        foreground(px).save(drawable / "ic_launcher_foreground.png")
        monochrome(px).save(drawable / "ic_launcher_monochrome.png")
    print("图标已生成")


if __name__ == "__main__":
    main()
