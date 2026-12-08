package tn.supcom.secureproof.worker;

import org.apache.pdfbox.pdmodel.PDDocument;
import tn.supcom.secureproof.engine.EngineProtocol.Technique;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;

/** One way of hiding the document identifier (EF-06). Implementations are independent (§3.3). */
public interface StegoTechnique {

    Technique id();

    /** Number of bits this document can carry with this technique. */
    int capacity(PDDocument doc) throws IOException;

    /**
     * Hides the identifier (several copies if capacity allows).
     * @return false if the document has not enough capacity (nothing is changed then)
     */
    boolean embed(PDDocument doc, UUID id) throws IOException;

    Optional<UUID> extract(PDDocument doc) throws IOException;
}
