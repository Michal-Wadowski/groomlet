package ddns.wadosm.groomlet.image;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/**
 * Perceptual fingerprint of a photo ("dHash"): shrunk to 9x8 grey pixels, one bit per pair of neighbours (is the left
 * one brighter). The same photo re-encoded or resized by another portal's CDN differs in a few bits; different photos
 * differ in about half of the 64.
 */
public final class DifferenceHash {

    private static final int WIDTH = 9;
    private static final int HEIGHT = 8;
    private static final double RED = 0.299;
    private static final double GREEN = 0.587;
    private static final double BLUE = 0.114;
    private static final int BYTE = 0xff;
    private static final int RED_SHIFT = 16;
    private static final int GREEN_SHIFT = 8;
    /** Hashes of uniform images (placeholders, blank frames) say nothing about the photo. */
    private static final int MIN_SET_BITS = 4;

    private DifferenceHash() {
    }

    public static long of(BufferedImage image) {
        BufferedImage small = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = small.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(image, 0, 0, WIDTH, HEIGHT, null);
        graphics.dispose();
        long hash = 0;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH - 1; x++) {
                hash = (hash << 1) | (brightness(small.getRGB(x, y)) > brightness(small.getRGB(x + 1, y)) ? 1 : 0);
            }
        }
        return hash;
    }

    public static int distance(long first, long second) {
        return Long.bitCount(first ^ second);
    }

    public static boolean meaningful(long hash) {
        int bits = Long.bitCount(hash);
        return bits >= MIN_SET_BITS && bits <= Long.SIZE - MIN_SET_BITS;
    }

    private static double brightness(int rgb) {
        return RED * ((rgb >> RED_SHIFT) & BYTE) + GREEN * ((rgb >> GREEN_SHIFT) & BYTE) + BLUE * (rgb & BYTE);
    }
}
