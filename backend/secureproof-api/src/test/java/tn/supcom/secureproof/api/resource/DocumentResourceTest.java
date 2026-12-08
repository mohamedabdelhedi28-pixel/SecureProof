package tn.supcom.secureproof.api.resource;

import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.common.web.ProblemException;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.*;

class DocumentResourceTest {

    @Test
    void readAtMost_returnsSmallBodies() {
        byte[] data = new byte[1000];
        assertEquals(1000, DocumentResource.readAtMost(new ByteArrayInputStream(data), 1000).length);
    }

    @Test
    void readAtMost_stopsAsSoonAsTheLimitIsExceeded() {
        // An endless stream: must fail fast instead of filling the heap.
        InputStream endless = new InputStream() {
            @Override public int read() { return 0; }
            @Override public int read(byte[] b, int off, int len) { return len; }
        };
        ProblemException e = assertThrows(ProblemException.class,
                () -> DocumentResource.readAtMost(endless, 1024 * 1024));
        assertEquals(413, e.getResponse().getStatus());
    }

    @Test
    void readAtMost_nullBody_isEmpty() {
        assertEquals(0, DocumentResource.readAtMost(null, 10).length);
    }

    @Test
    void sha256_isHex64() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                DocumentResource.sha256Hex(new byte[0]));
    }
}
