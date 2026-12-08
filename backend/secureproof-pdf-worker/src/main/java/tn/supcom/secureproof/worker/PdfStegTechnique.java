package tn.supcom.secureproof.worker;

import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSFloat;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSNumber;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.pdfwriter.ContentStreamWriter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDStream;
import tn.supcom.secureproof.engine.EngineProtocol.Technique;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * PDFSteg-style hiding (EF-06): one bit per numeric operand of selected content-stream
 * operators, carried by the parity of the value expressed in thousandths of a unit.
 *
 * Carriers (positions only, never sizes or colours):
 *   Td / TD (both operands), Tm (translation e, f), TJ (kerning numbers),
 *   m / l (point), re (corner x, y).
 * A change is at most 0.001 user unit (~0.00035 mm) or 0.001/1000 em for kerning, and for
 * relative operands (Td/TD, kerning) the direction is chosen so that shifts never add up:
 * far below one device pixel, hence invisible (measured by rendering in the tests).
 *
 * Which operands carry bits depends only on operator names and operand positions — never
 * on values — so embedding and extraction always select the same carriers.
 */
public final class PdfStegTechnique implements StegoTechnique {

    static final int MAX_COPIES = 4;
    /** |value| below this many thousandths: a float still represents 0.001 exactly enough. */
    private static final long MAX_UNITS = 4_000_000L;

    /** Operator -> indexes of the operands that carry bits (-1 = every number of the TJ array). */
    private static final Map<String, int[]> CARRIERS = Map.of(
            "Td", new int[]{0, 1},
            "TD", new int[]{0, 1},
            "Tm", new int[]{4, 5},
            "TJ", new int[]{-1},
            "m", new int[]{0, 1},
            "l", new int[]{0, 1},
            "re", new int[]{0, 1});
    /** Operators whose operands are offsets from the previous position (errors accumulate). */
    private static final java.util.Set<String> RELATIVE = java.util.Set.of("Td", "TD");
    private static final Map<String, Integer> OPERAND_COUNT = Map.of(
            "Td", 2, "TD", 2, "Tm", 6, "TJ", 1, "m", 2, "l", 2, "re", 4);

    @Override
    public Technique id() {
        return Technique.PDFSTEG;
    }

    @Override
    public int capacity(PDDocument doc) throws IOException {
        int total = 0;
        for (PDPage page : doc.getPages()) total += new PageCarriers(page).slots.size();
        return total;
    }

    @Override
    public boolean embed(PDDocument doc, UUID id) throws IOException {
        List<PageCarriers> pages = new ArrayList<>();
        int capacity = 0;
        for (PDPage page : doc.getPages()) {
            PageCarriers pc = new PageCarriers(page);
            pages.add(pc);
            capacity += pc.slots.size();
        }
        int copies = Math.min(MAX_COPIES, capacity / Payload.BITS);
        if (copies == 0) return false;

        boolean[] one = Payload.encode(id);
        int toWrite = copies * Payload.BITS;
        int written = 0;
        for (PageCarriers pc : pages) {
            if (written == toWrite) break;
            boolean changed = false;
            long[] drift = new long[GROUPS]; // per page: the graphics state starts afresh
            for (Slot slot : pc.slots) {
                if (written == toWrite) break;
                slot.write(one[written % Payload.BITS], drift);
                written++;
                changed = true;
            }
            if (changed) pc.save(doc);
        }
        return true;
    }

