package com.udacity.catpoint.images;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/**
 * Deterministic implementation of the {@link ImageService} used for local testing.
 * <p>
 * This implementation produces consistent results for the same image so that repeatedly
 * scanning the same picture does not appear to "randomly" change the UI state.
 */
public final class FakeImageService implements ImageService {

    private static final int MAX_PARENT_SEARCH_DEPTH = 6;
    private static final int SAMPLE_GRID = 16;

    private volatile ReferenceSet referenceSet;

    private static final class ReferenceSet {
        private final long catSignature;
        private final long notCatSignature;
        private final long notACatFailSignature;

        private ReferenceSet(long catSignature, long notCatSignature, long notACatFailSignature) {
            this.catSignature = catSignature;
            this.notCatSignature = notCatSignature;
            this.notACatFailSignature = notACatFailSignature;
        }
    }

    @Override
    public boolean imageContainsCat(BufferedImage image, float confidenceThreshold) {
        if (image == null) {
            return false;
        }

        long inputSignature = signature(image);

        // If the repo sample images are available on disk, match against them so demos are stable.
        ReferenceSet refs = getOrLoadReferenceSet();
        if (refs != null) {
            int dCat = hammingDistance(inputSignature, refs.catSignature);
            int dNotCat = hammingDistance(inputSignature, refs.notCatSignature);
            int dNotACatFail = hammingDistance(inputSignature, refs.notACatFailSignature);

            int min = dCat;
            boolean closestIsCat = true;
            if (dNotCat < min) {
                min = dNotCat;
                closestIsCat = false;
            }
            if (dNotACatFail < min) {
                min = dNotACatFail;
                closestIsCat = false;
            }

            float simulatedConfidence;
            if (closestIsCat) {
                simulatedConfidence = 100.0f - (min * (100.0f / 64.0f));
            } else {
                simulatedConfidence = min * (49.0f / 64.0f);
            }

            return simulatedConfidence >= confidenceThreshold;
        }

        // Fallback: deterministic pseudo-confidence based only on the input image signature.
        long unsigned = inputSignature ^ (inputSignature >>> 32);
        double normalized = (unsigned & 0xffffffffL) / (double) 0xffffffffL;
        float simulatedConfidence = (float) (normalized * 100.0);
        return simulatedConfidence >= confidenceThreshold;
    }

    private ReferenceSet getOrLoadReferenceSet() {
        ReferenceSet existing = referenceSet;
        if (existing != null) {
            return existing;
        }

        synchronized (this) {
            if (referenceSet != null) {
                return referenceSet;
            }

            Path base = Path.of(System.getProperty("user.dir"));
            Path catPath = findSampleImage(base, "sample-cat.jpg");
            Path notCatPath = findSampleImage(base, "sample-not-cat.jpg");
            Path notACatFailPath = findSampleImage(base, "sample-not-a-cat-fail.jpg");

            if (catPath == null || notCatPath == null || notACatFailPath == null) {
                referenceSet = null;
                return null;
            }

            try {
                BufferedImage cat = ImageIO.read(catPath.toFile());
                BufferedImage notCat = ImageIO.read(notCatPath.toFile());
                BufferedImage notACatFail = ImageIO.read(notACatFailPath.toFile());

                if (cat == null || notCat == null || notACatFail == null) {
                    referenceSet = null;
                    return null;
                }

                referenceSet = new ReferenceSet(signature(cat), signature(notCat), signature(notACatFail));
                return referenceSet;
            } catch (IOException e) {
                referenceSet = null;
                return null;
            }
        }
    }

    private static Path findSampleImage(Path start, String fileName) {
        Path current = start;
        for (int depth = 0; depth <= MAX_PARENT_SEARCH_DEPTH && current != null; depth++) {
            // 1) Same-directory lookup
            Path direct = current.resolve(fileName);
            if (Files.exists(direct) && Files.isRegularFile(direct)) {
                return direct;
            }

            // 2) Common repo layouts (so running from workspace root still works)
            Path[] candidates = new Path[] {
                    current.resolve("starter").resolve("catpoint-parent").resolve(fileName),
                    current.resolve("catpoint-parent").resolve(fileName),
                    current.resolve("starter").resolve(fileName),
            };

            for (Path candidate : candidates) {
                if (Files.exists(candidate) && Files.isRegularFile(candidate)) {
                    return candidate;
                }
            }

            current = current.getParent();
        }

        return null;
    }

    private static long signature(BufferedImage image) {
        long hash = 1125899906842597L; // prime
        int width = image.getWidth();
        int height = image.getHeight();

        int sampleX = Math.min(SAMPLE_GRID, width);
        int sampleY = Math.min(SAMPLE_GRID, height);

        for (int y = 0; y < sampleY; y++) {
            int py = (int) ((long) y * (height - 1) / Math.max(1, sampleY - 1));
            for (int x = 0; x < sampleX; x++) {
                int px = (int) ((long) x * (width - 1) / Math.max(1, sampleX - 1));
                hash = 31 * hash + image.getRGB(px, py);
            }
        }

        return hash;
    }

    private static int hammingDistance(long a, long b) {
        return Long.bitCount(a ^ b);
    }
}
