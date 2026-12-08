"""Create original, short presentation books. Requires python-docx and reportlab."""
from pathlib import Path
from xml.sax.saxutils import escape
import json
import zipfile
from docx import Document
from docx.shared import Inches, Pt, RGBColor
from reportlab.lib.pagesizes import letter
from reportlab.lib.styles import getSampleStyleSheet
from reportlab.platypus import SimpleDocTemplate, Paragraph, Spacer

OUT = Path(__file__).resolve().parents[1] / "docs" / "demo-stories"
OUT.mkdir(parents=True, exist_ok=True)
BOOKS = [
    ("01-The-Lantern-Library", "txt", "The Lantern Library", [
        ("Chapter One", "Mira found the smallest library in town behind a bakery. Its door was green, its windows were warm, and a paper sign promised one adventure before dinner. Inside, a tiny bookworm sat beside a lantern. He wore round glasses and guarded an empty shelf.\n\nI have room for one good story, he said. Mira chose a book about a sailor who followed the stars. As she read, the lantern grew brighter. Waves seemed to whisper between the shelves. Somewhere beyond the window, a gull called over the quiet street."),
        ("Chapter Two", "When Mira reached the final page, the bookworm placed a golden spine on his shelf. One finished adventure, he announced. Mira asked whether the lantern worked by magic. Only a little, he replied. Mostly it works because somebody takes the time to read.\n\nOutside, the bakery bell rang. Mira bought a warm roll and watched the first evening star appear. Tomorrow she would return for another story. Tonight, a sailor had found his way home, a small shelf had gained a book, and the town seemed wider than before.")]),
    ("02-The-Clockwork-Kite", "docx", "The Clockwork Kite", [
        ("Chapter One", "Leo built a kite from a broken umbrella and the wrapping paper from his birthday. His sister Ada added a tiny brass wheel that clicked whenever the wind changed. They carried it to the hill behind their school, where the grass leaned east and the clouds hurried west.\n\nThe first launch ended in a bush. The second ended beside Leo's shoes. Ada turned the brass wheel one careful notch. Perhaps we should listen before we pull, she said. They waited until the paper stopped trembling and the string began to lift."),
        ("Chapter Two", "This time the kite climbed smoothly above the hill. Its wheel clicked like a friendly clock. Leo wanted to run, but Ada held his sleeve. Let the wind do its part. Together they watched their patched umbrella sail across the blue.\n\nA teacher walking home stopped to admire it. What makes it fly so well? she asked. Leo considered the paper, the wheel, and their muddy first attempts. Practice, he said, and knowing when to wait. They stayed until the shadows lengthened, then brought their little flying machine home, carrying the sky with them.")]),
    ("03-The-Last-Train-Home", "epub", "The Last Train Home", [
        ("Chapter One", "At the mountain station, Noor discovered a small wooden bird beneath her seat. A name was carved under its wing. She showed it to the conductor, who recognized the handwriting. The station carpenter made that for his daughter, he said. She must have dropped it this morning.\n\nTheir train was the last one leaving before the snow. Noor could keep the bird safe until tomorrow, but through the window she saw a girl searching the platform. The signal turned green. Noor stood and called to the conductor before the doors closed."),
        ("Chapter Two", "The conductor raised one hand. The train waited while Noor hurried across the platform. The girl took the wooden bird and smiled so widely that Noor forgot the cold. My father says birds always know the way home, she explained. This one needed a little help.\n\nBack aboard, Noor watched the station disappear behind white trees. Nobody complained about the delay. A stranger offered her a biscuit. The conductor checked his watch and tucked it away. Sometimes, he said, arriving a minute later is exactly how a journey stays on time. Noor kept that thought all the way home.")]),
    ("04-The-Garden-on-the-Roof", "pdf", "The Garden on the Roof", [
        ("Chapter One", "Every morning, Sam climbed six flights of stairs to water a tomato plant on the roof. The city below was busy with buses, bicycles, and people who rarely looked up. His neighbor June brought an old watering can. Another neighbor brought mint. Soon, the empty roof held a row of pots and a crooked wooden bench.\n\nOne hot afternoon, the building's water pump stopped. The plants drooped. Sam counted the water left in his bottle and wondered which plant to save. June sat beside him and opened her notebook."),
        ("Chapter Two", "We should ask for help before we choose what to lose, she said. They knocked on every door. A little water came from each apartment. Someone brought a bucket, someone fixed the pump, and someone carried the heaviest pots into the shade.\n\nBy evening, the leaves had lifted. The neighbors shared the first ripe tomato in thin, bright slices. It was hardly enough for a meal, but everyone agreed it tasted wonderful. Below them, the buses kept moving. Above them, a small garden had taught a tall building how to become a neighborhood.")]),
]

