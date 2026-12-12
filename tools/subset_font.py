"""Builds app/src/main/res/font/noto_serif_jp.ttf: Noto Serif JP (SIL OFL 1.1, google/fonts ofl/notoserifjp)
cut to JIS X 0208 + kana/punctuation and to weights 500-700, so the APK carries it at ~6 MB instead of 13.

    pip install fonttools
    curl -L -o NotoSerifJP.ttf 'https://raw.githubusercontent.com/google/fonts/main/ofl/notoserifjp/NotoSerifJP%5Bwght%5D.ttf'
    python3 tools/subset_font.py NotoSerifJP.ttf app/src/main/res/font/noto_serif_jp.ttf

Characters outside the subset fall back to the system font.
"""
import sys
from fontTools.ttLib import TTFont
from fontTools import subset
from fontTools.varLib import instancer
chars=set(chr(c) for c in range(0x20,0x7f))
for hi in range(0xa1,0xff):
    for lo in range(0xa1,0xff):
        try: chars.add(bytes([hi,lo]).decode('euc_jp'))
        except UnicodeDecodeError: pass
chars |= set(chr(c) for c in range(0x3000,0x3100))|set(chr(c) for c in range(0xff00,0xffef))|set('々〆ヶ①②③④⑤⑥⑦⑧⑨⓪')
f=TTFont(sys.argv[1])
opt=subset.Options(); opt.layout_features=['*']; opt.name_IDs=['*']; opt.notdef_outline=True
s=subset.Subsetter(opt); s.populate(text=''.join(chars)); s.subset(f)
f=instancer.instantiateVariableFont(f,{'wght':(500,700)}); f.save(sys.argv[2]); print(len(chars))
