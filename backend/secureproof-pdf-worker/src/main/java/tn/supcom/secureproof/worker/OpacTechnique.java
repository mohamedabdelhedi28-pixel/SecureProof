package tn.supcom.secureproof.worker;

import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSNumber;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.pdfbox.util.Matrix;
import tn.supcom.secureproof.engine.EngineProtocol.Technique;

import java.io.IOException;
import java.io.Writer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * OPAC-style hiding for text PDFs (EF-06): for each payload bit, an INVISIBLE copy of a
 * visible character is superposed exactly on it (text rendering mode 3, Tr = 3), and the bit
 * is carried by a typographic parameter of that copy, the text rise (Ts):
 * {@link #RISE_ZERO} for 0, {@link #RISE_ONE} for 1 (in points, ~0.004 mm / ~0.008 mm).
 *
 *  - Rendering mode 3 paints nothing: the page looks exactly the same.
 *  - The copy is the same character at the same place: text extraction (copy/paste, search)
 *    drops it as an overlapping duplicate, so the visible text is unchanged too.
 *  - Positioning uses {@code cm}, not Td/Tm, so OPAC never adds PDFSteg carriers:
 *    the two techniques stay independent.
 *
 * Only for PDFs with enough real text (one carrier per visible character).
 */
public final class OpacTechnique implements StegoTechnique {

    static final float RISE_ZERO = 0.011f;
    static final float RISE_ONE = 0.022f;
    private static final float RISE_TOLERANCE = 0.004f;
    static final int MAX_COPIES = 2;

    @Override
    public Technique id() {
        return Technique.OPAC;
    }

    @Override
    public int capacity(PDDocument doc) throws IOException {
        return carriers(doc, Integer.MAX_VALUE).size();
    }

    @Override
    public boolean embed(PDDocument doc, UUID id) throws IOException {
        List<Carrier> carriers = carriers(doc, MAX_COPIES * Payload.BITS);
        int copies = Math.min(MAX_COPIES, carriers.size() / Payload.BITS);
        if (copies == 0) return false;

        boolean[] one = Payload.encode(id);
        PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        int total = copies * Payload.BITS;
        int i = 0;
        while (i < total) {
            PDPage page = carriers.get(i).page;
            // resetContext=true: the original content is wrapped in q/Q, so we start from the
            // default coordinate system whatever the original content left behind.
            try (PDPageContentStream cs = new PDPageContentStream(doc, page,
                    PDPageContentStream.AppendMode.APPEND, true, true)) {
                for (; i < total && carriers.get(i).page == page; i++) {
                    Carrier c = carriers.get(i);
                    cs.saveGraphicsState();
                    cs.transform(Matrix.getTranslateInstance(c.x, c.y));
                    cs.beginText();
                    cs.setFont(font, c.size);
                    cs.setRenderingMode(RenderingMode.NEITHER);
                    cs.setTextRise(one[i % Payload.BITS] ? RISE_ONE : RISE_ZERO);
                    cs.showText(c.character);
                    cs.endText();
                    cs.restoreGraphicsState();
                }
            }
        }
        return true;
    }

    @Override
    public Optional<UUID> extract(PDDocument doc) throws IOException {
        List<Boolean> bits = new ArrayList<>();
        int cap = (MAX_COPIES + 1) * Payload.BITS * 4;
        for (PDPage page : doc.getPages()) {
            if (!page.hasContents()) continue;
            readBits(new PDFStreamParser(page).parse(), bits, cap);
            if (bits.size() >= cap) break;
        }
        boolean[] arr = new boolean[bits.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = bits.get(i);
        return Payload.decode(arr, arr.length);
    }

    /** Linear scan with a q/Q stack for the two parameters we need (render mode, rise). */
    private static void readBits(List<Object> tokens, List<Boolean> bits, int cap) {
        Deque<float[]> stack = new ArrayDeque<>();
        float[] state = {0f, 0f}; // {Tr, Ts}
        List<COSBase> operands = new ArrayList<>();
        for (Object t : tokens) {
            if (t instanceof COSBase b) {
                operands.add(b);
                continue;
            }
            String op = ((Operator) t).getName();
            switch (op) {
                case "q" -> stack.push(state.clone());
                case "Q" -> state = stack.isEmpty() ? new float[]{0f, 0f} : stack.pop();
                case "Tr" -> state[0] = number(operands, 0);
                case "Ts" -> state[1] = number(operands, 0);
                case "Tj", "TJ", "'", "\"" -> {
                    if (state[0] == 3f) {
                        if (Math.abs(state[1] - RISE_ZERO) < RISE_TOLERANCE) bits.add(false);
                        else if (Math.abs(state[1] - RISE_ONE) < RISE_TOLERANCE) bits.add(true);
                    }
                }
                default -> { }
            }
            operands.clear();
            if (bits.size() >= cap) return;
        }
    }

    private static float number(List<COSBase> operands, int i) {
        return i < operands.size() && operands.get(i) instanceof COSNumber n ? n.floatValue() : Float.NaN;
    }

    /** A visible, upright character that Helvetica can draw. */
    private record Carrier(PDPage page, float x, float y, float size, String character) {}

    private static List<Carrier> carriers(PDDocument doc, int max) throws IOException {
        PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        List<Carrier> out = new ArrayList<>();
        for (int p = 0; p < doc.getNumberOfPages() && out.size() < max; p++) {
            PDPage page = doc.getPage(p);
            PDFTextStripper stripper = new PDFTextStripper() {
                @Override
                protected void writeString(String text, List<TextPosition> positions) {
                    for (TextPosition tp : positions) {
                        if (out.size() >= max) return;
                        String u = tp.getUnicode();
                        if (u == null || u.length() != 1 || Character.isWhitespace(u.charAt(0))) continue;
                        Matrix m = tp.getTextMatrix();
                        boolean upright = Math.abs(m.getValue(0, 1)) < 1e-3 && Math.abs(m.getValue(1, 0)) < 1e-3
                                && m.getValue(0, 0) > 0 && m.getValue(1, 1) > 0;
                        float size = m.getValue(1, 1);
                        if (!upright || size < 1f || size > 200f) continue;
                        if (!encodable(font, u)) continue;
                        out.add(new Carrier(page, m.getTranslateX(), m.getTranslateY(), size, u));
                    }
                }
            };
            stripper.setStartPage(p + 1);
            stripper.setEndPage(p + 1);
            stripper.writeText(doc, Writer.nullWriter());
        }
        return out;
    }

    private static boolean encodable(PDType1Font font, String s) {
        try {
            font.encode(s);
            return true;
        } catch (IOException | IllegalArgumentException e) {
            return false;
        }
    }
}
