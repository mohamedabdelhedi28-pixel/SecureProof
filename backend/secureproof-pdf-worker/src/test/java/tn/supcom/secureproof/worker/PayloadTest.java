package tn.supcom.secureproof.worker;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PayloadTest {

    private static final UUID ID = UUID.fromString("3f2b9c4e-8d1a-4c7b-9e6f-0a1b2c3d4e5f");

    @Test
    void roundTrip() {
        boolean[] bits = Payload.encode(ID);
        assertEquals(Payload.BITS, bits.length);
        assertEquals(Optional.of(ID), Payload.decode(bits, bits.length));
    }

    @Test
    void findsCopyAtAnyOffsetAmongNoise() {
        Random r = new Random(42);
        boolean[] bits = new boolean[1000];
        for (int i = 0; i < bits.length; i++) bits[i] = r.nextBoolean();
        System.arraycopy(Payload.encode(ID), 0, bits, 377, Payload.BITS);
        assertEquals(Optional.of(ID), Payload.decode(bits, bits.length));
    }

    @Test
    void damagedCopyIsRejectedButIntactSecondCopyIsFound() {
        boolean[] one = Payload.encode(ID);
        boolean[] bits = new boolean[2 * Payload.BITS];
        System.arraycopy(one, 0, bits, 0, Payload.BITS);
        System.arraycopy(one, 0, bits, Payload.BITS, Payload.BITS);
        bits[100] = !bits[100]; // inside the UUID of the first copy
        assertEquals(Optional.of(ID), Payload.decode(bits, bits.length));

        boolean[] single = Payload.encode(ID);
        single[100] = !single[100];
        assertTrue(Payload.decode(single, single.length).isEmpty(), "CRC must reject a damaged copy");
    }

    @Test
    void tooShortOrEmptyGivesNothing() {
        assertTrue(Payload.decode(new boolean[0], 0).isEmpty());
        boolean[] bits = Payload.encode(ID);
        assertTrue(Payload.decode(bits, Payload.BITS - 1).isEmpty());
    }
}
