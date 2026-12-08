package tn.supcom.secureproof.api.analysis;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Minimal writer of text-only A4 PDFs (Helvetica, WinAnsi), so the API needs no PDF library:
 * PDFBox stays confined to the isolated worker. No action, link, script or embedded file can
 * be produced; every string is escaped, control and unmappable characters are replaced.
 */
final class SimplePdf {

    private static final Charset WIN_ANSI = Charset.forName("windows-1252");
    private static final int LINES_PER_PAGE = 54;
    private static final int WRAP = 92;

    private record Line(String text, boolean heading) {}

    private final List<Line> lines = new ArrayList<>();

    SimplePdf heading(String text) {
        add(text, true);
        return this;
    }

    SimplePdf line(String text) {
        add(text, false);
        return this;
    }

    SimplePdf blank() {
        lines.add(new Line("", false));
        return this;
    }

    private void add(String text, boolean heading) {
        String rest = text.replaceAll("\\p{Cntrl}", " ");
        while (rest.length() > WRAP) {
            int cut = rest.lastIndexOf(' ', WRAP);
            if (cut < WRAP / 2) cut = WRAP;
            lines.add(new Line(rest.substring(0, cut), heading));
            rest = "    " + rest.substring(cut).strip();
        }
        lines.add(new Line(rest, heading));
    }

    byte[] toBytes() {
        int pages = Math.max(1, (lines.size() + LINES_PER_PAGE - 1) / LINES_PER_PAGE);
        List<byte[]> objects = new ArrayList<>();
        objects.add(ascii("<< /Type /Catalog /Pages 2 0 R >>"));
        StringBuilder kids = new StringBuilder();
        for (int p = 0; p < pages; p++) kids.append(5 + 2 * p).append(" 0 R ");
        objects.add(ascii("<< /Type /Pages /Kids [" + kids + "] /Count " + pages + " >>"));
        objects.add(ascii("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"));
        objects.add(ascii("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>"));
        for (int p = 0; p < pages; p++) {
            objects.add(ascii("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] "
                    + "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents " + (6 + 2 * p) + " 0 R >>"));
            ByteArrayOutputStream content = new ByteArrayOutputStream();
            int y = 800;
            for (Line l : lines.subList(Math.min(lines.size(), p * LINES_PER_PAGE),
                    Math.min(lines.size(), (p + 1) * LINES_PER_PAGE))) {
                if (!l.text().isEmpty()) {
                    write(content, "BT /" + (l.heading() ? "F2 12" : "F1 10") + " Tf 50 " + y + " Td (");
                    content.writeBytes(escape(l.text()).getBytes(WIN_ANSI)); // unmappable characters become '?'
                    write(content, ") Tj ET\n");
                }
                y -= 14;
            }
            write(content, "BT /F1 8 Tf 50 30 Td (Page " + (p + 1) + " / " + pages + ") Tj ET\n");
            ByteArrayOutputStream stream = new ByteArrayOutputStream();
            write(stream, "<< /Length " + content.size() + " >>\nstream\n");
            stream.writeBytes(content.toByteArray());
            write(stream, "endstream");
            objects.add(stream.toByteArray());
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        write(out, "%PDF-1.7\n");
        out.writeBytes(new byte[]{'%', (byte) 0xE2, (byte) 0xE3, (byte) 0xCF, (byte) 0xD3, '\n'});
        List<Integer> offsets = new ArrayList<>();
        for (int i = 0; i < objects.size(); i++) {
            offsets.add(out.size());
            write(out, (i + 1) + " 0 obj\n");
            out.writeBytes(objects.get(i));
            write(out, "\nendobj\n");
        }
        int xref = out.size();
        write(out, "xref\n0 " + (objects.size() + 1) + "\n0000000000 65535 f \n");
        for (int off : offsets) write(out, String.format("%010d 00000 n \n", off));
        write(out, "trailer\n<< /Size " + (objects.size() + 1) + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF\n");
        return out.toByteArray();
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
    }

    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.US_ASCII);
    }

    private static void write(ByteArrayOutputStream out, String s) {
        out.writeBytes(ascii(s));
    }
}