summary = []
for stem, kind, title, chapters in BOOKS:
    paragraphs = [title]
    for heading, text in chapters:
        paragraphs.extend([heading, *text.split("\n\n")])
    text = "\n\n".join(paragraphs) + "\n"
    path = OUT / f"{stem}.{kind}"
    if kind == "txt":
        path.write_text(text, encoding="utf-8")
    elif kind == "docx":
        doc = Document()
        section = doc.sections[0]
        section.page_width, section.page_height = Inches(8.5), Inches(11)
        section.top_margin = section.bottom_margin = Inches(1)
        section.left_margin = section.right_margin = Inches(1)
        for name, size in [("Normal", 12), ("Title", 18), ("Heading 1", 15)]:
            style = doc.styles[name]
            style.font.name, style.font.size = "Times New Roman", Pt(size)
            style.font.color.rgb = RGBColor(0, 0, 0)
        doc.styles["Normal"].paragraph_format.line_spacing = 1.1
        doc.styles["Normal"].paragraph_format.space_after = Pt(6)
        doc.core_properties.author = "EyeQueue demo"
        doc.core_properties.title = title
        doc.add_paragraph(title, "Title")
        for heading, body in chapters:
            doc.add_heading(heading, 1)
            for paragraph in body.split("\n\n"):
                doc.add_paragraph(paragraph)
        doc.save(path)
        assert [p.text for p in Document(path).paragraphs] == paragraphs
    elif kind == "pdf":
        styles = getSampleStyleSheet()
        for name, font, size in [("Normal", "Times-Roman", 12), ("Title", "Times-Bold", 18), ("Heading1", "Times-Bold", 15)]:
            styles[name].fontName, styles[name].fontSize = font, size
            styles[name].leading = size * 1.15
        flow = [Paragraph(escape(title), styles["Title"]), Spacer(1, 10)]
        for heading, body in chapters:
            flow.append(Paragraph(heading, styles["Heading1"]))
            for paragraph in body.split("\n\n"):
                flow.extend([Paragraph(escape(paragraph), styles["Normal"]), Spacer(1, 8)])
        SimpleDocTemplate(str(path), pagesize=letter, rightMargin=72, leftMargin=72, topMargin=72, bottomMargin=72,
                          title=title, author="EyeQueue demo").build(flow)
    else:
        with zipfile.ZipFile(path, "w") as book:
            book.writestr("mimetype", "application/epub+zip", compress_type=zipfile.ZIP_STORED)
            book.writestr("META-INF/container.xml", '<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>')
            book.writestr("OEBPS/content.opf", f'''<?xml version="1.0" encoding="UTF-8"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">urn:eyequeue:demo:{stem}</dc:identifier><dc:title>{title}</dc:title><dc:language>en</dc:language><dc:creator>EyeQueue demo</dc:creator><meta property="dcterms:modified">2026-12-08T00:00:00Z</meta></metadata><manifest><item id="story" href="story.xhtml" media-type="application/xhtml+xml"/><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/></manifest><spine><itemref idref="story"/></spine></package>''')
            body = "".join(f"<p>{escape(p)}</p>" for p in paragraphs)
            book.writestr("OEBPS/story.xhtml", f'<?xml version="1.0" encoding="UTF-8"?><html xmlns="http://www.w3.org/1999/xhtml"><head><title>{title}</title></head><body>{body}</body></html>')
            book.writestr("OEBPS/nav.xhtml", f'<?xml version="1.0" encoding="UTF-8"?><html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Contents</title></head><body><nav epub:type="toc"><ol><li><a href="story.xhtml">{title}</a></li></ol></nav></body></html>')
        with zipfile.ZipFile(path) as book:
            assert book.testzip() is None
    summary.append({"file": path.name, "words": len(text.split()), "seconds_at_200_wpm": round(len(text.split()) * .3), "bytes": path.stat().st_size})
print(json.dumps(summary, indent=2))
