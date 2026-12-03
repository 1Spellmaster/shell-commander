"""Значок Shell: синій квадрат із двома панелями файлового менеджера."""
import sys
from PIL import Image, ImageDraw

out = sys.argv[1]
S = 1024
img = Image.new('RGBA', (S, S), (0, 0, 0, 0))
d = ImageDraw.Draw(img)
d.rounded_rectangle((40, 40, S - 40, S - 40), radius=190, fill=(43, 87, 151, 255))
# дві панелі
panel_top, panel_bottom = 250, 810
for x0, x1, active in ((150, 492, True), (532, 874, False)):
    d.rounded_rectangle((x0, panel_top, x1, panel_bottom), radius=40,
                        fill=(255, 255, 255, 255) if active else (225, 234, 247, 255))
    d.rectangle((x0, panel_top, x1, panel_top + 70), fill=(255, 196, 61, 255) if active else (160, 184, 220, 255))
    d.rounded_rectangle((x0, panel_top, x1, panel_top + 90), radius=40, outline=None)
    for i, y in enumerate(range(panel_top + 130, panel_bottom - 40, 95)):
        width = (x1 - x0 - 90) * (1.0 if i % 2 == 0 else 0.7)
        d.rounded_rectangle((x0 + 45, y, x0 + 45 + width, y + 42), radius=21,
                            fill=(43, 87, 151, 255) if active else (120, 146, 190, 255))
# рядок команд
d.rounded_rectangle((150, 850, 874, 920), radius=35, fill=(255, 255, 255, 230))
d.rounded_rectangle((185, 870, 330, 900), radius=15, fill=(43, 87, 151, 255))

sizes = [(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)]
img.resize((256, 256), Image.LANCZOS).save(out, format='ICO', sizes=sizes)
img.resize((256, 256), Image.LANCZOS).save(out.replace('.ico', '.png'))
print('ok')
