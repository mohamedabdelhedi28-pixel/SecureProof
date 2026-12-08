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

    @Test
    void validMark() {
        assertEquals(new EngineOutput.MarkSummary(12, 4),
                EngineOutput.parseMark("status=OK\npages=12\nmarked.pages=4\n", 0));
    }

    @Test
    void malformedMark_isAFailure() {
        String[] bad = {
                "status=OK\npages=2\n",                               // missing marked.pages
                "status=OK\npages=2\nmarked.pages=3\n",               // more than the pages
                "status=OK\npages=2\nmarked.pages=0\n",
                "status=OK\npages=2\nmarked.pages=1\ntechnique.OPAC=APPLIED\n", // key of another operation
                "status=OK\npages=2\nmarked.pages=1\nwm.0=50\n",
        };
        for (String out : bad) {
            assertThrows(PdfEngine.Failure.class, () -> EngineOutput.parseMark(out, 0), out.replace("\n", "|"));
        }
        assertThrows(PdfEngine.Rejected.class, () -> EngineOutput.parseMark("status=REJECTED\nreason=MALFORMED\n", 2));
    }

    @Test
    void validDetect_keepsTheCandidateOrder() {
        PdfEngine.Detected d = EngineOutput.parseDetect(
                "status=OK\npages=3\nimages=2\nwm.0=-12\nfp.0=30\nwm.1=874\nfp.1=64\n", 0, 2);
        assertEquals(3, d.pages());
        assertEquals(2, d.images());
        assertEquals(new PdfEngine.Score(-1.2, 30), d.scores().get(0));
        assertEquals(new PdfEngine.Score(87.4, 64), d.scores().get(1));
        assertFalse(d.scores().get(0).watermark());
        assertTrue(d.scores().get(1).watermark() && d.scores().get(1).fingerprint());
    }

    @Test
    void detectOutputMustMatchTheCandidates() {
        String one = "status=OK\npages=1\nimages=1\nwm.0=10\nfp.0=40\n";
        assertThrows(PdfEngine.Failure.class, () -> EngineOutput.parseDetect(one, 0, 2));            // missing candidate 1
        assertThrows(PdfEngine.Failure.class, () -> EngineOutput.parseDetect(one + "wm.1=5\nfp.1=3\n", 0, 1)); // extra
        assertThrows(PdfEngine.Failure.class, () -> EngineOutput.parseDetect(one.replace("fp.0=40", "fp.0=65"), 0, 1));
        assertThrows(PdfEngine.Failure.class, () -> EngineOutput.parseDetect(one.replace("wm.0=10", "wm.0=1e3"), 0, 1));
        assertThrows(PdfEngine.Failure.class, () -> EngineOutput.parseDetect(one.replace("wm.0", "wm.00"), 0, 1));
        assertThrows(PdfEngine.Failure.class, () -> EngineOutput.parseDetect(one, 0, 0));
        assertThrows(PdfEngine.Failure.class, () -> EngineOutput.parseDetect(one, 0, 65));
        // 64 candidates fit in the output limits
        StringBuilder full = new StringBuilder("status=OK\npages=200\nimages=32\n");
        for (int i = 0; i < 64; i++) full.append("wm.").append(i).append("=-99999\nfp.").append(i).append("=64\n");
        assertEquals(64, EngineOutput.parseDetect(full.toString(), 0, 64).scores().size());
    }
}
