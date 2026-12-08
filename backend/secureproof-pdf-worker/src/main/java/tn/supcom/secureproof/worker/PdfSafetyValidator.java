package tn.supcom.secureproof.worker;

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSDocument;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObject;
import org.apache.pdfbox.cos.COSObjectKey;
import org.apache.pdfbox.pdmodel.PDDocument;
import tn.supcom.secureproof.engine.EngineProtocol;
import tn.supcom.secureproof.engine.EngineProtocol.Rejection;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Optional;
import java.util.Set;

/**
 * Structural safety checks on an untrusted PDF (SEC-DOC-01 to 03, SEC-DOC-05).
 *
 * Walks the WHOLE object graph (every indirect object of the cross-reference table, plus
 * the trailer) instead of looking at a few well-known places: JavaScript hidden in a form
 * field, an annotation, a name tree or an orphan object is found the same way.
 * Stream contents are never decoded here, so a decompression bomb costs nothing at this step.
 * Nothing is ever executed: PDFBox has no JavaScript engine.
 */
public final class PdfSafetyValidator {

    /** Beyond this, the document is refused rather than analysed (resource exhaustion). */
    static final int MAX_OBJECTS = 500_000;

    private static final Set<String> SCRIPT_ACTIONS = Set.of("JavaScript");
    private static final Set<String> LAUNCH_ACTIONS = Set.of("Launch");
    private static final Set<String> FORBIDDEN_ACTIONS =
            Set.of("SubmitForm", "ImportData", "Rendition", "RichMediaExecute", "GoToE", "Sound", "Movie");

    private PdfSafetyValidator() {}

    public static Optional<Rejection> check(PDDocument doc) {
        if (doc.isEncrypted()) return Optional.of(Rejection.ENCRYPTED);
        int pages = doc.getNumberOfPages();
        if (pages == 0) return Optional.of(Rejection.MALFORMED);
        if (pages > EngineProtocol.MAX_PAGES) return Optional.of(Rejection.TOO_MANY_PAGES);
        return scanObjects(doc.getDocument());
    }

    static Optional<Rejection> scanObjects(COSDocument cos) {
        Deque<COSBase> todo = new ArrayDeque<>();
        Set<COSBase> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        todo.push(cos.getTrailer());
        for (COSObjectKey key : cos.getXrefTable().keySet()) {
            todo.push(cos.getObjectFromPool(key));
        }
        int visited = 0;
        while (!todo.isEmpty()) {
            COSBase item = todo.pop();
            if (item instanceof COSObject ref) {
                item = ref.getObject(); // parses the referenced object, never decodes a stream
            }
            if (item == null || !seen.add(item)) continue;
            if (++visited > MAX_OBJECTS) return Optional.of(Rejection.TOO_COMPLEX);

            if (item instanceof COSDictionary dict) { // COSStream included (its dictionary only)
                Optional<Rejection> r = inspect(dict);
                if (r.isPresent()) return r;
                todo.addAll(dict.getValues());
            } else if (item instanceof COSArray array) {
                for (COSBase element : array) todo.push(element);
            }
        }
        return Optional.empty();
    }

    private static Optional<Rejection> inspect(COSDictionary d) {
        String action = d.getNameAsString(COSName.S);
        if (action != null) {
            if (SCRIPT_ACTIONS.contains(action)) return Optional.of(Rejection.JAVASCRIPT);
            if (LAUNCH_ACTIONS.contains(action)) return Optional.of(Rejection.LAUNCH_ACTION);
            if (FORBIDDEN_ACTIONS.contains(action)) return Optional.of(Rejection.FORBIDDEN_ACTION);
        }
        if (d.containsKey(COSName.JS) || d.containsKey(COSName.JAVA_SCRIPT)) {
            return Optional.of(Rejection.JAVASCRIPT);
        }
        if (d.containsKey(COSName.EMBEDDED_FILES) || d.containsKey(COSName.EF)
                || COSName.EMBEDDED_FILE.equals(d.getCOSName(COSName.TYPE))
                || "FileAttachment".equals(d.getNameAsString(COSName.SUBTYPE))) {
            return Optional.of(Rejection.EMBEDDED_FILE);
        }
        if (d.containsKey(COSName.XFA)) return Optional.of(Rejection.XFA_FORM);
        if ("RichMedia".equals(d.getNameAsString(COSName.SUBTYPE))) return Optional.of(Rejection.FORBIDDEN_ACTION);
        return Optional.empty();
    }
}
