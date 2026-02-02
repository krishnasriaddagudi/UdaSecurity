package com.udacity.catpoint.images;

import java.awt.image.BufferedImage;

/**
 * Simple abstraction around an image analysis component that can determine whether
 * the supplied {@link BufferedImage} contains a cat.
 */
public interface ImageService {
    boolean imageContainsCat(BufferedImage image, float confidenceThreshold);
}
