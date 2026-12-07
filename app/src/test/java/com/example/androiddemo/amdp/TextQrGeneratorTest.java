package com.example.androiddemo.amdp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import org.junit.Test;

public class TextQrGeneratorTest {
    @Test
    public void preservesUnicodeWhitespaceAndNewlines() throws Exception {
        assertRoundTrip("  二维码 Demo 123\n你好 😀\n ");
        assertRoundTrip("   ");
    }

    @Test
    public void acceptsUtf8ByteBoundaryWithoutTruncating() throws Exception {
        assertRoundTrip("a".repeat(512));
        assertRoundTrip("中".repeat(170) + "ab");
    }

    @Test
    public void rejectsEmptyAndOversizedUtf8Input() {
        assertThrows(IllegalArgumentException.class, () -> TextQrGenerator.encode(""));
        assertThrows(IllegalArgumentException.class, () -> TextQrGenerator.encode(null));
        assertThrows(IllegalArgumentException.class, () -> TextQrGenerator.encode("a".repeat(513)));
        assertThrows(IllegalArgumentException.class, () -> TextQrGenerator.encode("中".repeat(171)));
        assertThrows(IllegalArgumentException.class, () -> TextQrGenerator.encode("😀".repeat(129)));
    }

    @Test
    public void producesSquareImageWithFourModuleQuietZone() throws Exception {
        BitMatrix matrix = TextQrGenerator.encode("Hello");
        assertEquals(512, matrix.getWidth());
        assertEquals(512, matrix.getHeight());
        int[] topLeft = matrix.getTopLeftOnBit();
        int module = 0;
        while (matrix.get(topLeft[0] + module, topLeft[1] + module)) {
            module++;
        }
        assertTrue(topLeft[0] >= module * 4);
        assertTrue(topLeft[1] >= module * 4);
        int[] bottomRight = matrix.getBottomRightOnBit();
        assertTrue(matrix.getWidth() - 1 - bottomRight[0] >= module * 4);
        assertTrue(matrix.getHeight() - 1 - bottomRight[1] >= module * 4);
    }

    private static void assertRoundTrip(String text) throws Exception {
        BitMatrix matrix = TextQrGenerator.encode(text);
        int width = matrix.getWidth();
        int height = matrix.getHeight();
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                pixels[y * width + x] = matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF;
            }
        }
        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(
                new RGBLuminanceSource(width, height, pixels)));
        assertEquals(text, new QRCodeReader().decode(bitmap).getText());
    }
}
