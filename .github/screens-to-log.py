"""Prints small versions of the test screenshots into the job log, as base64 JPEG sheets."""
import base64, glob, io, os
from PIL import Image
files = sorted(glob.glob("out/screens/**/*.png", recursive=True))
for n in range(0, len(files), 5):
    part = [Image.open(f).convert("RGB") for f in files[n:n + 5]]
    part = [i.resize((360, i.height * 360 // i.width), Image.LANCZOS) for i in part]
    sheet = Image.new("RGB", (len(part) * 370, max(i.height for i in part)), "#777")
    for k, i in enumerate(part):
        sheet.paste(i, (k * 370, 0))
    b = io.BytesIO(); sheet.save(b, "JPEG", quality=72)
    print(f"SHEET {n // 5} " + ",".join(os.path.basename(f)[:-4] for f in files[n:n + 5]))
    text = base64.b64encode(b.getvalue()).decode()
    for k in range(0, len(text), 2000):
        print("B64 " + text[k:k + 2000])
