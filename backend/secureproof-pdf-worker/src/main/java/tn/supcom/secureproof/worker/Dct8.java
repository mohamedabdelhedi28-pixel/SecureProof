package tn.supcom.secureproof.worker;

/** Orthonormal 8x8 DCT-II (as in JPEG) and its inverse. */
final class Dct8 {

    private static final double[][] C = new double[8][8];

    static {
        for (int u = 0; u < 8; u++) {
            double a = u == 0 ? Math.sqrt(1.0 / 8) : Math.sqrt(2.0 / 8);
            for (int x = 0; x < 8; x++) C[u][x] = a * Math.cos((2 * x + 1) * u * Math.PI / 16);
        }
    }

    private Dct8() {}

    /** Coefficients of the block whose top-left pixel is (x0, y0); {@code out[v][u]}. */
    static void forward(double[][] img, int x0, int y0, double[][] out) {
        double[][] tmp = new double[8][8];
        for (int y = 0; y < 8; y++) {
            for (int u = 0; u < 8; u++) {
                double s = 0;
                for (int x = 0; x < 8; x++) s += C[u][x] * img[y0 + y][x0 + x];
                tmp[y][u] = s;
            }
        }
        for (int v = 0; v < 8; v++) {
            for (int u = 0; u < 8; u++) {
                double s = 0;
                for (int y = 0; y < 8; y++) s += C[v][y] * tmp[y][u];
                out[v][u] = s;
            }
        }
    }

    static void inverse(double[][] coef, double[][] img, int x0, int y0) {
        double[][] tmp = new double[8][8];
        for (int y = 0; y < 8; y++) {
            for (int u = 0; u < 8; u++) {
                double s = 0;
                for (int v = 0; v < 8; v++) s += C[v][y] * coef[v][u];
                tmp[y][u] = s;
            }
        }
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                double s = 0;
                for (int u = 0; u < 8; u++) s += C[u][x] * tmp[y][u];
                img[y0 + y][x0 + x] = s;
            }
        }
    }
}
