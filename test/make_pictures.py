import struct
import sys
from PIL import Image

folder = sys.argv[1]
picture = Image.effect_noise((900, 700), 60).convert("RGB")
XMP_HEADER = b"http://ns.adobe.com/xap/1.0/\0"


def segment(marker, content):
    return b"\xff" + bytes([marker]) + struct.pack(">H", len(content) + 2) + content


def packet(attributes, padding=500):
    return XMP_HEADER + (
            '<?xpacket begin="\ufeff" id="W5M0MpCehiHzreSzNTczkc9d"?><x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"><rdf:Description rdf:about="" xmlns:dc="http://purl.org/dc/elements/1.1/" dc:format="image/jpeg" ' + attributes + '/></rdf:RDF></x:xmpmeta>' + ' ' * padding + '<?xpacket end="w"?>').encode()


def write(name, content):
    open(f"{folder}/{name}", "wb").write(content)


picture.save(f"{folder}/plain.jpg", quality=90)
base = open(f"{folder}/plain.jpg", "rb").read()
exif = Image.Exif()
exif[271] = "Cam"
exif[274] = 6
picture.save(f"{folder}/exif.jpg", quality=90, exif=exif)

write("xmp.jpg", base[:2] + segment(0xE1, packet("")) + base[2:])
write("rated.jpg", base[:2] + segment(0xE1, packet('xmlns:xmp="http://ns.adobe.com/xap/1.0/" xmp:Rating="3"')) + base[2:])
write("mpf.jpg", base[:2] + segment(0xE1, packet("")) + segment(0xE2, b"MPF\0" + b"x" * 60) + base[2:] + base)
write("trailer.jpg", base + b"MotionPhoto_Data" + b"\0\1\2" * 5000)
write("full.jpg", base[:2] + segment(0xE1, packet('dc:x="' + "y" * (65533 - 2 - len(packet('dc:x=""', 0))) + '"', 0)) + base[2:])
picture.save(f"{folder}/p.png")
