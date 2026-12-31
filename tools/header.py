"""Makes art/header.png from the Java mod's header."""
import sys
from fontTools.ttLib import TTFont
from PIL import Image, ImageDraw, ImageFont
src, woff, out = sys.argv[1:4]
f = TTFont(woff); f.flavor = None; f.save("/tmp/font/p.ttf")
im = Image.open(src).convert("RGB"); d = ImageDraw.Draw(im)
font = ImageFont.truetype("/tmp/font/p.ttf", 20)
# erase the loader line, then put the background grid (every 24 px) back
for y in range(230, 262):
    im.paste(im.crop((1064, y, 1065, y + 1)).resize((664, 1)), (396, y))
d.fontmode = "1"
d.text((403, 239), "for Minecraft Bedrock", font=font, fill=(4, 20, 12))
d.text((400, 236), "for Minecraft Bedrock", font=font, fill=(125, 232, 163))
im.save(out)
