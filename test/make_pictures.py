import struct
import sys
from PIL import Image

d = sys.argv[1];
im = Image.effect_noise((900, 700), 60).convert("RGB")


def seg(m, b): return b"\xff" + bytes([m]) + struct.pack(">H", len(b) + 2) + b


NS = b"http://ns.adobe.com/xap/1.0/\0"


def pk(attr, pad=500): return NS + (
            '<?xpacket begin="\ufeff" id="W5M0MpCehiHzreSzNTczkc9d"?><x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"><rdf:Description rdf:about="" xmlns:dc="http://purl.org/dc/elements/1.1/" dc:format="image/jpeg" ' + attr + '/></rdf:RDF></x:xmpmeta>' + ' ' * pad + '<?xpacket end="w"?>').encode()


im.save(f"{d}/plain.jpg", quality=90);
base = open(f"{d}/plain.jpg", "rb").read()
ex = Image.Exif();
ex[271] = "Cam";
ex[274] = 6;
im.save(f"{d}/exif.jpg", quality=90, exif=ex)


def w(n, b): open(f"{d}/{n}", "wb").write(b)


w("xmp.jpg", base[:2] + seg(0xE1, pk("")) + base[2:])
w("rated.jpg", base[:2] + seg(0xE1, pk('xmlns:xmp="http://ns.adobe.com/xap/1.0/" xmp:Rating="3"')) + base[2:])
w("mpf.jpg", base[:2] + seg(0xE1, pk("")) + seg(0xE2, b"MPF\0" + b"x" * 60) + base[2:] + base)
w("trailer.jpg", base + b"MotionPhoto_Data" + b"\0\1\2" * 5000)
w("full.jpg", base[:2] + seg(0xE1, pk('dc:x="' + "y" * (65533 - 2 - len(pk('dc:x=""', 0))) + '"', 0)) + base[2:])
im.save(f"{d}/p.png")
