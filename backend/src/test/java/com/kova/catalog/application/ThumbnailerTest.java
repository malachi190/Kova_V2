package com.kova.catalog.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ThumbnailerTest {

    final Thumbnailer thumbnailer = new Thumbnailer();

    static byte[] encode(BufferedImage image, String format) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThat(ImageIO.write(image, format, out)).isTrue();
        return out.toByteArray();
    }

    static BufferedImage decode(byte[] bytes) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(bytes));
    }

    @Test
    void shrinksToTheLongerSideAsJpeg() throws IOException {
        byte[] thumb = thumbnailer.shrink(encode(new BufferedImage(1600, 1200, BufferedImage.TYPE_INT_RGB), "jpg"));
        assertThat(thumb).startsWith(0xFF, 0xD8);
        BufferedImage image = decode(thumb);
        assertThat(image.getWidth()).isEqualTo(640);
        assertThat(image.getHeight()).isEqualTo(480);
    }

    @Test
    void neverEnlarges() throws IOException {
        BufferedImage image = decode(thumbnailer.shrink(encode(new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB), "png")));
        assertThat(image.getWidth()).isEqualTo(200);
        assertThat(image.getHeight()).isEqualTo(100);
    }

    @Test
    void transparentPhotosGoOnWhite() throws IOException {
        BufferedImage image = decode(thumbnailer.shrink(encode(new BufferedImage(800, 800, BufferedImage.TYPE_INT_ARGB), "png")));
        assertThat(new Color(image.getRGB(300, 300))).isEqualTo(Color.WHITE);
    }

    /** Phones save photos sideways with a "turn me" note (EXIF orientation 6 = rotate 90° clockwise). */
    @Test
    void turnsPhonePhotosUpright() throws IOException {
        BufferedImage sideways = new BufferedImage(1200, 800, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sideways.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 600, 800); // left half red → top half once turned
        g.dispose();
        byte[] jpeg = encode(sideways, "jpg");
        byte[] exif = {(byte) 0xFF, (byte) 0xE1, 0, 34, 'E', 'x', 'i', 'f', 0, 0, 'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1,
                0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, 0, 0, 0, 0};
        ByteArrayOutputStream withExif = new ByteArrayOutputStream();
        withExif.write(jpeg, 0, 2);
        withExif.write(exif);
        withExif.write(jpeg, 2, jpeg.length - 2);

        BufferedImage image = decode(thumbnailer.shrink(withExif.toByteArray()));
        assertThat(image.getHeight()).isEqualTo(640);
        assertThat(image.getWidth()).isLessThan(image.getHeight());
        assertThat(new Color(image.getRGB(200, 100)).getRed()).isGreaterThan(200);
        assertThat(new Color(image.getRGB(200, 540)).getRed()).isLessThan(50);
    }

    @Test
    void readsWebp() {
        byte[] webp = Base64.getDecoder().decode("UklGRiQAAABXRUJQVlA4IBgAAAAwAQCdASoBAAEAAwA0JaQAA3AA/vuUAAA=");
        assertThat(thumbnailer.shrink(webp)).startsWith(0xFF, 0xD8);
    }

    @Test
    void junkAndHugePicturesAreRefused() throws IOException {
        assertThatThrownBy(() -> thumbnailer.shrink("not a photo".getBytes()))
                .isInstanceOf(Thumbnailer.UnreadableImageException.class);
        byte[] whole = encode(new BufferedImage(1600, 1200, BufferedImage.TYPE_INT_RGB), "jpg");
        assertThatThrownBy(() -> thumbnailer.shrink(java.util.Arrays.copyOf(whole, 100)))
                .isInstanceOf(Thumbnailer.UnreadableImageException.class);
        byte[] huge = encode(new BufferedImage(10_000, 5_001, BufferedImage.TYPE_BYTE_BINARY), "png"); // tiny file, 50M+ pixels
        assertThatThrownBy(() -> thumbnailer.shrink(huge)).hasMessageContaining("Too many pixels");
    }
}
