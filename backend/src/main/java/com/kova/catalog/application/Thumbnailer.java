package com.kova.catalog.application;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import net.coobird.thumbnailator.Thumbnails;
import org.springframework.stereotype.Component;

/**
 * Shrinks a JPEG, PNG or WebP photo to a JPEG at most {@value #MAX_SIDE} px on its longer side. Turns
 * phone photos the right way up (EXIF orientation) and puts transparent ones on white. The result has no
 * metadata, so no GPS position either.
 */
@Component
class Thumbnailer {

    static final int MAX_SIDE = 640;
    /** A small file can unpack to a huge picture; checked before decoding so it can't exhaust memory. */
    static final long MAX_PIXELS = 50_000_000;

    /** This file will never work; trying again is pointless. */
    static class UnreadableImageException extends RuntimeException {
        UnreadableImageException(String message) {
            super(message);
        }
    }

    Thumbnailer() {
        ImageIO.scanForPlugins(); // on the main thread, whose class loader sees the WebP plugin inside the jar
        ImageIO.setUseCache(false);
    }

    byte[] shrink(byte[] photo) {
        int longest = longestSide(photo);
        try {
            BufferedImage small = Thumbnails.of(new ByteArrayInputStream(photo))
                    .scale(Math.min(1.0, (double) MAX_SIDE / longest)).asBufferedImage();
            BufferedImage onWhite = new BufferedImage(small.getWidth(), small.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = onWhite.createGraphics();
            g.drawImage(small, 0, 0, Color.WHITE, null);
            g.dispose();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Thumbnails.of(onWhite).scale(1).outputFormat("jpg").outputQuality(0.82).toOutputStream(out);
            return out.toByteArray();
        } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException e) {
            throw new UnreadableImageException("Could not decode: " + e);
        }
    }

    private static int longestSide(byte[] photo) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(photo))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw new UnreadableImageException("Not an image we can read");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                int w = reader.getWidth(0);
                int h = reader.getHeight(0);
                if ((long) w * h > MAX_PIXELS) {
                    throw new UnreadableImageException("Too many pixels: " + w + "x" + h);
                }
                return Math.max(w, h);
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            throw new UnreadableImageException("Could not read the size: " + e);
        }
    }
}
