package tn.supcom.secureproof.iam.paseto;

/** Lets tests in other packages build a provider without a configured seed. */
public final class PasetoTestSupport {

    private PasetoTestSupport() {}

    public static PasetoV4Public newProvider() {
        PasetoV4Public p = new PasetoV4Public();
        p.init(PasetoV4PublicTest.randomSeed());
        return p;
    }
}
