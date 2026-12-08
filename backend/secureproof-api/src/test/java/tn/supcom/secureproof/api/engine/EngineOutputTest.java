package tn.supcom.secureproof.api.engine;

import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.engine.EngineProtocol.Rejection;
import tn.supcom.secureproof.engine.EngineProtocol.Technique;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The worker's output is untrusted: anything unexpected is a failure, never a success. */
class EngineOutputTest {

    private static final String ID = "3f2b9c4e-8d1a-4c7b-9e6f-0a1b2c3d4e5f";

    @Test
    void validProtect() {
        EngineOutput.ProtectSummary s = EngineOutput.parseProtect(
                "status=OK\npages=3\ntechnique.PDFSTEG=APPLIED\ntechnique.OPAC=NOT_APPLICABLE\n", 0);
        assertEquals(3, s.pages());
        assertEquals(Set.of(Technique.PDFSTEG), s.techniques());
    }

    @Test
    void validExtract_withWindowsLineEnds() {
        PdfEngine.Extracted e = EngineOutput.parseExtract(
                "status=OK\r\npages=1\r\ntechnique.PDFSTEG=" + ID + "\r\ntechnique.OPAC=NONE\r\n", 0);
        assertEquals(Map.of(Technique.PDFSTEG, UUID.fromString(ID)), e.ids());
    }

    @Test
    void rejection_carriesTheReason() {
        PdfEngine.Rejected r = assertThrows(PdfEngine.Rejected.class,
                () -> EngineOutput.parseExtract("status=REJECTED\nreason=JAVASCRIPT\n", 2));
        assertEquals(Rejection.JAVASCRIPT, r.reason());
    }

    @Test
    void malformedOrInconsistentOutputs_areFailures() {
        String ok = "status=OK\npages=1\ntechnique.PDFSTEG=APPLIED\ntechnique.OPAC=APPLIED\n";
        String[] bad = {
                "",                                                   // nothing
                ok.replace("status=OK", "status=ok"),                 // unknown status
                ok + "status=OK\n",                                   // duplicate key
                ok + "admin=true\n",                                  // unknown key
                ok.replace("pages=1", "pages=0"),                     // out of range
                ok.replace("pages=1", "pages=201"),
                ok.replace("pages=1", "pages=1 "),                    // trailing junk
                ok.replace("APPLIED\ntechnique.OPAC=APPLIED", "APPLIED\ntechnique.OPAC=YES"),
                "status=OK\npages=1\ntechnique.PDFSTEG=NOT_APPLICABLE\ntechnique.OPAC=NOT_APPLICABLE\n", // nothing applied
                "status=OK\npages=1\ntechnique.PDFSTEG=APPLIED\n",   // missing technique
                ok + "x".repeat(5000),                                // too long
                "status=REJECTED\nreason=TIMEOUT\n",                  // only WildFly decides timeouts
                "status=REJECTED\nreason=PLEASE_ACCEPT\n",
                "status=ERROR\n",
        };
        for (String out : bad) {
            assertThrows(PdfEngine.Failure.class, () -> EngineOutput.parseProtect(out, out.contains("REJECTED") ? 2 : 0),
                    "must fail: " + out.replace("\n", "|"));
        }
        // status and exit code must agree
        assertThrows(PdfEngine.Failure.class, () -> EngineOutput.parseProtect(ok, 3));
        assertThrows(PdfEngine.Failure.class, () -> EngineOutput.parseExtract("status=REJECTED\nreason=MALFORMED\n", 0));
    }

    @Test
    void extract_refusesNonUuidIdentifiers() {
        assertThrows(PdfEngine.Failure.class, () -> EngineOutput.parseExtract(
                "status=OK\npages=1\ntechnique.PDFSTEG=not-a-uuid\ntechnique.OPAC=NONE\n", 0));
        // version 1 UUID: not produced by SecureRandom (SEC-INT-01)
        assertThrows(PdfEngine.Failure.class, () -> EngineOutput.parseExtract(
                "status=OK\npages=1\ntechnique.PDFSTEG=3f2b9c4e-8d1a-1c7b-9e6f-0a1b2c3d4e5f\ntechnique.OPAC=NONE\n", 0));
    }
}
