package tn.supcom.secureproof.worker;

import java.awt.image.BufferedImage;

/** Rendering comparison: maximum channel difference, differing pixels and PSNR. */
record ImageDiff(int max, long differing, double psnr) {

    static ImageDiff of(BufferedImage a, BufferedImage b) {
        if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) {
            throw new IllegalArgumentException("size mismatch");
        }
        int max = 0;
        long differing = 0;
        double squares = 0;
        long samples = 0;
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                int pa = a.getRGB(x, y);
                int pb = b.getRGB(x, y);
                if (pa != pb) differing++;
                for (int s = 0; s < 24; s += 8) {
                    int d = ((pa >> s) & 0xff) - ((pb >> s) & 0xff);
                    max = Math.max(max, Math.abs(d));
                    squares += d * d;
                    samples++;
                }
            }
        }
        double mse = squares / samples;
        return new ImageDiff(max, differing, mse == 0 ? Double.POSITIVE_INFINITY : 10 * Math.log10(255.0 * 255.0 / mse));
    }
}
