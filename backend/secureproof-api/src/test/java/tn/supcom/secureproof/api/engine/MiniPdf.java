package tn.supcom.secureproof.api.engine;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Hand-written PDFs for the API tests (PDFBox is deliberately not on this classpath). */
public final class MiniPdf {

    private MiniPdf() {}

    /** One A4 page of text in Helvetica, {@code lines} lines: enough carriers for both techniques (100 lines and more). */
    public static byte[] text(int lines) {
        return build(lines, "");
    }

    /** Same, with a JavaScript action run when the document opens. */
    public static byte[] withJavaScript() {
        return build(40, " /OpenAction << /S /JavaScript /JS (app.alert\\(1\\)) >>");
    }

    private static byte[] build(int lines, String catalogExtra) {
        StringBuilder content = new StringBuilder("BT /F1 6 Tf 60 780 Td\n");
        for (int i = 1; i <= lines; i++) {
            content.append("(Ligne ").append(i).append(" du rapport confidentiel SecureProof) Tj 0 -7 Td\n");
        }
        content.append("ET\n");
        byte[] stream = content.toString().getBytes(StandardCharsets.US_ASCII);

        List<String> objects = List.of(
                "<< /Type /Catalog /Pages 2 0 R" + catalogExtra + " >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] "
                        + "/Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>",
                "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
                "<< /Length " + stream.length + " >>\nstream\n" + new String(stream, StandardCharsets.US_ASCII)
                        + "endstream");

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        write(out, "%PDF-1.7\n");
        List<Integer> offsets = new ArrayList<>();
        for (int i = 0; i < objects.size(); i++) {
            offsets.add(out.size());
            write(out, (i + 1) + " 0 obj\n" + objects.get(i) + "\nendobj\n");
        }
        int xref = out.size();
        StringBuilder x = new StringBuilder("xref\n0 " + (objects.size() + 1) + "\n0000000000 65535 f \n");
        for (int off : offsets) x.append(String.format("%010d 00000 n \n", off));
        x.append("trailer\n<< /Size ").append(objects.size() + 1).append(" /Root 1 0 R >>\nstartxref\n")
                .append(xref).append("\n%%EOF\n");
        write(out, x.toString());
        return out.toByteArray();
    }

    private static void write(ByteArrayOutputStream out, String s) {
        out.writeBytes(s.getBytes(StandardCharsets.US_ASCII));
    }
}