    @Override
    public Optional<UUID> extract(PDDocument doc) throws IOException {
        List<Boolean> bits = new ArrayList<>();
        int cap = (MAX_COPIES + 1) * Payload.BITS * 4; // enough to find shifted copies, bounded
        for (PDPage page : doc.getPages()) {
            for (Slot slot : new PageCarriers(page).slots) {
                bits.add(slot.read());
                if (bits.size() >= cap) break;
            }
            if (bits.size() >= cap) break;
        }
        boolean[] arr = new boolean[bits.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = bits.get(i);
        return Payload.decode(arr, arr.length);
    }

    /** Value in thousandths of a unit, or null if not a usable carrier. */
    static Long units(COSBase value) {
        if (!(value instanceof COSNumber n)) return null;
        long k = Math.round((double) n.floatValue() * 1000d);
        return Math.abs(k) < MAX_UNITS ? k : null;
    }

    /**
     * Value with the wanted parity, changed by at most one thousandth.
     * Both k-1 and k+1 flip the parity, so the direction is free: for RELATIVE carriers
     * (Td/TD offsets, TJ kerning) whose errors add up along the page, it is chosen to bring
     * the running drift back to zero, keeping any accumulated shift within 0.001 unit.
     * Absolute carriers (drift == 0) move toward zero. |k| never reaches MAX_UNITS.
     */
    static long withParity(long k, boolean bit, long drift) {
        boolean odd = Math.floorMod(k, 2) == 1;
        if (odd == bit) return k;
        long up = k + 1, down = k - 1;
        long preferred = drift > 0 ? down : drift < 0 ? up : (k > 0 ? down : up);
        if (Math.abs(preferred) < MAX_UNITS) return preferred;
        return preferred == up ? down : up;
    }

    static COSFloat number(long k) {
        try {
            return new COSFloat(BigDecimal.valueOf(k, 3).toPlainString());
        } catch (IOException e) { // cannot happen: always a plain decimal literal
            throw new IllegalStateException(e);
        }
    }

    /** One carrier: a numeric operand, in the token list or inside a TJ array. */
    /** Drift groups: absolute positions, then the relative ones whose errors accumulate. */
    private static final int ABSOLUTE = -1, REL_X = 0, REL_Y = 1, KERNING = 2, GROUPS = 3;

    private interface Slot {
        boolean read();

        /** Writes the bit; for a relative carrier, updates {@code drift[group]} by the change. */
        void write(boolean bit, long[] drift);
    }

    /** Parsed content of one page and its carriers, in content order. */
    private static final class PageCarriers {
        final PDPage page;
        final List<Object> tokens;
        final List<Slot> slots = new ArrayList<>();

        PageCarriers(PDPage page) throws IOException {
            this.page = page;
            this.tokens = page.hasContents() ? new PDFStreamParser(page).parse() : new ArrayList<>();
            int operandStart = 0;
            for (int i = 0; i < tokens.size(); i++) {
                if (!(tokens.get(i) instanceof Operator op)) continue;
                int[] carriers = CARRIERS.get(op.getName());
                int count = i - operandStart;
                if (carriers != null && count == OPERAND_COUNT.get(op.getName())) {
                    addSlots(operandStart, carriers, RELATIVE.contains(op.getName()));
                }
                operandStart = i + 1;
            }
        }

        private void addSlots(int first, int[] carriers, boolean relative) {
            if (carriers[0] == -1) {
                if (tokens.get(first) instanceof COSArray array) {
                    for (int j = 0; j < array.size(); j++) {
                        if (units(array.get(j)) != null) slots.add(arraySlot(array, j));
                    }
                }
                return;
            }
            for (int c : carriers) {
                int index = first + c;
                int group = relative ? (c == 0 ? REL_X : REL_Y) : ABSOLUTE;
                if (tokens.get(index) instanceof COSBase b && units(b) != null) slots.add(tokenSlot(index, group));
            }
        }

        private Slot tokenSlot(int index, int group) {
            return new Slot() {
                public boolean read() {
                    return Math.floorMod(units((COSBase) tokens.get(index)), 2) == 1;
                }
                public void write(boolean bit, long[] drift) {
                    long k = units((COSBase) tokens.get(index));
                    long v = withParity(k, bit, group == ABSOLUTE ? 0 : drift[group]);
                    if (group != ABSOLUTE) drift[group] += v - k;
                    tokens.set(index, number(v));
                }
            };
        }

        private static Slot arraySlot(COSArray array, int j) {
            return new Slot() {
                public boolean read() {
                    return Math.floorMod(units(array.get(j)), 2) == 1;
                }
                public void write(boolean bit, long[] drift) {
                    long k = units(array.get(j));
                    long v = withParity(k, bit, drift[KERNING]);
                    drift[KERNING] += v - k;
                    array.set(j, number(v));
                }
            };
        }

        void save(PDDocument doc) throws IOException {
            PDStream stream = new PDStream(doc);
            try (OutputStream out = stream.createOutputStream(COSName.FLATE_DECODE)) {
                new ContentStreamWriter(out).writeTokens(tokens);
            }
            page.setContents(stream);
        }
    }
}
