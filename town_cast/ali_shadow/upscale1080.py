"""Upscale joined frames to 1080x1920 (Lanczos + light sharpening)."""
import glob
from concurrent.futures import ThreadPoolExecutor
from PIL import Image, ImageFilter


def one(p):
    im = Image.open(p).convert("RGB")
    if im.size != (1080, 1920):
        im.resize((1080, 1920), Image.LANCZOS).filter(ImageFilter.UnsharpMask(1.6, 55, 2)).save(p, compress_level=1)


def run(d):
    with ThreadPoolExecutor(3) as ex:
        list(ex.map(one, glob.glob(d + "/*.png")))
